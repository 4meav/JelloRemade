package com.mentalfrostbyte.jello.gui.impl.jello.ingame;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import com.mentalfrostbyte.jello.gui.host.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * The Spotlight, the client's one search (` by default; old "Spotlight" and "Command Palette" binds open it too).
 * <p>
 * It is laid out like the 1.16 Spotlight, rounder and more fluid (macOS-like): a centred frosted bar (radius 22) with
 * the search icon and "Search...", and nothing else until you type. Results then appear in a card of the same style 8
 * units beneath it, grouped by kind (modules, settings, actions, waypoints, commands, friends, profiles), each row with
 * a small kind icon and a right-aligned hint: its key bind, ON / OFF, or its value. Down on the empty bar lists pinned
 * and recent results and the actions. It fades in and scales up from 0.96 when it opens (and back when dismissed); the
 * card's height, the selection and "Show N more" ease instead of jumping.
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
    /** The card sits this far under the bar, so the two read as one piece. */
    private static final float GAP = 8.0F;
    /** The bar's and the card's corners (macOS-like, rounder than 1.16's 10). */
    private static final float RADIUS = SpotlightDialog.RADIUS;
    /** The selection highlight: its corners, and how far it stays from the card's sides (inside the card's corners). */
    private static final float HIGHLIGHT_RADIUS = 12.0F;
    private static final float HIGHLIGHT_INSET = 8.0F;
    private static final float MENU_RADIUS = 12.0F;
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
    /** Open: fade in and scale from 0.96 with an ease-out; closing plays it back. */
    private static final long OPEN_MS = 180L;
    private static final float OPEN_SCALE = 0.96F;
    /** The selection highlight slides between rows; the card's height and a "Show N more" reveal ease as rows change. */
    private static final long SLIDE_MS = 90L;
    private static final long RESIZE_MS = 180L;
    private static String on() {
        return JelloText.t("screens.spotlight.on", "ON");
    }

    private static String off() {
        return JelloText.t("screens.spotlight.off", "OFF");
    }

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
    /** Animation clock times ({@link #now}): when the open started, when a close started (or -1) and how open it was. */
    private final long openAnimAt = now();
    private long closingAt = -1L;
    private float closeFrom = 1.0F;
    /**
     * A "Show N more" reveal: the rows from {@code revealAt} to {@code revealEnd} (content y) are new, the rows after
     * them came down by {@code revealShift}; both ease in from {@code revealStart} over {@link #RESIZE_MS}.
     */
    private float revealAt;
    private float revealEnd;
    private float revealShift;
    private long revealStart;

    private final Tween highlight = new Tween(SLIDE_MS);
    private final Tween cardH = new Tween(RESIZE_MS);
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
        installCrosshairHook();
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
        this.revealShift = 0.0F;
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
            ghost += item.state.getAsBoolean() ? JelloText.t("screens.spotlight.enabled", " - Enabled") : JelloText.t("screens.spotlight.disabled", " - Disabled");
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
        this.highlight.setTarget(row.y, now());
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

    /** Closes the way it opened: fades and scales back over {@link #OPEN_MS}, then {@link #closeQuietly}. */
    public void dismiss() {
        if (this.closed || this.closingAt >= 0L) {
            return;
        }
        long now = now();
        this.closeFrom = this.openAmount(now);
        this.closingAt = now;
        this.mode = Mode.NORMAL;
        this.menuOpen.setTarget(0.0F);
    }

    // ---- the crosshair: hidden while the Spotlight is up (it showed through the frosted card as a faint "+")

    private static boolean crosshairHook;

    /**
     * Wraps the vanilla crosshair HUD element once, through Fabric's HUD registry (no mixin). The wrap skips the
     * whole element, so the Crosshair module's custom crosshair and the attack indicator, which draw inside it, hide
     * too. The HUD only draws in a world, so this only matters there.
     */
    private static void installCrosshairHook() {
        if (!crosshairHook) {
            crosshairHook = true;
            HudCompat.replaceElement(VanillaHudElements.CROSSHAIR, crosshair -> (graphics, deltaTracker) -> {
                if (!hidesCrosshair()) {
                    crosshair.extractRenderState(graphics, deltaTracker);
                }
            });
        }
    }

    /**
     * Whether the Spotlight is on screen. The HUD draws before the screen in a frame, so the crosshair returns on the
     * frame the dismiss fade ends: that frame the Spotlight draws nothing and closes in its input pass.
     */
    public static boolean hidesCrosshair() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null && host.getRoot() instanceof SpotlightScreen spotlight && !spotlight.closed
                && !(spotlight.closingAt >= 0L && now() - spotlight.closingAt >= OPEN_MS);
    }

    /** True from a dismiss on: the screen is on its way out and takes no more input. */
    private boolean leaving() {
        return this.closed || this.closingAt >= 0L;
    }

    /** Closes now (a result that opens another screen, or the end of {@link #dismiss}). */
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
        this.bindPrompt = JelloText.t("screens.spotlight.pressKey", "Press a key for {0}", module.getName());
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
        float moreY = more.y;
        float moreH = more.h;
        this.search.expand(kind);
        float keepScroll = this.scroll.getPosition();
        this.search.search(this.query(), this.all, UxStore::isPinned, UxStore.recents());
        this.layoutRows();
        this.scroll.snapTo(keepScroll);
        // the revealed rows run from the old "more" row to the first row of another group
        float end = this.contentH - PAD;
        List<Row> rows = this.search.rows();
        for (int i = 0, n = rows.size(); i < n; i++) {
            Row row = rows.get(i);
            if (row.y >= moreY && !(row.type == RowType.ITEM && row.kind == kind)) {
                end = row.y;
                break;
            }
        }
        this.revealAt = moreY;
        this.revealEnd = end;
        this.revealShift = Math.max(0.0F, end - moreY - moreH);
        this.revealStart = now();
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
        if (this.leaving()) {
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
            case GLFW.GLFW_KEY_ESCAPE -> this.dismiss();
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
                    this.dismiss();
                    return;
                }
                if (this.query().isEmpty() && this.isOwnKey(key)) {
                    // the Spotlight's key on the empty bar closes it again
                    this.dismiss();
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
            StatusPill.post(UxIcons.KEY, JelloText.t("screens.spotlight.unbound", "Unbound {0}", module.getName()), null);
        } else {
            String name = KeyManager.migrateGlfwKey(key);
            if (name != null) {
                keys.bindModule(name, module);
                StatusPill.post(UxIcons.KEY, JelloText.t("screens.spotlight.bound", "{0} bound", module.getName()), PaletteIndex.keyLabel(name));
            }
        }
        for (Row row : this.search.rows()) {
            row.viewHintAt = 0L;
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.leaving() || this.mode != Mode.NORMAL) {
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
        if (this.closingAt >= 0L && !this.closed && now() - this.closingAt >= OPEN_MS) {
            this.closeQuietly();
            return;
        }
        super.updatePanelDimensions(mouseX, mouseY);
        if (mouseX != this.mouseX || mouseY != this.mouseY) {
            this.mouseMoved = this.mouseX >= 0;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        if (this.leaving()) {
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
            this.highlight.setTarget(row.y, now());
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
        this.dismiss();
        return true;
    }

    @Override
    public void voidEvent3(float amount) {
        if (!this.leaving()) {
            this.scroll.fling(-amount * 60.0F);
        }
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
        float h = this.cardH.get(now());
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
    // Motion
    // =====================================================================================================

    /**
     * Harness only (TODO(release-remove)): runs the Spotlight's animations this many times slower, so a screenshot can
     * catch a frame mid-way. The animation clock ({@link #now}) is continuous, so it can change at any time.
     */
    public static float devTimeScale = 1.0F;
    private static long clockReal = System.nanoTime();
    private static double clockMs = System.currentTimeMillis();

    /** The animation clock in ms: the wall clock, slowed by {@link #devTimeScale}. Render thread. */
    private static long now() {
        long real = System.nanoTime();
        clockMs += (real - clockReal) / 1.0E6 / Math.max(0.01F, devTimeScale);
        clockReal = real;
        return (long) clockMs;
    }

    /** Cubic ease-out: fast start, soft landing. */
    private static float easeOut(float p) {
        float q = 1.0F - Math.max(0.0F, Math.min(1.0F, p));
        return 1.0F - q * q * q;
    }

    /** How open the Spotlight is (0..1): eases in from the open, and back to 0 from a {@link #dismiss}. */
    private float openAmount(long now) {
        float v = easeOut((now - this.openAnimAt) / (float) OPEN_MS);
        if (this.closingAt >= 0L) {
            // the open played backwards from where it was: slow first, then quickly gone
            v = Math.min(v, this.closeFrom * easeOut(1.0F - (now - this.closingAt) / (float) OPEN_MS));
        }
        return v;
    }

    /** How far a "Show N more" reveal has come (eased); 1 when none is running. */
    private float revealProgress(long now) {
        return this.revealShift <= 0.0F ? 1.0F : easeOut((now - this.revealStart) / (float) RESIZE_MS);
    }

    /** A value that eases (cubic ease-out) to its target over a fixed time; a new target starts from where it is. */
    private static final class Tween {
        private final long duration;
        private float from;
        private float to;
        private long start;

        Tween(long duration) {
            this.duration = duration;
        }

        float get(long now) {
            long t = now - this.start;
            return t >= this.duration ? this.to : this.from + (this.to - this.from) * easeOut(t / (float) this.duration);
        }

        float target() {
            return this.to;
        }

        void setTarget(float target, long now) {
            if (target != this.to) {
                this.from = this.get(now);
                this.to = target;
                this.start = now;
            }
        }

        void snapTo(float value) {
            this.from = value;
            this.to = value;
            this.start = Long.MIN_VALUE / 2;
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        if (this.closed) {
            return;
        }
        long now = now();
        if (this.closingAt >= 0L && now - this.closingAt >= OPEN_MS) {
            // fully faded; updatePanelDimensions closes it with the input, as a click outside would
            return;
        }
        if (this.onW < 0) {
            this.onW = UxRender.width(UxRender.LIGHT14, on());
            this.offW = UxRender.width(UxRender.LIGHT14, off());
        }
        // hover moves the selection only when the mouse really moved, so the keyboard keeps control otherwise
        if (this.mouseMoved && this.mode == Mode.NORMAL && !this.leaving()) {
            Row hover = this.rowAt(this.mouseX, this.mouseY);
            if (hover != null && this.selectable.indexOf(hover) != this.selected) {
                this.selected = this.selectable.indexOf(hover);
                this.highlight.setTarget(hover.y, now);
                this.updateGhost();
            }
            this.mouseMoved = false;
        }

        float target = this.targetCardH();
        if (this.cardH.target() != target) {
            this.cardH.setTarget(target, now);
        }
        float ch = this.cardH.get(now);

        // open and close: fade, and scale about the bar's centre (shapes, text and clips all follow the matrix)
        float open = this.openAmount(now);
        float a = partialTicks * open;
        float scale = OPEN_SCALE + (1.0F - OPEN_SCALE) * open;
        boolean scaled = scale < 0.9999F;
        if (scaled) {
            float cx = this.bar.getXA() + this.bar.getWidthA() / 2.0F, cy = this.bar.getYA() + BAR_H / 2.0F;
            GL11.glPushMatrix();
            GL11.glTranslatef(cx, cy, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
            GL11.glTranslatef(-cx, -cy, 0.0F);
        }

        // both shadows first, so neither darkens the other piece
        float cardA = ch > 1.0F ? a * Math.min(1.0F, ch / Math.max(1.0F, Math.min(target, 80.0F))) : 0.0F;
        shadow(this.bar.getXA(), this.bar.getYA(), this.bar.getWidthA(), BAR_H, a);
        if (cardA > 0.0F) {
            shadow(this.cardX(), this.cardY(), this.cardW(), ch, cardA);
            this.drawCard(ch, cardA, now);
        }
        super.draw(a);
        float m = Math.max(0.0F, Math.min(1.0F, this.menuOpen.get()));
        if (m > 0.01F) {
            this.drawMenu(m * open);
        }
        if (scaled) {
            GL11.glPopMatrix();
        }
    }

    /** The soft, wide shadow under the bar and under the card: a tight pass and a wide one, following the corners. */
    private static void shadow(float x, float y, float w, float h, float a) {
        // the spreads shrink with a short card (a shadow is inset by a third of its spread)
        UxRender.shadow(x, y, w, h, RADIUS, Math.min(12.0F, h * 0.9F), 2.0F, 0.06F * a);
        UxRender.shadow(x, y, w, h, RADIUS, Math.min(44.0F, h * 0.9F), 12.0F, 0.11F * a);
    }

    /** The results card: frosted body, then the rows clipped to its animated height (inside its rounded corners). */
    private void drawCard(float ch, float a, long now) {
        float x = this.cardX(), y = this.cardY(), w = this.cardW();
        UxRender.round(x, y, w, ch, RADIUS, UxRender.alpha(SpotlightDialog.SURFACE, SpotlightDialog.SURFACE_ALPHA * a));
        UxRender.clip(x, y + PAD, w, Math.max(0.0F, ch - 2 * PAD));
        if (this.showsMessage()) {
            this.drawMessage(x, y, w, a);
        } else {
            this.drawRows(x, y, w, ch, a, now);
        }
        UxRender.unclip();
    }

    private void drawMessage(float x, float y, float w, float a) {
        float ty = y + (MESSAGE_H - UxRender.height(UxRender.LIGHT20)) / 2.0F;
        if (this.mode == Mode.BIND && this.bindTarget != null) {
            UxIcons.KEY.draw(x + ICON_X, y + MESSAGE_H / 2.0F, 16, UxRender.alpha(UxRender.ACCENT, a));
            UxRender.text(UxRender.LIGHT20, x + TEXT_X, ty, this.bindPrompt, UxRender.alpha(UxRender.TEXT, 0.8F * a));
            String hint = JelloText.t("screens.spotlight.bindHint", "Esc cancels, Backspace unbinds");
            UxRender.text(UxRender.LIGHT14, x + w - RIGHT_PAD - UxRender.width(UxRender.LIGHT14, hint), y + (MESSAGE_H - UxRender.height(UxRender.LIGHT14)) / 2.0F,
                    hint, UxRender.alpha(UxRender.TEXT, 0.45F * a));
            return;
        }
        UxIcons.SEARCH.draw(x + ICON_X, y + MESSAGE_H / 2.0F, 16, UxRender.alpha(UxRender.TEXT, 0.3F * a));
        UxRender.text(UxRender.LIGHT20, x + TEXT_X, ty, JelloText.t("screens.spotlight.noResults", "No results"), UxRender.alpha(UxRender.TEXT, 0.45F * a));
    }

    /**
     * The rows and the selection highlight. During a "Show N more" reveal the rows after the group slide down into
     * place and the new rows fade in, clipped to the gap the sliding rows leave.
     */
    private void drawRows(float x, float top, float w, float ch, float a, long now) {
        float s = this.scroll.update(0.0F, Math.max(0.0F, this.contentH - this.listH()));
        float t = this.revealProgress(now);
        if (t >= 1.0F) {
            this.drawRowRange(x, top - s, w, top, ch, a, now, Float.MAX_VALUE, Float.MAX_VALUE, 0.0F);
            return;
        }
        float shift = (1.0F - t) * this.revealShift;
        // the rows outside the reveal (those after it shifted up by what is still to come), then the reveal itself
        this.drawRowRange(x, top - s, w, top, ch, a, now, this.revealAt, this.revealEnd, shift);
        float gapTop = top - s + this.revealAt, gapBottom = top - s + this.revealEnd - shift;
        if (gapBottom > gapTop) {
            UxRender.clip(x, gapTop, w, gapBottom - gapTop);
            this.drawRowRange(x, top - s, w, top, ch, a * t, now, this.revealAt, this.revealEnd, Float.NaN);
            UxRender.unclip();
        }
    }

    /**
     * Draws the rows at content offset {@code origin}. With {@code shift} NaN, only the rows in [{@code from},
     * {@code to}); otherwise all the others, those at or after {@code to} moved up by {@code shift}.
     */
    private void drawRowRange(float x, float origin, float w, float top, float ch, float a, long now, float from, float to, float shift) {
        boolean inside = Float.isNaN(shift);
        Row sel = this.mode == Mode.BIND ? null : this.selectedRow();
        if (sel != null && (sel.y >= from && sel.y < to) == inside) {
            float hy = origin + this.highlight.get(now) - (!inside && sel.y >= to ? shift : 0.0F);
            UxRender.round(x + HIGHLIGHT_INSET, hy, w - 2 * HIGHLIGHT_INSET, sel.h, HIGHLIGHT_RADIUS, UxRender.alpha(UxRender.TEXT, 0.06F * a));
        }
        List<Row> rows = this.search.rows();
        for (int r = 0, n = rows.size(); r < n; r++) {
            Row row = rows.get(r);
            if ((row.y >= from && row.y < to) != inside) {
                continue;
            }
            float y = origin + row.y - (!inside && row.y >= to ? shift : 0.0F);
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
            UxRender.text(UxRender.LIGHT14, right - tw, hy, on ? on() : off(), on ? UxRender.alpha(UxRender.ACCENT, a) : UxRender.alpha(UxRender.TEXT, 0.35F * a));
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
        UxRender.shadow(x, y, MENU_W, h, MENU_RADIUS, 18, 5, 0.16F * a);
        UxRender.round(x, y, MENU_W, h, MENU_RADIUS, UxRender.alpha(UxRender.WHITE, a));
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
