package com.mentalfrostbyte.jello.gui.impl.jello.ingame;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.ScrollMomentum;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.InputMappings;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.SpotlightDialog;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.Row;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.RowType;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import com.mentalfrostbyte.jello.gui.host.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Spotlight, the client's one search (` by default; old "Spotlight" and "Command Palette" binds open it too).
 * <p>
 * It looks like the 1.16 Spotlight: a centred rounded bar with the search icon and "Search...", and nothing else until
 * you type. Results then appear beneath it in a card of the same style, grouped by kind (modules, settings, actions,
 * waypoints, commands, friends, profiles), each row with a small kind icon and a right-aligned hint: its key bind,
 * ON / OFF, or its value. Down on the empty bar lists pinned and recent results and the actions.
 * <ul>
 *   <li>Return runs the selected result: toggles a module, opens a setting in the ClickGUI (scrolled to it, with a
 *   pulse), goes to a waypoint, completes a command, runs an action.</li>
 *   <li>Tab toggles a module, a boolean setting or a switch in place; Alt+Return (or a right click) opens more
 *   actions: Bind, Pin, Copy coords, Edit.</li>
 *   <li>Up/Down, Page Up/Down and the mouse move the selection; the wheel scrolls with momentum.</li>
 * </ul>
 * The search is {@link SpotlightSearch} over {@link PaletteIndex}; it runs when the text changes, never per frame, and
 * the rows cache their layout, so a list of a hundred results or more draws without allocating.
 */
public class SpotlightScreen extends Screen implements SpotlightHost {
    public static final String SCREEN_NAME = KeyManager.SPOTLIGHT_SCREEN;

    /** The 1.16 bar: 675 x 60 at a quarter of the height. */
    private static final int BAR_W = 675;
    private static final int BAR_H = 60;
    private static final float GAP = 8.0F;
    private static final float RADIUS = 10.0F;
    private static final float PAD = 6.0F;
    private static final float ROW_H = 40.0F;
    private static final float HEADER_H = 26.0F;
    private static final float MORE_ROW_H = 32.0F;
    private static final float MESSAGE_H = 56.0F;
    /** Column of the kind icons, under the bar's search icon; text starts under the field's text. */
    private static final float ICON_X = 30.0F;
    private static final float TEXT_X = 54.0F;
    private static final float RIGHT_PAD = 20.0F;
    private static final float MENU_W = 210.0F;
    private static final float MENU_ROW = 34.0F;
    /** How often a visible row re-reads its hint (value, distance, key). */
    private static final long HINT_MS = 400L;
    private static final String ON = "ON";
    private static final String OFF = "OFF";

    private enum Mode {NORMAL, MORE, BIND}

    public final SpotlightDialog bar;
    private final SpotlightSearch search = new SpotlightSearch();
    private List<PaletteItem> all;
    private final List<Row> selectable = new ArrayList<>();
    private int selected;
    private float contentH;
    private Mode mode = Mode.NORMAL;
    private int menuSelected;
    private Module bindTarget;
    private String bindPrompt;
    private boolean closed;
    /** The Alt+Return menu's x, y and height, refreshed by {@link #menuBox()}. */
    private final float[] menuBox = new float[3];
    private final long openedAt = System.currentTimeMillis();

    private final Spring highlight = new Spring(Spring.QUICK).precision(0.25F);
    private final Spring cardH = new Spring(Spring.GENTLE).precision(0.25F);
    private final Spring menuOpen = new Spring(Spring.SNAPPY);
    private final Spring menuHighlight = new Spring(Spring.QUICK).precision(0.25F);
    private final ScrollMomentum scroll = new ScrollMomentum();

    private int mouseX = -1;
    private int mouseY = -1;
    private boolean mouseMoved;
    private float onW = -1;
    private float offW;

    public SpotlightScreen() {
        super(SCREEN_NAME);
        this.setListening(false);
        int barW = Math.min(BAR_W, this.getWidthA() - 40);
        this.addToList(this.bar = new SpotlightDialog(this, "search", (this.getWidthA() - barW) / 2, (int) ((float) this.heightA * 0.25F), barW, BAR_H, true));
        this.bar.query.addChangeListener(field -> this.research());
        this.all = PaletteIndex.build();
    }

    /** Opens the Spotlight (the "Spotlight" screen, so GuiManager hosts it as for a key bind). */
    public static void open() {
        if (!UxScreens.openByName(SCREEN_NAME) && UxRender.jello()) {
            UxScreens.open(SpotlightScreen::new);
        }
    }

    // =====================================================================================================
    // Search
    // =====================================================================================================

    public String query() {
        return this.bar.query.getText();
    }

    @Override
    public void setQuery(String text) {
        this.bar.query.setText(text);
        this.bar.query.setFocused(true);
        this.bar.query.keyPressed(GLFW.GLFW_KEY_END);
        this.research();
    }

    @Override
    public void rebuild() {
        int keep = this.selected;
        this.all = PaletteIndex.build();
        this.mode = Mode.NORMAL;
        this.menuOpen.setTarget(0.0F);
        this.research();
        this.select(Math.min(keep, Math.max(0, this.selectable.size() - 1)), false);
    }

    /** Runs the search for the current text and lays the rows out. */
    private void research() {
        this.search.search(this.query(), this.all, UxStore::isPinned, UxStore.recents());
        this.layoutRows();
        this.scroll.snapTo(0.0F);
        this.selected = 0;
        Row row = this.selectedRow();
        if (row != null) {
            this.highlight.snapTo(row.y);
        }
        this.updateGhost();
    }

    private void layoutRows() {
        this.selectable.clear();
        float y = PAD;
        for (Row row : this.search.rows()) {
            row.y = y;
            row.h = row.type == RowType.HEADER ? HEADER_H : row.type == RowType.MORE ? MORE_ROW_H : ROW_H;
            y += row.h;
            if (row.selectable()) {
                this.selectable.add(row);
            }
        }
        this.contentH = this.search.rows().isEmpty() ? 0.0F : y + PAD;
    }

    /** The 1.16 completion: the selected result's title when it starts with the text, with " - Enabled" for modules. */
    private void updateGhost() {
        String q = this.query();
        PaletteItem item = this.selectedItem();
        if (item == null || q.isEmpty() || this.mode == Mode.BIND || !item.title.regionMatches(true, 0, q, 0, q.length())) {
            this.bar.ghost = null;
            return;
        }
        String ghost = q + item.title.substring(q.length());
        if (item.kind == PaletteItem.Kind.MODULE && item.state != null) {
            ghost += item.state.getAsBoolean() ? " - Enabled" : " - Disabled";
        }
        this.bar.ghost = ghost;
    }

    private Row selectedRow() {
        return this.selectable.isEmpty() ? null : this.selectable.get(Math.max(0, Math.min(this.selected, this.selectable.size() - 1)));
    }

    public PaletteItem selectedItem() {
        Row row = this.selectedRow();
        return row == null ? null : row.item;
    }

    private void select(int index, boolean wrap) {
        if (this.selectable.isEmpty()) {
            return;
        }
        int n = this.selectable.size();
        this.selected = wrap ? Math.floorMod(index, n) : Math.max(0, Math.min(n - 1, index));
        Row row = this.selectedRow();
        this.highlight.setTarget(row.y);
        this.ensureVisible(row);
        this.updateGhost();
    }

    private void ensureVisible(Row row) {
        float listH = this.listH();
        float top = row.y;
        // keep the group header in view when the first row of a group is selected
        int index = this.search.rows().indexOf(row);
        if (index > 0 && this.search.rows().get(index - 1).type == RowType.HEADER) {
            top -= HEADER_H;
        }
        float max = Math.max(0.0F, this.contentH - listH);
        float rest = Math.max(0.0F, Math.min(this.scroll.restingPosition(), max));
        float s = rest;
        if (top - PAD < s) {
            s = Math.max(0.0F, top - PAD);
        } else if (row.y + row.h + PAD > s + listH) {
            s = row.y + row.h + PAD - listH;
        }
        this.scroll.fling(Math.max(0.0F, Math.min(s, max)) - rest);
    }

    // =====================================================================================================
    // What results can ask (SpotlightHost)
    // =====================================================================================================

    @Override
    public void closeQuietly() {
        if (!this.closed) {
            this.closed = true;
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null && host.getRoot() == this) {
                Minecraft.getInstance().gui.setScreen(null);
            }
        }
    }

    @Override
    public void startBind(Module module) {
        this.bindTarget = module;
        this.bindPrompt = "Press a key for " + module.getName();
        this.mode = Mode.BIND;
        this.menuOpen.setTarget(0.0F);
        this.updateGhost();
    }

    /** Return on the selected row: runs the result, or expands a "Show N more" row. */
    public void runSelected() {
        Row row = this.selectedRow();
        if (row == null) {
            return;
        }
        if (row.type == RowType.MORE) {
            this.expand(row);
            return;
        }
        PaletteItem item = row.item;
        if (item.run != null) {
            UxRender.sound("click");
            remember(item);
            item.run.accept(this);
        }
    }

    /** Shows the rest of a group, keeping the selection on the first row it reveals. */
    private void expand(Row more) {
        PaletteItem.Kind kind = more.kind;
        int index = this.selectable.indexOf(more);
        this.search.expand(kind);
        float keepScroll = this.scroll.getPosition();
        this.search.search(this.query(), this.all, UxStore::isPinned, UxStore.recents());
        this.layoutRows();
        this.scroll.snapTo(keepScroll);
        this.selected = Math.max(0, Math.min(index, this.selectable.size() - 1));
        Row row = this.selectedRow();
        if (row != null) {
            this.highlight.snapTo(row.y);
            this.ensureVisible(row);
        }
        this.updateGhost();
    }

    public void tabSelected() {
        PaletteItem item = this.selectedItem();
        if (item != null && item.tab != null) {
            item.tab.run();
            remember(item);
            UxRender.sound("switch");
            Row row = this.selectedRow();
            if (row != null) {
                row.viewHintAt = 0L;
            }
            this.updateGhost();
        }
    }

    public void openMore() {
        PaletteItem item = this.selectedItem();
        if (item != null && !item.more.isEmpty()) {
            this.mode = Mode.MORE;
            this.menuSelected = 0;
            this.menuHighlight.snapTo(0.0F);
            this.menuOpen.setTarget(1.0F);
        }
    }

    /** Runs entry {@code index} of the Alt+Return menu. */
    public void runMore(int index) {
        PaletteItem item = this.selectedItem();
        if (item == null || index < 0 || index >= item.more.size()) {
            return;
        }
        this.mode = Mode.NORMAL;
        this.menuOpen.setTarget(0.0F);
        UxRender.sound("click");
        item.more.get(index).run().accept(this);
    }

    private static void remember(PaletteItem item) {
        if (!"command-line".equals(item.key)) {
            UxStore.addRecent(item.key);
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    private static boolean down(int a, int b) {
        long handle = Minecraft.getInstance().getWindow().handle();
        return InputMappings.isKeyDown(handle, a) || InputMappings.isKeyDown(handle, b);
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
            this.menuKey(key);
            return;
        }
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> this.closeQuietly();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (down(GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT)) {
                    this.openMore();
                } else {
                    this.runSelected();
                }
            }
            case GLFW.GLFW_KEY_TAB -> this.tabSelected();
            case GLFW.GLFW_KEY_DOWN -> {
                if (this.selectable.isEmpty() && this.query().isBlank() && !this.search.browsing()) {
                    // Down on the empty bar: pinned, recent, actions
                    this.search.setBrowse(true);
                    this.research();
                } else {
                    this.select(this.selected + 1, true);
                }
            }
            case GLFW.GLFW_KEY_UP -> this.select(this.selected - 1, true);
            case GLFW.GLFW_KEY_PAGE_DOWN -> this.select(this.selected + 5, false);
            case GLFW.GLFW_KEY_PAGE_UP -> this.select(this.selected - 5, false);
            default -> {
                if (key == GLFW.GLFW_KEY_SPACE && down(GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL)) {
                    // the first default key, still a way to close
                    this.closeQuietly();
                    return;
                }
                if (this.query().isEmpty() && this.isOwnKey(key)) {
                    // the Spotlight's key on the empty bar closes it again
                    this.closeQuietly();
                    return;
                }
                super.keyPressed(key);
            }
        }
    }

    /** True for the key bound to the Spotlight (or to its old "Command Palette" name). */
    private boolean isOwnKey(int key) {
        Client client = Client.getInstance();
        if (client.moduleManager == null || System.currentTimeMillis() - this.openedAt < 150L) {
            return false;
        }
        String name = KeyManager.migrateGlfwKey(key);
        KeyManager keys = client.moduleManager.getKeyManager();
        return name != null && (name.equals(keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN)) || name.equals(keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN)));
    }

    private void menuKey(int key) {
        PaletteItem item = this.selectedItem();
        int n = item == null ? 0 : item.more.size();
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_LEFT -> {
                this.mode = Mode.NORMAL;
                this.menuOpen.setTarget(0.0F);
            }
            case GLFW.GLFW_KEY_DOWN -> this.menuSelect(this.menuSelected + 1, n);
            case GLFW.GLFW_KEY_UP -> this.menuSelect(this.menuSelected - 1, n);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> this.runMore(this.menuSelected);
            default -> {
            }
        }
    }

    private void menuSelect(int index, int n) {
        if (n > 0) {
            this.menuSelected = Math.floorMod(index, n);
            this.menuHighlight.setTarget(this.menuSelected * MENU_ROW);
        }
    }

    private void bindKey(int key) {
        Module module = this.bindTarget;
        this.mode = Mode.NORMAL;
        this.bindTarget = null;
        this.updateGhost();
        if (module == null || key == GLFW.GLFW_KEY_ESCAPE) {
            return;
        }
        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
            keys.unbind(module);
            StatusPill.post(UxIcons.KEY, "Unbound " + module.getName(), null);
        } else {
            String name = KeyManager.migrateGlfwKey(key);
            if (name != null) {
                keys.bindModule(name, module);
                StatusPill.post(UxIcons.KEY, module.getName() + " bound", PaletteIndex.keyLabel(name));
            }
        }
        for (Row row : this.search.rows()) {
            row.viewHintAt = 0L;
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.closed || this.mode != Mode.NORMAL) {
            return;
        }
        if (this.query().isEmpty() && System.currentTimeMillis() - this.openedAt < 150L) {
            // the character of the key that opened us
            return;
        }
        super.charTyped(typed);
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
            int index = this.menuIndexAt(mouseX, mouseY);
            if (index >= 0) {
                this.runMore(index);
            } else {
                this.mode = Mode.NORMAL;
                this.menuOpen.setTarget(0.0F);
            }
            return true;
        }
        Row row = this.rowAt(mouseX, mouseY);
        if (row != null) {
            this.selected = this.selectable.indexOf(row);
            this.highlight.setTarget(row.y);
            this.updateGhost();
            if (button == 1) {
                this.openMore();
            } else {
                this.runSelected();
            }
            return true;
        }
        if (this.bar.method13114(mouseX, mouseY) || this.insideCard(mouseX, mouseY)) {
            return super.onClick(mouseX, mouseY, button);
        }
        this.closeQuietly();
        return true;
    }

    @Override
    public void voidEvent3(float amount) {
        this.scroll.fling(-amount * 60.0F);
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    private float cardX() {
        return this.bar.getXA();
    }

    private float cardY() {
        return this.bar.getYA() + BAR_H + GAP;
    }

    private float cardW() {
        return this.bar.getWidthA();
    }

    private float listMax() {
        return Math.max(ROW_H * 3, Math.min(this.heightA - this.cardY() - 40.0F, 9 * ROW_H + 2 * HEADER_H + 2 * PAD));
    }

    private float listH() {
        return Math.min(this.contentH, this.listMax());
    }

    private boolean showsMessage() {
        return this.mode == Mode.BIND || (this.search.rows().isEmpty() && !this.query().isBlank());
    }

    private float targetCardH() {
        if (this.showsMessage()) {
            return MESSAGE_H;
        }
        return this.search.rows().isEmpty() ? 0.0F : this.listH();
    }

    private boolean insideCard(int mx, int my) {
        float h = this.cardH.get();
        return h > 1.0F && mx >= this.cardX() && mx <= this.cardX() + this.cardW() && my >= this.cardY() && my <= this.cardY() + h;
    }

    private Row rowAt(int mx, int my) {
        if (this.showsMessage() || !this.insideCard(mx, my)) {
            return null;
        }
        float y = my - this.cardY() + this.scroll.getPosition();
        for (int i = 0, n = this.selectable.size(); i < n; i++) {
            Row row = this.selectable.get(i);
            if (y >= row.y && y < row.y + row.h) {
                return row;
            }
        }
        return null;
    }

    private int menuIndexAt(int mx, int my) {
        float[] box = this.menuBox();
        if (box == null || mx < box[0] || mx > box[0] + MENU_W || my < box[1] + 6 || my > box[1] + box[2] - 6) {
            return -1;
        }
        return (int) ((my - box[1] - 6) / MENU_ROW);
    }

    /** x, y, height of the Alt+Return menu (one reused array), or null. */
    private float[] menuBox() {
        Row row = this.selectedRow();
        if (row == null || row.item == null) {
            return null;
        }
        float h = row.item.more.size() * MENU_ROW + 12;
        float x = this.cardX() + this.cardW() - MENU_W - 14;
        float rowTop = this.cardY() + row.y - this.scroll.getPosition();
        float y = rowTop + ROW_H - 2;
        if (y + h > this.heightA - 10) {
            y = Math.max(10.0F, rowTop - h + 2);
        }
        this.menuBox[0] = x;
        this.menuBox[1] = y;
        this.menuBox[2] = h;
        return this.menuBox;
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        if (this.closed) {
            return;
        }
        if (this.onW < 0) {
            this.onW = UxRender.width(UxRender.LIGHT14, ON);
            this.offW = UxRender.width(UxRender.LIGHT14, OFF);
        }
        // hover moves the selection only when the mouse really moved, so the keyboard keeps control otherwise
        if (this.mouseMoved && this.mode == Mode.NORMAL) {
            Row hover = this.rowAt(this.mouseX, this.mouseY);
            if (hover != null && this.selectable.indexOf(hover) != this.selected) {
                this.selected = this.selectable.indexOf(hover);
                this.highlight.setTarget(hover.y);
                this.updateGhost();
            }
            this.mouseMoved = false;
        }

        float target = this.targetCardH();
        if (this.cardH.getTarget() != target) {
            this.cardH.setTarget(target);
        }
        float ch = this.cardH.get();
        if (ch > 1.0F) {
            this.drawCard(ch);
        }
        super.draw(partialTicks);
        float m = Math.max(0.0F, Math.min(1.0F, this.menuOpen.get()));
        if (m > 0.01F) {
            this.drawMenu(m);
        }
    }

    /** The results card: the bar's shadow, white body and corners, then the rows clipped to its animated height. */
    private void drawCard(float ch) {
        float x = this.cardX(), y = this.cardY(), w = this.cardW();
        float a = Math.min(1.0F, ch / Math.max(1.0F, Math.min(this.targetCardH(), 80.0F)));
        // the bar's own 1.16 shadows and body
        RenderUtil.drawRoundedRect(x + 5, y + 5, w - 10, ch - 10, 9.0F, 0.9F * a);
        RenderUtil.drawRoundedRect(x + 5, y + 5, w - 10, ch - 10, 30.0F, 0.4F * a);
        UxRender.round(x, y, w, ch, RADIUS, UxRender.alpha(UxRender.WHITE, a));
        UxRender.clip(x, y, w, ch);
        if (this.showsMessage()) {
            this.drawMessage(x, y, w, a);
        } else {
            this.drawRows(x, y, w, ch, a);
        }
        UxRender.unclip();
    }

    private void drawMessage(float x, float y, float w, float a) {
        float ty = y + (MESSAGE_H - UxRender.height(UxRender.LIGHT20)) / 2.0F;
        if (this.mode == Mode.BIND && this.bindTarget != null) {
            UxIcons.KEY.draw(x + ICON_X, y + MESSAGE_H / 2.0F, 16, UxRender.alpha(UxRender.ACCENT, a));
            UxRender.text(UxRender.LIGHT20, x + TEXT_X, ty, this.bindPrompt, UxRender.alpha(UxRender.TEXT, 0.8F * a));
            String hint = "Esc cancels, Backspace unbinds";
            UxRender.text(UxRender.LIGHT14, x + w - RIGHT_PAD - UxRender.width(UxRender.LIGHT14, hint), y + (MESSAGE_H - UxRender.height(UxRender.LIGHT14)) / 2.0F,
                    hint, UxRender.alpha(UxRender.TEXT, 0.45F * a));
            return;
        }
        UxIcons.SEARCH.draw(x + ICON_X, y + MESSAGE_H / 2.0F, 16, UxRender.alpha(UxRender.TEXT, 0.3F * a));
        UxRender.text(UxRender.LIGHT20, x + TEXT_X, ty, "No results", UxRender.alpha(UxRender.TEXT, 0.45F * a));
    }

    private void drawRows(float x, float top, float w, float ch, float a) {
        float s = this.scroll.update(0.0F, Math.max(0.0F, this.contentH - this.listH()));
        Row sel = this.selectedRow();
        if (sel != null && this.mode != Mode.BIND) {
            float hy = top + this.highlight.get() - s;
            UxRender.round(x + 6, hy, w - 12, sel.h, 7, UxRender.alpha(UxRender.TEXT, 0.06F * a));
        }
        long now = System.currentTimeMillis();
        List<Row> rows = this.search.rows();
        for (int r = 0, n = rows.size(); r < n; r++) {
            Row row = rows.get(r);
            float y = top + row.y - s;
            if (y + row.h < top || y > top + ch) {
                continue;
            }
            switch (row.type) {
                case HEADER -> UxRender.text(UxRender.LIGHT12, x + 20, y + row.h - UxRender.height(UxRender.LIGHT12) - 4, row.label,
                        UxRender.alpha(UxRender.TEXT, 0.4F * a));
                case MORE -> UxRender.text(UxRender.LIGHT14, x + TEXT_X, y + (row.h - UxRender.height(UxRender.LIGHT14)) / 2.0F, row.label,
                        UxRender.alpha(UxRender.ACCENT, (row == sel ? 1.0F : 0.75F) * a));
                case ITEM -> this.drawItem(row, x, y, w, row == sel, now, a);
            }
        }
    }

    private void drawItem(Row row, float x, float y, float w, boolean selected, long now, float a) {
        PaletteItem item = row.item;
        if (now - row.viewHintAt > HINT_MS || row.viewLaidOutFor != w) {
            String hint = item.right == null ? null : item.right.get();
            boolean changed = row.viewLaidOutFor != w || (hint == null ? row.viewHint != null : !hint.equals(row.viewHint));
            row.viewHint = hint == null || hint.isEmpty() ? null : hint;
            row.viewHintAt = now;
            if (changed) {
                this.layoutItem(row, w);
            }
        }
        item.icon.draw(x + ICON_X, y + ROW_H / 2.0F, 16, selected ? UxRender.alpha(UxRender.ACCENT, 0.9F * a) : UxRender.alpha(UxRender.TEXT, 0.3F * a));

        UxRender.Font f20 = UxRender.LIGHT20;
        float ty = y + (ROW_H - UxRender.height(f20)) / 2.0F;
        int path = UxRender.alpha(UxRender.TEXT, 0.45F * a);
        for (int i = 0; i < item.path.length && row.viewPathX != null; i++) {
            UxRender.text(f20, x + row.viewPathX[i], ty, item.path[i], path);
            float next = i + 1 < item.path.length ? row.viewPathX[i + 1] : row.viewTitleX;
            UxIcons.CHEVRON_RIGHT.draw(x + next - 9.0F, y + ROW_H / 2.0F, 10, path);
        }
        int text = UxRender.alpha(UxRender.TEXT, 0.85F * a);
        int hi = UxRender.alpha(UxRender.ACCENT, a);
        for (int i = 0; i < row.viewRuns.length; i++) {
            UxRender.text(f20, x + row.viewRunX[i], ty, row.viewRuns[i], row.viewRunMatched[i] ? hi : text);
        }
        if (row.viewSubtitle != null) {
            float sy = ty + (UxRender.height(f20) - UxRender.height(UxRender.LIGHT14)) * 0.8F;
            UxRender.text(UxRender.LIGHT14, x + row.viewSubtitleX, sy, row.viewSubtitle, UxRender.alpha(UxRender.TEXT, 0.35F * a));
        }

        // right: ON / OFF, then the key bind or value, then a pin
        float right = x + w - RIGHT_PAD;
        float hy = y + (ROW_H - UxRender.height(UxRender.LIGHT14)) / 2.0F;
        if (item.state != null) {
            boolean on = item.state.getAsBoolean();
            float tw = on ? this.onW : this.offW;
            UxRender.text(UxRender.LIGHT14, right - tw, hy, on ? ON : OFF, on ? UxRender.alpha(UxRender.ACCENT, a) : UxRender.alpha(UxRender.TEXT, 0.35F * a));
            right -= Math.max(this.onW, this.offW) + 12;
        }
        if (row.viewHint != null) {
            if (usesKeycap(item)) {
                right = keycap(right, y + (ROW_H - 20) / 2.0F, row.viewHint, a) - 10;
            } else if (item.rightTabular) {
                UxRender.tabularRight(UxRender.LIGHT14, right, hy, row.viewHint, UxRender.alpha(UxRender.TEXT, 0.55F * a));
                right -= UxRender.tabularWidth(UxRender.LIGHT14, row.viewHint) + 12;
            } else {
                float tw = UxRender.width(UxRender.LIGHT14, row.viewHint);
                UxRender.text(UxRender.LIGHT14, right - tw, hy, row.viewHint, UxRender.alpha(UxRender.TEXT, 0.55F * a));
                right -= tw + 12;
            }
        }
        if (UxStore.isPinned(item.key)) {
            UxIcons.PIN.draw(right - 7, y + ROW_H / 2.0F, 13, UxRender.alpha(UxRender.TEXT, 0.3F * a));
        }
    }

    /** Module and profile hints are key binds, drawn as key caps. */
    private static boolean usesKeycap(PaletteItem item) {
        return item.kind == PaletteItem.Kind.MODULE || item.key.startsWith("action:profile:");
    }

    /** A key cap ending at {@code right}; returns its left edge. */
    private static float keycap(float right, float y, String label, float a) {
        float w = Math.max(20, UxRender.width(UxRender.LIGHT14, label) + 12);
        float x = right - w;
        UxRender.round(x, y, w, 20, 5, UxRender.alpha(UxRender.TEXT, 0.06F * a));
        UxRender.textCentered(UxRender.LIGHT14, x + w / 2.0F, y + 2, label, UxRender.alpha(UxRender.TEXT, 0.55F * a));
        return x;
    }

    /**
     * Lays out one result for a card {@code w} wide: path segments, the title cut into matched and unmatched runs, and
     * the subtitle cut to the room left before the hint. Runs when the row is first drawn and when its hint changes.
     */
    private void layoutItem(Row row, float w) {
        PaletteItem item = row.item;
        UxRender.Font f20 = UxRender.LIGHT20;
        float pen = TEXT_X;
        row.viewPathX = new float[item.path.length];
        for (int i = 0; i < item.path.length; i++) {
            row.viewPathX[i] = pen;
            pen += UxRender.width(f20, item.path[i]) + 18.0F;
        }
        row.viewTitleX = pen;

        float right = w - RIGHT_PAD;
        if (item.state != null) {
            right -= Math.max(this.onW, this.offW) + 12;
        }
        if (row.viewHint != null) {
            right -= usesKeycap(item) ? Math.max(20, UxRender.width(UxRender.LIGHT14, row.viewHint) + 12) + 10
                    : (item.rightTabular ? UxRender.tabularWidth(UxRender.LIGHT14, row.viewHint) : UxRender.width(UxRender.LIGHT14, row.viewHint)) + 12;
        }
        if (UxStore.isPinned(item.key)) {
            right -= 20;
        }

        String title = item.title;
        float titleW = UxRender.width(f20, title);
        if (pen + titleW > right) {
            // too long even alone: cut it and drop the highlight
            String cut = fit(f20, title, right - pen);
            row.viewRuns = new String[]{cut};
            row.viewRunMatched = new boolean[]{false};
            row.viewRunX = new float[]{pen};
            row.viewSubtitle = null;
            row.viewLaidOutFor = w;
            return;
        }
        this.splitRuns(row, title, pen);
        float subX = pen + titleW + 10.0F;
        float room = right - 8.0F - subX;
        if (!item.subtitle.isEmpty() && room > 40.0F) {
            row.viewSubtitle = fit(UxRender.LIGHT14, item.subtitle, room);
            row.viewSubtitleX = subX;
        } else {
            row.viewSubtitle = null;
        }
        row.viewLaidOutFor = w;
    }

    private void splitRuns(Row row, String title, float x) {
        int[] matches = row.matches;
        if (matches.length == 0) {
            row.viewRuns = new String[]{title};
            row.viewRunMatched = new boolean[]{false};
            row.viewRunX = new float[]{x};
            return;
        }
        boolean[] mark = new boolean[title.length()];
        for (int i : matches) {
            if (i >= 0 && i < mark.length) {
                mark[i] = true;
            }
        }
        List<String> runs = new ArrayList<>();
        List<Boolean> matched = new ArrayList<>();
        int start = 0;
        for (int i = 1; i <= title.length(); i++) {
            if (i == title.length() || mark[i] != mark[start]) {
                runs.add(title.substring(start, i));
                matched.add(mark[start]);
                start = i;
            }
        }
        row.viewRuns = runs.toArray(new String[0]);
        row.viewRunMatched = new boolean[runs.size()];
        row.viewRunX = new float[runs.size()];
        float pen = x;
        for (int i = 0; i < runs.size(); i++) {
            row.viewRunMatched[i] = matched.get(i);
            row.viewRunX[i] = pen;
            pen += UxRender.width(UxRender.LIGHT20, row.viewRuns[i]);
        }
    }

    /** {@code text} cut to {@code maxW} with three dots (Latin-1 fonts have no ellipsis glyph, dots read the same). */
    private static String fit(UxRender.Font font, String text, float maxW) {
        if (UxRender.width(font, text) <= maxW) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty() && UxRender.width(font, cut + "...") > maxW) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut.stripTrailing() + "...";
    }

    private void drawMenu(float a) {
        float[] box = this.menuBox();
        PaletteItem item = this.selectedItem();
        if (box == null || item == null) {
            return;
        }
        float x = box[0], y = box[1] + (1 - a) * -6, h = box[2];
        UxRender.shadow(x, y, MENU_W, h, RADIUS, 18, 5, 0.16F * a);
        UxRender.round(x, y, MENU_W, h, RADIUS, UxRender.alpha(UxRender.WHITE, a));
        UxRender.round(x + 6, y + 6 + this.menuHighlight.get(), MENU_W - 12, MENU_ROW, 7, UxRender.alpha(UxRender.TEXT, 0.06F * a));
        for (int i = 0; i < item.more.size(); i++) {
            PaletteItem.Action action = item.more.get(i);
            float ry = y + 6 + i * MENU_ROW;
            boolean on = i == this.menuSelected;
            action.icon().draw(x + 24, ry + MENU_ROW / 2.0F, 15, on ? UxRender.alpha(UxRender.ACCENT, a) : UxRender.alpha(UxRender.TEXT, 0.45F * a));
            UxRender.text(UxRender.LIGHT18, x + 42, ry + (MENU_ROW - UxRender.height(UxRender.LIGHT18)) / 2.0F, action.label(), UxRender.alpha(UxRender.TEXT, 0.8F * a));
        }
    }

    @Override
    public int getFPS() {
        return 60;
    }

    // =====================================================================================================
    // For the dev harness
    // =====================================================================================================

    /** The selectable results, top to bottom. */
    public List<PaletteItem> visibleItems() {
        List<PaletteItem> items = new ArrayList<>();
        for (Row row : this.selectable) {
            if (row.item != null) {
                items.add(row.item);
            }
        }
        return items;
    }

    /** How many rows the list holds (headers and "more" rows included). */
    public int rowCount() {
        return this.search.rows().size();
    }

    /** Selects the first result whose key starts with {@code prefix}. */
    public boolean selectKey(String prefix) {
        for (int i = 0; i < this.selectable.size(); i++) {
            Row row = this.selectable.get(i);
            if (row.item != null && row.item.key.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                this.select(i, false);
                return true;
            }
        }
        return false;
    }

    /** Expands the first "Show N more" row of {@code kind}; false when there is none. */
    public boolean expandKind(PaletteItem.Kind kind) {
        for (Row row : this.selectable) {
            if (row.type == RowType.MORE && row.kind == kind) {
                this.expand(row);
                return true;
            }
        }
        return false;
    }
}
