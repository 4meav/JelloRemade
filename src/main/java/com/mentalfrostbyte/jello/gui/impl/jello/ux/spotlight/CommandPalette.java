package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.animations.ScrollMomentum;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The Spotlight command palette (` by default): a centred search panel over the blurred world that fuzzy-searches
 * modules, settings, waypoints, commands and friends, grouped by type.
 * <ul>
 *   <li>Return runs the selected result (toggle a module, Goto a waypoint, run a command, open a setting).</li>
 *   <li>Tab toggles a module in place; Alt+Return opens more actions (Bind, Pin, Copy coords, Edit).</li>
 *   <li>Up/Down (and the mouse) move the selection; the highlight and the list slide on springs.</li>
 * </ul>
 * Drawn entirely by {@link UxRender} in Sigma units.
 */
public class CommandPalette extends Screen {
    public static final String SCREEN_NAME = "Command Palette";

    private static final float SEARCH_H = 64.0F;
    private static final float ROW_H = 46.0F;
    private static final float HEADER_H = 28.0F;
    private static final float FOOTER_H = 36.0F;
    private static final float RADIUS = 14.0F;
    private static final float MORE_W = 210.0F;
    private static final float MORE_ROW = 34.0F;

    private static final Map<PaletteItem.Kind, Integer> GROUP_LIMIT = new EnumMap<>(PaletteItem.Kind.class);

    static {
        GROUP_LIMIT.put(PaletteItem.Kind.ACTION, 4);
        GROUP_LIMIT.put(PaletteItem.Kind.MODULE, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.SETTING, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.WAYPOINT, 5);
        GROUP_LIMIT.put(PaletteItem.Kind.COMMAND, 6);
        GROUP_LIMIT.put(PaletteItem.Kind.FRIEND, 4);
    }

    private enum Mode {NORMAL, MORE, BIND}

    /** A list row: a group header or a result. y is in list content space. */
    private record Row(String header, PaletteItem item, float y, float h) {
    }

    private final StringBuilder query = new StringBuilder();
    private final long openedAtMs = System.currentTimeMillis();
    private List<PaletteItem> all = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Row> selectable = new ArrayList<>();
    private int selected;
    private float contentH;

    private Mode mode = Mode.NORMAL;
    private int moreSelected;
    private Module bindTarget;
    private boolean closed;

    private final Spring open = new Spring(0.0F, Spring.SOFT_OMEGA);
    private final Spring highlight = new Spring(0.0F);
    /** Momentum scrolling with rubber-band ends, like every Sigma list. */
    private final ScrollMomentum scroll = new ScrollMomentum();
    private final Spring panelH = new Spring(SEARCH_H + FOOTER_H, Spring.SOFT_OMEGA);
    private final Spring moreOpen = new Spring(0.0F, Spring.FAST_OMEGA);
    private final Spring moreHighlight = new Spring(0.0F, Spring.FAST_OMEGA);
    private final Map<String, Spring> knobs = new HashMap<>();
    private final long openedAt = SigmaClock.millis();

    private int mouseX = -1;
    private int mouseY = -1;
    private boolean mouseMoved;

    public CommandPalette() {
        super(SCREEN_NAME);
        this.setListening(false);
        UxRender.blur();
        this.all = PaletteIndex.build();
        this.refilter();
        this.highlight.snap(this.selectedRow() != null ? this.selectedRow().y() : 0.0F);
        this.panelH.snap(this.targetPanelH() * 0.92F);
        UxRender.sound("pop");
        // last, so building the index does not eat into the open animation
        this.open.target(1.0F);
    }

    /** Opens the palette in a non-pausing host. */
    public static void openPalette() {
        UxScreens.open(CommandPalette::new);
    }

    /** The vanilla holder KeyManager's "Command Palette" bind opens; GuiManager swaps in the palette. */
    public static class PaletteHolder extends UxScreens.Holder {
        public PaletteHolder(Component title) {
            super(title);
        }
    }

    // =====================================================================================================
    // Search
    // =====================================================================================================

    public String query() {
        return this.query.toString();
    }

    public void setQuery(String text) {
        this.query.setLength(0);
        this.query.append(text);
        this.refilter();
    }

    /** Rebuilds the index (after a pin, a removed friend...) keeping the query and selection. */
    public void rebuild() {
        int keep = this.selected;
        this.all = PaletteIndex.build();
        this.mode = Mode.NORMAL;
        this.moreOpen.target(0.0F);
        this.refilter();
        this.selected = Math.min(keep, Math.max(0, this.selectable.size() - 1));
    }

    private void refilter() {
        this.rows.clear();
        this.selectable.clear();
        this.selected = 0;
        String q = this.query.toString();
        List<Group> groups = new ArrayList<>();

        if (q.startsWith(".")) {
            Group run = new Group("Command", null);
            if (q.trim().length() > 1) {
                run.items.add(PaletteIndex.commandLine(q));
            }
            String head = q.substring(1).split(" ", 2)[0];
            Group commands = new Group(PaletteItem.Kind.COMMAND.label, PaletteItem.Kind.COMMAND);
            boolean hasArgs = q.indexOf(' ') > 0;
            for (PaletteItem item : this.all) {
                if (item.kind == PaletteItem.Kind.COMMAND && !hasArgs) {
                    Fuzzy.Match m = Fuzzy.match(head, item.title.substring(1));
                    if (m != null) {
                        item.score = m.score();
                        item.matches = shift(m.indices(), 1);
                        commands.items.add(item);
                    }
                }
            }
            commands.items.sort(Comparator.comparingInt((PaletteItem i) -> -i.score));
            groups.add(run);
            groups.add(commands);
        } else if (q.isBlank()) {
            Group pinned = new Group("Pinned", null);
            for (String key : UxStore.pins()) {
                for (PaletteItem item : this.all) {
                    if (item.key.equals(key)) {
                        item.matches = new int[0];
                        pinned.items.add(item);
                        break;
                    }
                }
            }
            groups.add(pinned);
            Group actions = new Group(PaletteItem.Kind.ACTION.label, PaletteItem.Kind.ACTION);
            Group nearby = new Group("Nearby waypoints", PaletteItem.Kind.WAYPOINT);
            List<PaletteItem> waypoints = new ArrayList<>();
            for (PaletteItem item : this.all) {
                item.matches = new int[0];
                if (item.kind == PaletteItem.Kind.ACTION && !pinned.items.contains(item)) {
                    actions.items.add(item);
                } else if (item.kind == PaletteItem.Kind.WAYPOINT && !pinned.items.contains(item)) {
                    waypoints.add(item);
                }
            }
            waypoints.sort(Comparator.comparingDouble(PaletteItem::distanceSort));
            nearby.items.addAll(waypoints.subList(0, Math.min(3, waypoints.size())));
            groups.add(actions);
            groups.add(nearby);
        } else {
            Map<PaletteItem.Kind, Group> byKind = new EnumMap<>(PaletteItem.Kind.class);
            for (PaletteItem item : this.all) {
                Fuzzy.Match m = Fuzzy.match(q, item.title);
                int score;
                int[] indices;
                if (m != null) {
                    score = m.score();
                    indices = m.indices();
                } else {
                    Fuzzy.Match alt = item.alt.isEmpty() ? null : Fuzzy.match(q, item.alt);
                    if (alt == null) {
                        continue;
                    }
                    score = alt.score() / 2;
                    indices = new int[0];
                }
                if (UxStore.isPinned(item.key)) {
                    score += 120;
                }
                item.score = score;
                item.matches = indices;
                byKind.computeIfAbsent(item.kind, k -> new Group(k.label, k)).items.add(item);
            }
            for (Group group : byKind.values()) {
                group.items.sort(Comparator.comparingInt((PaletteItem i) -> -i.score));
                int limit = GROUP_LIMIT.getOrDefault(group.kind, 5);
                if (group.items.size() > limit) {
                    group.items.subList(limit, group.items.size()).clear();
                }
                groups.add(group);
            }
            groups.sort(Comparator.comparingInt((Group g) -> -g.items.get(0).score).thenComparingInt(g -> g.kind.ordinal()));
        }

        float y = 6.0F;
        for (Group group : groups) {
            if (group.items.isEmpty()) {
                continue;
            }
            this.rows.add(new Row(group.label, null, y, HEADER_H));
            y += HEADER_H;
            for (PaletteItem item : group.items) {
                Row row = new Row(null, item, y, ROW_H);
                this.rows.add(row);
                this.selectable.add(row);
                y += ROW_H;
            }
        }
        this.contentH = this.rows.isEmpty() ? 0.0F : y + 6.0F;
        this.scroll.snapTo(0.0F);
        if (this.selectedRow() != null) {
            this.highlight.target(this.selectedRow().y());
        }
    }

    private static int[] shift(int[] indices, int by) {
        int[] out = new int[indices.length];
        for (int i = 0; i < indices.length; i++) {
            out[i] = indices[i] + by;
        }
        return out;
    }

    private static final class Group {
        final String label;
        final PaletteItem.Kind kind;
        final List<PaletteItem> items = new ArrayList<>();

        Group(String label, PaletteItem.Kind kind) {
            this.label = label;
            this.kind = kind == null ? PaletteItem.Kind.ACTION : kind;
        }
    }

    private Row selectedRow() {
        return this.selectable.isEmpty() ? null : this.selectable.get(Math.max(0, Math.min(this.selected, this.selectable.size() - 1)));
    }

    public PaletteItem selectedItem() {
        Row row = this.selectedRow();
        return row == null ? null : row.item();
    }

    // =====================================================================================================
    // Commands from items
    // =====================================================================================================

    /** Closes the palette (the item's action may open another screen right after). */
    public void closeQuietly() {
        if (!this.closed) {
            this.closed = true;
            UxRender.sound("click");
            UxScreens.beginClose(this.open);
        }
    }

    /** Waits for the next key and binds it to {@code module} through KeyManager. */
    public void startBind(Module module) {
        this.bindTarget = module;
        this.mode = Mode.BIND;
        this.moreOpen.target(0.0F);
    }

    public void runSelected() {
        PaletteItem item = this.selectedItem();
        if (item != null && item.run != null) {
            UxRender.sound("click");
            item.run.accept(this);
        }
    }

    public void tabSelected() {
        PaletteItem item = this.selectedItem();
        if (item != null && item.tab != null) {
            item.tab.run();
            UxRender.sound("switch");
        }
    }

    public void openMore() {
        PaletteItem item = this.selectedItem();
        if (item != null && !item.more.isEmpty()) {
            this.mode = Mode.MORE;
            this.moreSelected = 0;
            this.moreHighlight.snap(0.0F);
            this.moreOpen.target(1.0F);
        }
    }

    public void moveSelection(int delta) {
        if (this.selectable.isEmpty()) {
            return;
        }
        this.selected = Math.floorMod(this.selected + delta, this.selectable.size());
        Row row = this.selectedRow();
        this.highlight.target(row.y());
        this.ensureVisible(row);
    }

    private void ensureVisible(Row row) {
        float listH = this.listH();
        float top = row.y();
        // keep the group header visible when the first row of a group is selected
        int index = this.rows.indexOf(row);
        if (index > 0 && this.rows.get(index - 1).header() != null) {
            top -= HEADER_H;
        }
        float max = Math.max(0.0F, this.contentH - listH);
        // where the list is headed, so repeated arrow presses add up
        float rest = Math.max(0.0F, Math.min(this.scroll.restingPosition(), max));
        float s = rest;
        if (top - 6 < s) {
            s = Math.max(0.0F, top - 6);
        } else if (row.y() + row.h() + 6 > s + listH) {
            s = row.y() + row.h() + 6 - listH;
        }
        // a fling of the remaining distance glides there and stops
        this.scroll.fling(Math.max(0.0F, Math.min(s, max)) - rest);
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    private float panelW() {
        return Math.min(680.0F, this.widthA - 60.0F);
    }

    private float panelX() {
        return (this.widthA - this.panelW()) / 2.0F;
    }

    private float panelY() {
        return Math.round(this.heightA * 0.17F);
    }

    private float listMax() {
        return Math.max(ROW_H * 3, Math.min(this.heightA * 0.66F - SEARCH_H - FOOTER_H, 9 * ROW_H + 2 * HEADER_H + 12));
    }

    private float listH() {
        if (this.rows.isEmpty()) {
            return this.query.isEmpty() ? 0.0F : 96.0F;
        }
        return Math.min(this.contentH, this.listMax());
    }

    private float targetPanelH() {
        float list = this.listH();
        return SEARCH_H + (list > 0 ? list + 1 : 0) + FOOTER_H;
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    private boolean ctrl() {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, 341) || InputMappings.isKeyDown(handle, 345);
    }

    private boolean alt() {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, 342) || InputMappings.isKeyDown(handle, 346);
    }

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        if (this.mode == Mode.BIND) {
            this.bindKey(key);
            return;
        }
        if (this.mode == Mode.MORE) {
            this.moreKey(key);
            return;
        }
        switch (key) {
            case 256 -> this.closeQuietly();
            case 257, 335 -> {
                if (this.alt()) {
                    this.openMore();
                } else {
                    this.runSelected();
                }
            }
            case 258 -> this.tabSelected();
            case 264 -> this.moveSelection(1);
            case 265 -> this.moveSelection(-1);
            case 267 -> this.moveSelection(5);
            case 266 -> this.moveSelection(-5);
            case 259 -> {
                if (!this.query.isEmpty()) {
                    if (this.ctrl()) {
                        String q = this.query.toString().stripTrailing();
                        int cut = Math.max(q.lastIndexOf(' '), q.lastIndexOf('.')) + 1;
                        this.setQuery(q.substring(0, cut));
                    } else {
                        this.setQuery(this.query.substring(0, this.query.length() - 1));
                    }
                }
            }
            case 32 -> {
                if (this.ctrl()) {
                    this.closeQuietly();
                }
            }
            case 86 -> {
                if (this.ctrl()) {
                    String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
                    if (clip != null) {
                        this.setQuery(this.query + clip.replace('\n', ' ').replace('\r', ' '));
                    }
                }
            }
            default -> {
            }
        }
    }

    private void moreKey(int key) {
        PaletteItem item = this.selectedItem();
        int n = item == null ? 0 : item.more.size();
        switch (key) {
            case 256, 263 -> {
                this.mode = Mode.NORMAL;
                this.moreOpen.target(0.0F);
            }
            case 264 -> this.moreSelect(this.moreSelected + 1, n);
            case 265 -> this.moreSelect(this.moreSelected - 1, n);
            case 257, 335 -> this.runMore(this.moreSelected);
            default -> {
            }
        }
    }

    private void moreSelect(int index, int n) {
        if (n > 0) {
            this.moreSelected = Math.floorMod(index, n);
            this.moreHighlight.target(this.moreSelected * MORE_ROW);
        }
    }

    /** Runs entry {@code index} of the Alt+Return menu. */
    public void runMore(int index) {
        PaletteItem item = this.selectedItem();
        if (item == null || index < 0 || index >= item.more.size()) {
            return;
        }
        this.mode = Mode.NORMAL;
        this.moreOpen.target(0.0F);
        UxRender.sound("click");
        item.more.get(index).run().accept(this);
    }

    private void bindKey(int key) {
        Module module = this.bindTarget;
        this.mode = Mode.NORMAL;
        this.bindTarget = null;
        if (module == null || key == 256) {
            return;
        }
        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        if (key == 259 || key == 261) {
            keys.unbind(module);
            StatusPill.post(UxIcons.KEY, "Unbound " + module.getName(), null);
            return;
        }
        String name = KeyManager.migrateGlfwKey(key);
        if (name != null) {
            keys.bindModule(name, module);
            StatusPill.post(UxIcons.KEY, module.getName() + " bound", PaletteIndex.keyLabel(name));
        }
    }

    @Override
    public void charTyped(char typed) {
        // No Ctrl check: GLFW sends no characters for Ctrl+letter shortcuts, and a held Ctrl (sprinting) must not
        // block typing.
        if (this.closed || this.mode != Mode.NORMAL || typed < 32 || typed == 127) {
            return;
        }
        if (this.query.isEmpty() && System.currentTimeMillis() - this.openedAtMs < 150L) {
            // the character of the key that opened us (`, or whatever the palette is bound to)
            return;
        }
        if (this.query.length() < 64) {
            this.setQuery(this.query.toString() + typed);
        }
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        if (mouseX != this.mouseX || mouseY != this.mouseY) {
            this.mouseMoved = this.mouseX >= 0;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        if (this.closed) {
            return true;
        }
        if (this.mode == Mode.MORE) {
            int index = this.moreIndexAt(mouseX, mouseY);
            if (index >= 0) {
                this.runMore(index);
            } else {
                this.mode = Mode.NORMAL;
                this.moreOpen.target(0.0F);
            }
            return true;
        }
        float px = this.panelX(), py = this.panelY(), pw = this.panelW();
        if (mouseX < px || mouseX > px + pw || mouseY < py || mouseY > py + this.panelH.peek()) {
            this.closeQuietly();
            return true;
        }
        Row row = this.rowAt(mouseX, mouseY);
        if (row != null) {
            this.selected = this.selectable.indexOf(row);
            this.highlight.target(row.y());
            if (button == 1) {
                this.openMore();
            } else {
                this.runSelected();
            }
        }
        return true;
    }

    @Override
    public void voidEvent3(float amount) {
        this.scroll.fling(-amount * 60.0F);
    }

    private Row rowAt(int mx, int my) {
        float px = this.panelX(), listTop = this.panelY() + SEARCH_H + 1;
        if (mx < px || mx > px + this.panelW() || my < listTop || my > listTop + this.listH()) {
            return null;
        }
        float y = my - listTop + this.scroll.getPosition();
        for (Row row : this.selectable) {
            if (y >= row.y() && y < row.y() + row.h()) {
                return row;
            }
        }
        return null;
    }

    private int moreIndexAt(int mx, int my) {
        float[] box = this.moreBox();
        if (box == null || mx < box[0] || mx > box[0] + MORE_W || my < box[1] + 6 || my > box[1] + box[2] - 6) {
            return -1;
        }
        return (int) ((my - box[1] - 6) / MORE_ROW);
    }

    /** x, y, height of the Alt+Return menu, or null. */
    private float[] moreBox() {
        Row row = this.selectedRow();
        if (row == null) {
            return null;
        }
        float h = row.item().more.size() * MORE_ROW + 12;
        float x = this.panelX() + this.panelW() - MORE_W - 14;
        float listTop = this.panelY() + SEARCH_H + 1;
        float y = listTop + row.y() - this.scroll.getPosition() + ROW_H - 4;
        float bottomLimit = this.panelY() + this.panelH.peek() - 8;
        if (y + h > bottomLimit) {
            y = Math.max(this.panelY() + 8, listTop + row.y() - this.scroll.getPosition() - h + 4);
        }
        return new float[]{x, y, h};
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        if (this.closed && UxScreens.closeFinished(this, this.open)) {
            return;
        }
        float o = Math.max(0.0F, Math.min(1.0F, this.open.get()));
        this.panelH.target(this.targetPanelH());
        float ph = this.panelH.get();
        float px = this.panelX(), py = this.panelY(), pw = this.panelW();

        // hover moves the selection only when the mouse really moved (keyboard keeps control otherwise)
        if (this.mouseMoved && this.mode == Mode.NORMAL) {
            Row hover = this.rowAt(this.mouseX, this.mouseY);
            if (hover != null && this.selectable.indexOf(hover) != this.selected) {
                this.selected = this.selectable.indexOf(hover);
                this.highlight.target(hover.y());
            }
            this.mouseMoved = false;
        }

        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(UxRender.TEXT, 0.16F * o));

        GL11.glPushMatrix();
        float scale = 0.965F + 0.035F * o;
        float cx = px + pw / 2.0F, cy = py + 40.0F;
        GL11.glTranslatef(cx, cy, 0.0F);
        GL11.glScalef(scale, scale, 1.0F);
        GL11.glTranslatef(-cx, -cy, 0.0F);

        UxRender.panel(px, py, pw, ph, RADIUS, o);
        this.drawSearch(px, py, pw, o);

        float listTop = py + SEARCH_H;
        float listH = Math.max(0.0F, ph - SEARCH_H - FOOTER_H - 1);
        if (listH > 0.5F) {
            UxRender.hairline(px, listTop, pw, alpha(UxRender.TEXT, 0.07F * o));
            UxRender.clip(px, listTop + 1, pw, listH);
            this.drawList(px, listTop + 1, pw, listH, o);
            UxRender.unclip();
        }
        float footY = py + ph - FOOTER_H;
        UxRender.hairline(px, footY, pw, alpha(UxRender.TEXT, 0.07F * o));
        this.drawFooter(px, footY, pw, o);

        float m = Math.max(0.0F, Math.min(1.0F, this.moreOpen.get()));
        if (m > 0.01F) {
            this.drawMore(m * o);
        }
        GL11.glPopMatrix();
    }

    private void drawSearch(float px, float py, float pw, float o) {
        UxIcons.SEARCH.draw(px + 32, py + SEARCH_H / 2.0F, 22, alpha(UxRender.TEXT, 0.45F * o));
        float tx = px + 58;
        float ty = py + (SEARCH_H - UxRender.height(UxRender.LIGHT25)) / 2.0F;
        String q = this.query.toString();
        if (q.isEmpty()) {
            UxRender.text(UxRender.LIGHT25, tx, ty, "Search modules, settings, waypoints...", alpha(UxRender.TEXT, 0.3F * o));
        } else {
            UxRender.textFit(UxRender.LIGHT25, tx, ty, q, (int) (pw - 58 - 40), alpha(UxRender.TEXT, 0.85F * o));
        }
        // caret: soft blink
        long t = SigmaClock.millis() - this.openedAt;
        float blink = 0.5F + 0.5F * (float) Math.cos(t / 530.0 * Math.PI);
        float caretX = tx + Math.min(UxRender.width(UxRender.LIGHT25, q), pw - 98) + 2;
        UxRender.rect(caretX, py + 21, 2.0F, SEARCH_H - 42, alpha(UxRender.ACCENT, (0.35F + 0.65F * blink) * o));
    }

    private void drawList(float px, float top, float pw, float listH, float o) {
        float s = this.scroll.update(0.0F, Math.max(0.0F, this.contentH - this.listH()));
        if (this.rows.isEmpty()) {
            UxIcons.SEARCH.draw(px + pw / 2.0F, top + 34, 26, alpha(UxRender.TEXT, 0.22F * o));
            UxRender.textCentered(UxRender.LIGHT18, px + pw / 2.0F, top + 54, "No results for \"" + this.query + "\"", alpha(UxRender.TEXT, 0.45F * o));
            return;
        }
        float hy = top + this.highlight.get() - s;
        if (this.selectedRow() != null) {
            UxRender.round(px + 8, hy + 2, pw - 16, ROW_H - 4, 10, alpha(UxRender.ACCENT, 0.11F * o));
        }
        for (Row row : this.rows) {
            float y = top + row.y() - s;
            if (y + row.h() < top || y > top + listH) {
                continue;
            }
            if (row.header() != null) {
                UxRender.text(UxRender.LIGHT14, px + 22, y + 10, row.header().toUpperCase(java.util.Locale.ROOT), alpha(UxRender.TEXT, 0.4F * o));
            } else {
                this.drawRow(row.item(), px, y, pw, row == this.selectedRow(), o);
            }
        }
    }

    private void drawRow(PaletteItem item, float px, float y, float pw, boolean selected, float o) {
        float chipX = px + 22, chipY = y + 9;
        boolean on = item.state != null && item.state.getAsBoolean() && item.kind == PaletteItem.Kind.MODULE;
        UxRender.round(chipX, chipY, 28, 28, 8, on ? alpha(UxRender.ACCENT, o) : alpha(UxRender.ACCENT, 0.1F * o));
        item.icon.draw(chipX + 14, chipY + 14, 16, on ? alpha(UxRender.WHITE, o) : alpha(UxRender.ACCENT, o));

        float rightEdge = px + pw - 24;
        // right side: switch, key cap or detail
        if (item.state != null) {
            Spring knob = this.knobs.computeIfAbsent(item.key, k -> new Spring(item.state.getAsBoolean() ? 1 : 0, Spring.FAST_OMEGA));
            float k = knob.target(item.state.getAsBoolean() ? 1 : 0).get();
            float sw = 34, sh = 20;
            float sx = rightEdge - sw, sy = y + (ROW_H - sh) / 2.0F;
            UxRender.round(sx, sy, sw, sh, sh / 2, UxRender.mix(alpha(UxRender.TEXT, 0.12F * o), alpha(UxRender.ACCENT, o), k));
            UxRender.shadow(sx + 2 + k * (sw - sh), sy + 2, sh - 4, sh - 4, (sh - 4) / 2, 4, 1, 0.15F * o);
            UxRender.circle(sx + sh / 2 + k * (sw - sh), sy + sh / 2, sh / 2 - 2, alpha(UxRender.WHITE, o));
            rightEdge = sx - 12;
        }
        String right = item.right == null ? null : item.right.get();
        if (right != null && !right.isEmpty()) {
            if (item.kind == PaletteItem.Kind.MODULE) {
                rightEdge = keycap(rightEdge, y + (ROW_H - 20) / 2.0F, right, o) - 10;
            } else if (item.rightTabular) {
                UxRender.tabularRight(UxRender.LIGHT14, rightEdge, y + 15, right, alpha(UxRender.TEXT, 0.5F * o));
                rightEdge -= UxRender.tabularWidth(UxRender.LIGHT14, right) + 12;
            } else {
                int w = UxRender.width(UxRender.LIGHT14, right);
                UxRender.text(UxRender.LIGHT14, rightEdge - w, y + 15, right, alpha(UxRender.TEXT, 0.5F * o));
                rightEdge -= w + 12;
            }
        }
        if (UxStore.isPinned(item.key)) {
            UxIcons.PIN.draw(rightEdge - 7, y + ROW_H / 2.0F, 13, alpha(UxRender.TEXT, 0.3F * o));
            rightEdge -= 20;
        }

        float tx = px + 62;
        int maxW = (int) (rightEdge - tx - 8);
        highlighted(UxRender.LIGHT20, tx, y + 5, item.title, item.matches, maxW, alpha(UxRender.TEXT, 0.85F * o), alpha(UxRender.ACCENT, o));
        if (!item.subtitle.isEmpty()) {
            UxRender.textFit(UxRender.LIGHT14, tx, y + 26, item.subtitle, maxW, alpha(UxRender.TEXT, 0.45F * o));
        }
    }

    /** Text with the matched characters in the accent colour. */
    private static void highlighted(UxRender.Font font, float x, float y, String text, int[] matches, int maxW, int color, int hi) {
        if (matches.length == 0 || UxRender.width(font, text) > maxW) {
            UxRender.textFit(font, x, y, text, maxW, color);
            return;
        }
        boolean[] mark = new boolean[text.length()];
        for (int i : matches) {
            if (i >= 0 && i < mark.length) {
                mark[i] = true;
            }
        }
        float pen = x;
        int start = 0;
        for (int i = 1; i <= text.length(); i++) {
            if (i == text.length() || mark[i] != mark[start]) {
                String run = text.substring(start, i);
                UxRender.text(font, pen, y, run, mark[start] ? hi : color);
                pen += UxRender.width(font, run);
                start = i;
            }
        }
    }

    /** A key cap ending at {@code right}; returns its left edge. */
    private static float keycap(float right, float y, String label, float o) {
        float w = Math.max(20, UxRender.width(UxRender.LIGHT14, label) + 12);
        float x = right - w;
        UxRender.round(x, y, w, 20, 5, alpha(UxRender.TEXT, 0.06F * o));
        UxRender.textCentered(UxRender.LIGHT14, x + w / 2.0F, y + 2, label, alpha(UxRender.TEXT, 0.55F * o));
        return x;
    }

    /** A key cap holding an icon; returns its right edge. */
    private static float iconCap(float x, float y, UxIcons icon, float o) {
        UxRender.round(x, y, 22, 20, 5, alpha(UxRender.TEXT, 0.06F * o));
        icon.draw(x + 11, y + 10, 12, alpha(UxRender.TEXT, 0.55F * o));
        return x + 22;
    }

    private static float textCap(float x, float y, String label, float o) {
        float w = Math.max(20, UxRender.width(UxRender.LIGHT12, label) + 10);
        UxRender.round(x, y, w, 20, 5, alpha(UxRender.TEXT, 0.06F * o));
        UxRender.textCentered(UxRender.LIGHT12, x + w / 2.0F, y + 3, label, alpha(UxRender.TEXT, 0.55F * o));
        return x + w;
    }

    private static float hint(float x, float y, String label, float o) {
        UxRender.text(UxRender.LIGHT14, x, y + 2, label, alpha(UxRender.TEXT, 0.45F * o));
        return x + UxRender.width(UxRender.LIGHT14, label);
    }

    private void drawFooter(float px, float y, float pw, float o) {
        float cy = y + (FOOTER_H - 20) / 2.0F;
        if (this.mode == Mode.BIND && this.bindTarget != null) {
            UxIcons.KEY.draw(px + 30, cy + 10, 16, alpha(UxRender.ACCENT, o));
            float x = hint(px + 46, cy, "Press a key for " + this.bindTarget.getName(), o) + 16;
            x = textCap(x, cy, "Esc", o) + 6;
            x = hint(x, cy, "cancel", o) + 14;
            x = textCap(x, cy, "Backspace", o) + 6;
            hint(x, cy, "unbind", o);
            return;
        }
        PaletteItem item = this.selectedItem();
        float x = px + 20;
        if (item != null) {
            x = iconCap(x, cy, UxIcons.RETURN, o) + 6;
            x = hint(x, cy, verb(item), o) + 16;
            if (item.tab != null) {
                x = textCap(x, cy, "Tab", o) + 6;
                x = hint(x, cy, "Toggle", o) + 16;
            }
            if (!item.more.isEmpty()) {
                x = textCap(x, cy, "Alt", o) + 3;
                x = iconCap(x, cy, UxIcons.RETURN, o) + 6;
                hint(x, cy, "More", o);
            }
        }
        float escW = UxRender.width(UxRender.LIGHT14, "Close");
        float ex = px + pw - 20 - escW;
        hint(ex, cy, "Close", o);
        textCap(ex - 6 - Math.max(20, UxRender.width(UxRender.LIGHT12, "Esc") + 10), cy, "Esc", o);
    }

    private static String verb(PaletteItem item) {
        return switch (item.kind) {
            case MODULE -> item.state != null && item.state.getAsBoolean() ? "Disable" : "Enable";
            case WAYPOINT -> "Go";
            case SETTING -> "Open setting";
            case COMMAND -> item.key.equals("command-line") ? "Run" : "Complete";
            case FRIEND -> "Follow";
            case ACTION -> "Open";
        };
    }

    private void drawMore(float a) {
        float[] box = this.moreBox();
        PaletteItem item = this.selectedItem();
        if (box == null || item == null) {
            return;
        }
        float x = box[0], y = box[1] + (1 - a) * -6, h = box[2];
        UxRender.shadow(x, y, MORE_W, h, 10, 18, 5, 0.14F * a);
        UxRender.round(x, y, MORE_W, h, 10, alpha(UxRender.WHITE, a));
        UxRender.round(x + 6, y + 6 + this.moreHighlight.get(), MORE_W - 12, MORE_ROW, 7, alpha(UxRender.ACCENT, 0.12F * a));
        for (int i = 0; i < item.more.size(); i++) {
            PaletteItem.Action action = item.more.get(i);
            float ry = y + 6 + i * MORE_ROW;
            action.icon().draw(x + 24, ry + MORE_ROW / 2.0F, 15, alpha(i == this.moreSelected ? UxRender.ACCENT : UxRender.TEXT, (i == this.moreSelected ? 1.0F : 0.55F) * a));
            UxRender.text(UxRender.LIGHT18, x + 42, ry + (MORE_ROW - UxRender.height(UxRender.LIGHT18)) / 2.0F, action.label(), alpha(UxRender.TEXT, 0.8F * a));
        }
    }

    @Override
    public int getFPS() {
        return 60;
    }

    /** For the dev harness: the visible results, top to bottom. */
    public List<PaletteItem> visibleItems() {
        List<PaletteItem> items = new ArrayList<>();
        for (Row row : this.selectable) {
            items.add(row.item());
        }
        return items;
    }

    /** For the dev harness: selects the first result whose key starts with {@code prefix}. */
    public boolean selectKey(String prefix) {
        for (int i = 0; i < this.selectable.size(); i++) {
            if (this.selectable.get(i).item().key.startsWith(prefix)) {
                this.selected = i;
                this.highlight.target(this.selectable.get(i).y());
                this.ensureVisible(this.selectable.get(i));
                return true;
            }
        }
        return false;
    }
}
