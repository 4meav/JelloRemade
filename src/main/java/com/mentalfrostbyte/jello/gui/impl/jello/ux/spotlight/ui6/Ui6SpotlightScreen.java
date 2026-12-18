package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.ScrollMomentum;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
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
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.StudioItems;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import com.mentalfrostbyte.compat.HudCompat;

/**
 * The Spotlight, the client's one search (a tap of Left Alt by default; old "Spotlight" and "Command Palette" binds open
 * it too), drawn with UI 6. It replaces {@code ingame.SpotlightScreen}, and looks as that did.
 * <p>
 * It is laid out like the 1.16 Spotlight, rounder and more fluid (macOS-like): a centred bar (radius 22) with the search
 * icon and "Search...", and nothing else until you type. Results then appear in a card of the same style 8 units beneath
 * it, grouped by kind (quick answers, places, people, party, Studio, servers, screens, actions, modules, settings,
 * commands, friends), each row with a small icon or picture and a right-aligned hint. Down on the empty bar lists pinned,
 * recent and suggested results. It fades in and scales up from 0.96 when it opens (and back when dismissed); the card's
 * height, the selection and "Show N more" ease instead of jumping.
 * <ul>
 *   <li>Return runs the selected result, Shift+Return its second action (Message, Go there).</li>
 *   <li>Tab toggles a module, a boolean setting or a switch in place; Alt+Return (or a right click) opens more
 *   actions.</li>
 *   <li>Right and Left, with the caret at the end of the text, move into and out of a row's buttons.</li>
 *   <li>Up/Down, Page Up/Down and the mouse move the selection; the wheel scrolls with momentum.</li>
 * </ul>
 * The search is {@link SpotlightSearch} over {@link PaletteIndex}; it runs when the text changes, never per frame, and
 * the rows cache their layout, so a list of a hundred results or more draws without allocating.
 */
public class Ui6SpotlightScreen extends Ui6Screen implements SpotlightHost {
    /** The 1.16 bar: 675 x 60 at a quarter of the height. */
    static final int BAR_W = 675;
    static final int BAR_H = 60;
    /** The card sits this far under the bar, so the two read as one piece. */
    static final float GAP = 8.0F;
    static final float RADIUS = 22.0F;
    static final float PAD = 6.0F;
    static final float ROW_H = 40.0F;
    static final float QUICK_H = 56.0F;
    static final float HEADER_H = 26.0F;
    static final float MORE_ROW_H = 32.0F;
    static final float MESSAGE_H = 56.0F;
    static final float CHIP_H = 24.0F;
    static final float CHIP_STEP = 30.0F;
    static final float ICON_X = 30.0F;
    static final float TEXT_X = 54.0F;
    static final float RIGHT_PAD = 20.0F;
    static final float MENU_MIN_W = 210.0F;
    static final float MENU_ROW = 34.0F;
    /** How often a visible row re-reads its hint (value, distance, key). */
    static final long HINT_MS = 400L;
    /** Open: fade in and scale from 0.96 with an ease-out; closing plays it back. */
    static final long OPEN_MS = 180L;
    static final float OPEN_SCALE = 0.96F;
    private static final long SLIDE_MS = 90L;
    static final long RESIZE_MS = 180L;
    static final String FIELD = "spotlight-query";
    /** A bare Alt released within this long of its press is a tap. */
    private static final long TAP_MS = 300L;
    /** Keys that arrive this soon after opening belong to the key that opened it. */
    private static final long SETTLE_MS = 150L;

    enum Mode {NORMAL, MORE, BIND}

    final SpotlightSearch search = new SpotlightSearch();
    final Ui6TextModel query = new Ui6TextModel();
    private final SpotlightPainter painter = new SpotlightPainter(this);
    private List<PaletteItem> all;
    private String searched = "";
    final List<Row> selectable = new ArrayList<>();
    private int selected;
    float contentH;
    Mode mode = Mode.NORMAL;
    int menuSelected;
    float menuW = MENU_MIN_W;
    /** The menu entry that asked for a second press, or -1. */
    int dangerArmed = -1;
    Module bindTarget;
    /** The completion drawn under the typed text ("KillAura - Enabled"), or null. */
    String ghost;
    /** The inline button of the selected row that has the keyboard, or -1. */
    int buttonFocus = -1;
    /** The chip of a selected chips row. */
    int chip;
    /** The key of the result waiting for a second Return, and what it says meanwhile. */
    @Nullable String confirmKey;
    String confirmText = "";
    boolean closed;
    private final long openedAt = System.currentTimeMillis();
    private final long openAnimAt = now();
    long closingAt = -1L;
    private float closeFrom = 1.0F;
    /**
     * A "Show N more" reveal: the rows from {@code revealAt} to {@code revealEnd} (content y) are new, the rows after
     * them came down by {@code revealShift}; both ease in from {@code revealStart} over {@link #RESIZE_MS}.
     */
    float revealAt;
    float revealEnd;
    float revealShift;
    private long revealStart;

    final Tween highlight = new Tween(SLIDE_MS);
    final Tween cardH = new Tween(RESIZE_MS);
    final Spring menuOpen = new Spring(Spring.SNAPPY);
    final Spring menuHighlight = new Spring(Spring.QUICK).precision(0.25F);
    final ScrollMomentum scroll = new ScrollMomentum();

    /** The window in logical units, as of the last frame. */
    float viewW;
    float viewH;
    private float lastMouseX = -1.0F;
    private float lastMouseY = -1.0F;
    /** Typing not yet applied to the field: keys that act on the results wait for it. */
    private boolean textPending;
    private final List<KeyEvent> waiting = new ArrayList<>();
    private boolean altArmed;
    private long altDownAt;

    public Ui6SpotlightScreen() {
        super(Component.literal(KeyManager.SPOTLIGHT_SCREEN));
        installCrosshairHook();
        Window window = Minecraft.getInstance().getWindow();
        this.viewW = window.getWidth() / Ui6Scale.pixelRatio();
        this.viewH = window.getHeight() / Ui6Scale.pixelRatio();
        this.all = PaletteIndex.build();
        this.ui.input.focus(FIELD);
        StudioItems.refresh(() -> {
            if (Minecraft.getInstance().gui.screen() == this && !this.leaving()) {
                this.rebuild();
            }
        });
    }

    /**
     * One unit is one window pixel at any resolution and GUI scale, as in the screen this replaced: the Spotlight keeps
     * today's size and does not follow the UI scale the other ported screens use.
     */
    @Override
    protected float density() {
        return Ui6Hud.density();
    }

    /** Opens the Spotlight (the "Spotlight" screen, so GuiManager hosts it as for a key bind). */
    public static void open() {
        if (!UxScreens.openByName(KeyManager.SPOTLIGHT_SCREEN) && UxRender.jello()) {
            Minecraft.getInstance().gui.setScreen(new Ui6SpotlightScreen());
        }
    }

    /** The Spotlight on screen, or null. */
    public static @Nullable Ui6SpotlightScreen current() {
        return Minecraft.getInstance().gui.screen() instanceof Ui6SpotlightScreen spotlight ? spotlight : null;
    }

    // =====================================================================================================
    // Search
    // =====================================================================================================

    public String query() {
        return this.query.text();
    }

    @Override
    public void setQuery(String text) {
        this.query.setText(text);
        this.ui.input.focus(FIELD);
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
        this.searched = this.query.text();
        this.search.search(this.searched, this.all, UxStore::isPinned, UxStore.recents());
        this.layoutRows();
        this.scroll.snapTo(0.0F);
        this.selected = 0;
        this.revealShift = 0.0F;
        this.resetRowState();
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
            row.h = switch (row.type) {
                case HEADER -> HEADER_H;
                case MORE -> MORE_ROW_H;
                case MESSAGE -> MESSAGE_H;
                case CHIPS -> this.painter.chipLines(row.chips, this.barW()) * CHIP_STEP + 4.0F;
                case ITEM -> row.item.working == null ? ROW_H : QUICK_H;
            };
            y += row.h;
            if (row.selectable()) {
                this.selectable.add(row);
            }
        }

        this.contentH = this.search.rows().isEmpty() ? 0.0F : y + PAD;
    }

    /** The 1.16 completion: the selected result's title when it starts with the text, with " - Enabled" for modules. */
    private void updateGhost() {
        String q = this.query.text();
        PaletteItem item = this.selectedItem();
        if (item == null || q.isEmpty() || this.mode == Mode.BIND || !item.title.regionMatches(true, 0, q, 0, q.length())) {
            this.ghost = null;
            return;
        }

        String full = q + item.title.substring(q.length());
        if (item.kind == PaletteItem.Kind.MODULE && item.state != null) {
            full += item.state.getAsBoolean() ? " - Enabled" : " - Disabled";
        }

        this.ghost = full;
    }

    @Nullable Row selectedRow() {
        return this.selectable.isEmpty() ? null : this.selectable.get(Math.max(0, Math.min(this.selected, this.selectable.size() - 1)));
    }

    public @Nullable PaletteItem selectedItem() {
        Row row = this.selectedRow();
        return row == null ? null : row.item;
    }

    private void resetRowState() {
        this.buttonFocus = -1;
        this.chip = 0;
        this.confirmKey = null;
    }

    /** Puts the selection on a row (mouse or keyboard), without scrolling. */
    private void choose(int index) {
        if (index != this.selected) {
            this.selected = index;
            this.resetRowState();
        }

        Row row = this.selectedRow();
        if (row != null) {
            this.highlight.setTarget(row.y, now());
        }

        this.updateGhost();
    }

    private void select(int index, boolean wrap) {
        if (this.selectable.isEmpty()) {
            return;
        }

        int n = this.selectable.size();
        this.choose(wrap ? Math.floorMod(index, n) : Math.max(0, Math.min(n - 1, index)));
        this.ensureVisible(this.selectedRow());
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
        if (this.leaving()) {
            return;
        }

        long now = now();
        this.closeFrom = this.openAmount(now);
        this.closingAt = now;
        this.mode = Mode.NORMAL;
        this.menuOpen.setTarget(0.0F);
    }

    /** True from a dismiss on: the screen is on its way out and takes no more input. */
    boolean leaving() {
        return this.closed || this.closingAt >= 0L;
    }

    /** Closes now (a result that opens another screen, or the end of {@link #dismiss}). */
    @Override
    public void closeQuietly() {
        if (!this.closed) {
            this.closed = true;
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.screen() == this) {
                mc.gui.setScreen(null);
            }
        }
    }

    @Override
    public void removed() {
        this.closed = true;
        super.removed();
    }

    @Override
    public void startBind(Module module) {
        this.bindTarget = module;
        this.mode = Mode.BIND;
        this.menuOpen.setTarget(0.0F);
        this.updateGhost();
    }

    /** Return on the selected row: runs the result, expands a "Show N more" row or takes a chip. */
    public void runSelected() {
        Row row = this.selectedRow();
        if (row == null) {
            return;
        }

        if (row.type == RowType.MORE) {
            this.expand(row);
            return;
        }

        if (row.type == RowType.CHIPS) {
            UxRender.sound("click");
            this.setQuery(row.chips.get(Math.max(0, Math.min(this.chip, row.chips.size() - 1))));
            return;
        }

        PaletteItem item = row.item;
        if (this.buttonFocus >= 0 && this.buttonFocus < item.buttons.size()) {
            this.press(item, item.buttons.get(this.buttonFocus));
        } else {
            this.run(item, item.run);
        }
    }

    private void press(PaletteItem item, PaletteItem.Button button) {
        if (button.enabled()) {
            this.run(item, button.run());
        }
    }

    /** Runs one of a result's actions; the main one of a result with {@code confirm} only on its second press. */
    private void run(PaletteItem item, @Nullable Consumer<SpotlightHost> action) {
        if (action == null) {
            return;
        }

        if (action == item.run && item.confirm != null && !item.key.equals(this.confirmKey)) {
            String message = item.confirm.get();
            if (message != null) {
                this.confirmKey = item.key;
                this.confirmText = message;
                UxRender.sound("click");
                Row row = this.selectedRow();
                if (row != null) {
                    row.viewHintAt = 0L;
                    row.viewLaidOutFor = -1.0F;
                }

                return;
            }
        }

        this.confirmKey = null;
        UxRender.sound("click");
        remember(item);
        action.accept(this);
    }

    /** Shows the rest of a group, keeping the selection on the first row it reveals. */
    private void expand(Row more) {
        PaletteItem.Kind kind = more.kind;
        int index = this.selectable.indexOf(more);
        float moreY = more.y;
        float moreH = more.h;
        this.search.expand(kind);
        float keepScroll = this.scroll.getPosition();
        this.search.search(this.query.text(), this.all, UxStore::isPinned, UxStore.recents());
        this.layoutRows();
        this.scroll.snapTo(keepScroll);
        // the revealed rows run from the old "more" row to the first row of another group
        float end = this.contentH - PAD;
        for (Row row : this.search.rows()) {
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
        this.resetRowState();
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
                row.viewLaidOutFor = -1.0F;
            }

            this.updateGhost();
        }
    }

    public void openMore() {
        PaletteItem item = this.selectedItem();
        if (item != null && !item.more.isEmpty()) {
            this.mode = Mode.MORE;
            this.menuSelected = 0;
            this.dangerArmed = -1;
            this.menuW = this.painter.menuWidth(item);
            this.menuHighlight.snapTo(0.0F);
            this.menuOpen.setTarget(1.0F);
        }
    }

    /** Runs entry {@code index} of the Alt+Return menu; a dangerous one asks for a second press first. */
    public void runMore(int index) {
        PaletteItem item = this.selectedItem();
        if (item == null || index < 0 || index >= item.more.size()) {
            return;
        }

        PaletteItem.Action action = item.more.get(index);
        if (action.danger() && this.dangerArmed != index) {
            this.dangerArmed = index;
            this.menuSelected = index;
            this.menuHighlight.setTarget(index * MENU_ROW);
            UxRender.sound("click");
            return;
        }

        this.mode = Mode.NORMAL;
        this.menuOpen.setTarget(0.0F);
        if (action.run() == item.run) {
            this.run(item, item.run);
            return;
        }

        UxRender.sound("click");
        action.run().accept(this);
    }

    private static void remember(PaletteItem item) {
        if (!"command-line".equals(item.key) && !item.key.startsWith("quick")) {
            UxStore.addRecent(item.key);
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    /** True for the key bound to the Spotlight (or to its old "Command Palette" name). */
    private static boolean isOwnKey(String name) {
        Client client = Client.getInstance();
        if (client.moduleManager == null) {
            return false;
        }

        KeyManager keys = client.moduleManager.getKeyManager();
        return name.equals(keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN))
                || name.equals(keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN));
    }

    private static boolean isOwnAlt(KeyEvent event) {
        String name = InputConstants.getKey(event).getName();
        return KeyManager.isBareAlt(name) && isOwnKey(name);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.leaving()) {
            return true;
        }

        if (this.mode != Mode.BIND && isOwnAlt(event)) {
            this.altArmed = true;
            this.altDownAt = System.currentTimeMillis();
            return true;
        }

        this.altArmed = false;
        switch (this.mode) {
            case BIND -> this.bindKey(event);
            case MORE -> this.menuKey(event);
            case NORMAL -> {
                if (this.editsText(event)) {
                    this.ui.input.keyPressed(event);
                    this.textPending = true;
                } else if (this.textPending) {
                    this.waiting.add(event);
                } else {
                    this.act(event);
                }
            }
        }

        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (this.altArmed && isOwnAlt(event)) {
            this.altArmed = false;
            if (System.currentTimeMillis() - this.altDownAt <= TAP_MS && this.query.text().isEmpty() && this.mode == Mode.NORMAL
                    && Minecraft.getInstance().isWindowActive()) {
                this.dismiss();
            }

            return true;
        }

        return super.keyReleased(event);
    }

    /** Keys the text field takes: erasing, moving the caret (but not into a row's buttons) and the clipboard. */
    private boolean editsText(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE || key == InputConstants.KEY_HOME
                || key == InputConstants.KEY_END) {
            return true;
        }

        if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) {
            return !this.movesInRow(key == InputConstants.KEY_RIGHT);
        }

        return event.hasControlDown() && (event.isSelectAll() || event.isCopy() || event.isPaste() || event.isCut());
    }

    /** Whether Left or Right goes into (or out of) the selected row's buttons or chips instead of the text. */
    private boolean movesInRow(boolean right) {
        Row row = this.selectedRow();
        if (row == null || !this.query.caretAtEnd()) {
            return false;
        }

        if (row.type == RowType.CHIPS) {
            return right ? this.chip < row.chips.size() - 1 : this.chip > 0;
        }

        if (row.item == null) {
            return false;
        }

        return right ? this.buttonFocus < row.item.buttons.size() - 1 : this.buttonFocus >= 0;
    }

    private void act(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> this.dismiss();
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                PaletteItem item = this.selectedItem();
                if (event.hasAltDown()) {
                    this.openMore();
                } else if (event.hasShiftDown() && item != null && item.second != null) {
                    this.run(item, item.second);
                } else {
                    this.runSelected();
                }
            }
            case InputConstants.KEY_TAB -> this.tabSelected();
            case InputConstants.KEY_DOWN -> {
                if (this.selectable.isEmpty() && this.query.text().isBlank() && !this.search.browsing()) {
                    // Down on the empty bar: pinned, recent, suggested, actions
                    this.search.setBrowse(true);
                    this.research();
                } else {
                    this.select(this.selected + 1, true);
                }
            }
            case InputConstants.KEY_UP -> this.select(this.selected - 1, true);
            case InputConstants.KEY_PAGEDOWN -> this.select(this.selected + 5, false);
            case InputConstants.KEY_PAGEUP -> this.select(this.selected - 5, false);
            case InputConstants.KEY_RIGHT, InputConstants.KEY_LEFT -> {
                int step = event.key() == InputConstants.KEY_RIGHT ? 1 : -1;
                Row row = this.selectedRow();
                if (row != null && row.type == RowType.CHIPS) {
                    this.chip += step;
                } else {
                    this.buttonFocus += step;
                }
            }
            default -> {
                if (event.key() == InputConstants.KEY_SPACE && event.hasControlDown()) {
                    // the first default key, still a way to close
                    this.dismiss();
                } else if (this.query.text().isEmpty() && System.currentTimeMillis() - this.openedAt >= SETTLE_MS
                        && isOwnKey(InputConstants.getKey(event).getName())) {
                    // the Spotlight's key on the empty bar closes it again
                    this.dismiss();
                }
            }
        }
    }

    private void menuKey(KeyEvent event) {
        PaletteItem item = this.selectedItem();
        int n = item == null ? 0 : item.more.size();
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE, InputConstants.KEY_LEFT -> {
                this.mode = Mode.NORMAL;
                this.menuOpen.setTarget(0.0F);
            }
            case InputConstants.KEY_DOWN -> this.menuSelect(this.menuSelected + 1, n);
            case InputConstants.KEY_UP -> this.menuSelect(this.menuSelected - 1, n);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> this.runMore(this.menuSelected);
            default -> {
            }
        }
    }

    private void menuSelect(int index, int n) {
        if (n > 0) {
            this.menuSelected = Math.floorMod(index, n);
            this.dangerArmed = -1;
            this.menuHighlight.setTarget(this.menuSelected * MENU_ROW);
        }
    }

    private void bindKey(KeyEvent event) {
        Module module = this.bindTarget;
        this.mode = Mode.NORMAL;
        this.bindTarget = null;
        this.updateGhost();
        if (module == null || event.key() == InputConstants.KEY_ESCAPE) {
            return;
        }

        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        if (event.key() == InputConstants.KEY_BACKSPACE || event.key() == InputConstants.KEY_DELETE) {
            keys.unbind(module);
            StatusPill.post(UxIcons.KEY, JelloText.t("spotlight.unbound", "Unbound {0}", module.getName()), null);
        } else {
            String name = InputConstants.getKey(event).getName();
            keys.bindModule(name, module);
            StatusPill.post(UxIcons.KEY, module.getName() + " bound", PaletteIndex.keyLabel(name));
        }

        for (Row row : this.search.rows()) {
            row.viewHintAt = 0L;
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.leaving() || this.mode != Mode.NORMAL) {
            return true;
        }

        if (this.query.text().isEmpty() && System.currentTimeMillis() - this.openedAt < SETTLE_MS) {
            // the character of the key that opened us
            return true;
        }

        this.altArmed = false;
        if (this.ui.input.charTyped(event)) {
            this.textPending = true;
        }

        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        this.altArmed = false;
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (this.leaving() || !left && !right) {
            return true;
        }

        float mx = Ui6Scale.mouseX() / this.density(), my = Ui6Scale.mouseY() / this.density();
        if (this.mode == Mode.MORE) {
            int index = this.menuIndexAt(mx, my);
            if (index >= 0) {
                this.runMore(index);
            } else {
                this.mode = Mode.NORMAL;
                this.menuOpen.setTarget(0.0F);
            }

            return true;
        }

        Row row = this.rowAt(mx, my);
        if (row != null) {
            this.choose(this.selectable.indexOf(row));
            if (row.type == RowType.CHIPS) {
                int at = this.painter.chipAt(row, this.barW(), mx - this.barX(), my - this.rowTop(row));
                if (at >= 0) {
                    this.chip = at;
                    this.runSelected();
                }

                return true;
            }

            int button = this.painter.buttonAt(row, mx - this.barX(), my - this.rowTop(row));
            if (button >= 0) {
                this.press(row.item, row.item.buttons.get(button));
            } else if (right) {
                this.openMore();
            } else {
                this.buttonFocus = -1;
                this.runSelected();
            }

            return true;
        }

        boolean onBar = mx >= this.barX() && mx <= this.barX() + this.barW() && my >= this.barY() && my <= this.barY() + BAR_H;
        if (onBar) {
            if (left) {
                this.ui.input.mouseDown(doubleClick);
            }
        } else if (!this.insideCard(mx, my)) {
            this.dismiss();
        }

        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.leaving()) {
            this.scroll.fling((float) -scrollY * 60.0F);
        }

        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.closingAt >= 0L && !this.closed && now() - this.closingAt >= OPEN_MS) {
            this.closeQuietly();
        }

        if (!Minecraft.getInstance().isWindowActive()) {
            this.altArmed = false;
        }
    }

    /** Hover moves the selection only when the mouse really moved, so the keyboard keeps control otherwise. */
    private void hover() {
        float mx = Ui6Scale.mouseX() / this.density(), my = Ui6Scale.mouseY() / this.density();
        boolean moved = this.lastMouseX >= 0.0F && (mx != this.lastMouseX || my != this.lastMouseY);
        this.lastMouseX = mx;
        this.lastMouseY = my;
        if (!moved || this.mode != Mode.NORMAL || this.leaving()) {
            return;
        }

        Row row = this.rowAt(mx, my);
        if (row == null) {
            return;
        }

        int index = this.selectable.indexOf(row);
        if (index != this.selected) {
            this.choose(index);
        }

        if (row.type == RowType.CHIPS) {
            int at = this.painter.chipAt(row, this.barW(), mx - this.barX(), my - this.rowTop(row));
            if (at >= 0) {
                this.chip = at;
            }
        } else {
            this.buttonFocus = this.painter.buttonAt(row, mx - this.barX(), my - this.rowTop(row));
        }
    }

    // =====================================================================================================
    // Layout (logical units)
    // =====================================================================================================

    float barW() {
        return (float) Math.floor(Math.min(BAR_W, this.viewW - 40.0F));
    }

    float barX() {
        return (float) Math.floor((this.viewW - this.barW()) / 2.0F);
    }

    float barY() {
        return (float) Math.floor(this.viewH * 0.25F);
    }

    float cardY() {
        return this.barY() + BAR_H + GAP;
    }

    private float listMax() {
        return Math.max(ROW_H * 3, Math.min(this.viewH - this.cardY() - 40.0F, 9 * ROW_H + 2 * HEADER_H + 2 * PAD));
    }

    float listH() {
        return Math.min(this.contentH, this.listMax());
    }

    boolean showsMessage() {
        return this.mode == Mode.BIND || this.search.rows().isEmpty() && !this.query.text().isBlank();
    }

    float targetCardH() {
        if (this.showsMessage()) {
            return MESSAGE_H;
        }

        return this.search.rows().isEmpty() ? 0.0F : this.listH();
    }

    /** A row's top on screen. */
    float rowTop(Row row) {
        return this.cardY() + row.y - this.scroll.getPosition();
    }

    private boolean insideCard(float mx, float my) {
        float h = this.cardH.get(now());
        return h > 1.0F && mx >= this.barX() && mx <= this.barX() + this.barW() && my >= this.cardY() && my <= this.cardY() + h;
    }

    private @Nullable Row rowAt(float mx, float my) {
        if (this.showsMessage() || !this.insideCard(mx, my)) {
            return null;
        }

        float y = my - this.cardY() + this.scroll.getPosition();
        for (Row row : this.selectable) {
            if (y >= row.y && y < row.y + row.h) {
                return row;
            }
        }

        return null;
    }

    private int menuIndexAt(float mx, float my) {
        float[] box = this.menuBox();
        if (box == null || mx < box[0] || mx > box[0] + this.menuW || my < box[1] + 6 || my > box[1] + box[2] - 6) {
            return -1;
        }

        return (int) ((my - box[1] - 6) / MENU_ROW);
    }

    /** x, y, height of the Alt+Return menu, or null. */
    float @Nullable [] menuBox() {
        Row row = this.selectedRow();
        if (row == null || row.item == null) {
            return null;
        }

        float h = row.item.more.size() * MENU_ROW + 12;
        float x = this.barX() + this.barW() - this.menuW - 14;
        float top = this.rowTop(row);
        float y = top + row.h - 2;
        if (y + h > this.viewH - 10) {
            y = Math.max(10.0F, top - h + 2);
        }

        return new float[]{x, y, h};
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
    static long now() {
        long real = System.nanoTime();
        clockMs += (real - clockReal) / 1.0E6 / Math.max(0.01F, devTimeScale);
        clockReal = real;
        return (long) clockMs;
    }

    /** Cubic ease-out: fast start, soft landing. */
    static float easeOut(float p) {
        float q = 1.0F - Math.max(0.0F, Math.min(1.0F, p));
        return 1.0F - q * q * q;
    }

    /** How open the Spotlight is (0..1): eases in from the open, and back to 0 from a {@link #dismiss}. */
    float openAmount(long now) {
        float v = easeOut((now - this.openAnimAt) / (float) OPEN_MS);
        if (this.closingAt >= 0L) {
            // the open played backwards from where it was: slow first, then quickly gone
            v = Math.min(v, this.closeFrom * easeOut(1.0F - (now - this.closingAt) / (float) OPEN_MS));
        }

        return v;
    }

    /** How far a "Show N more" reveal has come (eased); 1 when none is running. */
    float revealProgress(long now) {
        return this.revealShift <= 0.0F ? 1.0F : easeOut((now - this.revealStart) / (float) RESIZE_MS);
    }

    /** A value that eases (cubic ease-out) to its target over a fixed time; a new target starts from where it is. */
    static final class Tween {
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
    // Frame
    // =====================================================================================================

    @Override
    protected void draw(Ui6Context ui) {
        this.viewW = ui.width();
        this.viewH = ui.height();
        long now = now();
        if (this.closed || this.closingAt >= 0L && now - this.closingAt >= OPEN_MS) {
            // fully faded; tick() closes it
            return;
        }

        ui.input.focus(FIELD);
        float[] field = this.painter.fieldBox();
        boolean changed = Ui6TextField.bareInput(ui, FIELD, this.query, field[0], field[1], field[2], field[3],
                this.painter.fieldLook(1.0F));
        this.textPending = false;
        if (changed || !this.query.text().equals(this.searched)) {
            this.research();
        }

        if (changed) { // B5-AI: "go to " opens Spotlight Go to (pathdesign r2-g7)
            com.mentalfrostbyte.jello.gui.impl.jello.ai.AiSpotlight.goToScope(this.query.text());
        }

        if (!this.waiting.isEmpty()) {
            List<KeyEvent> keys = List.copyOf(this.waiting);
            this.waiting.clear();
            // after this frame: a key may open another screen
            Minecraft.getInstance().schedule(() -> {
                for (KeyEvent key : keys) {
                    if (!this.leaving()) {
                        this.act(key);
                    }
                }
            });
        }

        this.hover();
        this.painter.draw(ui, now);
    }

    // ---- the crosshair: hidden while the Spotlight is up (it showed through the card as a faint "+")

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

    /** Whether the Spotlight is on screen: the crosshair returns on the frame the dismiss fade ends. */
    public static boolean hidesCrosshair() {
        Ui6SpotlightScreen spotlight = current();
        return spotlight != null && !spotlight.closed && !(spotlight.closingAt >= 0L && now() - spotlight.closingAt >= OPEN_MS);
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

    /** Puts the keyboard on inline button {@code index} of the selected row (-1: the row). */
    public void focusButton(int index) {
        this.buttonFocus = index;
    }
}
