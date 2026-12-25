package com.mentalfrostbyte.jello.gui.impl.jello.store;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Kind;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Offer;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Section;
import com.mentalfrostbyte.jello.gui.impl.jello.store.StoreShelf.Tile;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.plugin.store.PluginStore;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry;
import com.mentalfrostbyte.jello.plugin.store.StoreListing;
import com.mentalfrostbyte.jello.plugin.store.StorePower;
import com.mentalfrostbyte.jello.plugin.store.StoreView;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * The plugin store (boards r01 and r02): the plugins of Jello's list and the installed ones, found by section, kind and
 * search, and one plugin's page with its download, its switch and what it can use. Everything it does goes through
 * {@link PluginStore}; nothing is downloaded, changed or closed without a click.
 */
public final class PluginStoreScreen extends AiScreen {
    /** The project's own guide for plugin authors. */
    static final String GUIDE = "https://github.com/4meav/JelloRemade/blob/main/docs/jello6/PLUGINS.md";
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    /** The right-hand part: its left edge and width in the card. */
    private static final float CX = 318.0F;
    private static final float CW = 1252.0F;
    /** Where the scrolling part starts and ends in the card. */
    private static final float TOP = 20.0F;
    private static final float END = H - 20.0F;
    /** A list this fresh isn't looked for again just because the screen opened. */
    private static final long FRESH_MS = 60_000L;

    private final Ui6TextModel search = new Ui6TextModel().maxLength(60);
    private Section section = Section.DISCOVER;
    private @Nullable Kind kind;
    /** The plugin whose page is open, or null for the cards. */
    private @Nullable String open;
    /** How the last thing asked for on the open page ended, when its state doesn't say so. */
    private String answer = "";

    public PluginStoreScreen(@Nullable Screen parent) {
        super("Plugin store", parent);
        PluginStore store = PluginStore.get();
        if (System.currentTimeMillis() - store.checkedAt() > FRESH_MS || store.offline()) {
            store.refresh();
        } else {
            store.reload();
        }
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    /** Opens the page of the plugin {@code id}. */
    public void show(String id) {
        this.open = id;
        this.answer = "";
    }

    @Override
    public HubPage hubPage() {
        return HubPage.STORE;
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox + X;
        float y = this.oy + Y;
        PluginStore store = PluginStore.get();
        StoreView view = store.view();
        List<StoreEntry> plugins = withOthers(view);
        AiKit.frame(ui, AiWords.t("store.title", "Plugin store"), null, x, y, W, H);
        this.header(ui, store, view, plugins, x + W, y - 58.0F);
        this.side(ui, plugins, x, y);

        StoreEntry shown = this.open == null ? null : find(plugins, this.open);
        if (shown != null && !this.hasDialog()) {
            ui.input.escapable("page");
            if (ui.input.escaped("page")) {
                this.open = null;
                shown = null;
            }
        }

        if (shown != null) {
            this.page(ui, store, shown, x, y);
        } else {
            this.open = null;
            this.cards(ui, store, view, plugins, x, y);
        }
    }

    private static @Nullable StoreEntry find(List<StoreEntry> plugins, String id) {
        for (StoreEntry plugin : plugins) {
            if (plugin.id().equals(id)) {
                return plugin;
            }
        }

        return null;
    }

    /** The store's plugins and every other one the game runs: those have no listing, and the player looks after them. */
    private static List<StoreEntry> withOthers(StoreView view) {
        List<StoreEntry> plugins = new ArrayList<>(view.plugins());
        for (LoadedPlugin plugin : PluginManager.plugins()) {
            PluginInfo info = plugin.info();
            if (view.plugin(info.id()) == null) {
                plugins.add(new StoreEntry(info.id(), info.name(), null, StoreEntry.State.INSTALLED,
                        AiWords.t("store.notListed", "Not from the store."), 0.0F, info.version(), null, false, false, false));
            }
        }

        return plugins;
    }

    // ------------------------------------------------------------------------------------------------ frame

    /** "1 installed · checked 2 min ago"; not in the Jello Hub, whose search field is there. */
    private void header(Ui6Context ui, PluginStore store, StoreView view, List<StoreEntry> plugins, float right, float top) {
        if (AiKit.paged()) {
            return;
        }

        String checked;
        if (store.refreshing() || view.source() == StoreView.Source.LOADING) {
            checked = AiWords.t("store.checking", "checking for new plugins");
        } else if (store.offline()) {
            checked = store.checkedAt() == 0L ? AiWords.t("store.offline", "offline")
                    : AiWords.t("store.offlineSince", "offline, checked {0}", AiWords.ago(store.checkedAt()));
        } else {
            checked = store.checkedAt() == 0L ? AiWords.t("store.unchecked", "not checked yet")
                    : AiWords.t("store.checked", "checked {0}", AiWords.ago(store.checkedAt()));
        }

        float at = right - ui.textMiddle(AiLook.light(), "· " + checked, right, top + 12.0F, 20.0F, AiLook.onWorld(0.78F * 0.7F),
                Ui6Canvas.Align.RIGHT) - 10.0F;
        long installed = plugins.stream().filter(StoreShelf::installed).count();
        ui.textMiddle(AiLook.light(), AiWords.t("store.count", "{0} installed", JelloNumbers.count(installed)), at, top + 12.0F, 20.0F,
                AiLook.onWorld(0.78F), Ui6Canvas.Align.RIGHT);
    }

    private void side(Ui6Context ui, List<StoreEntry> plugins, float x, float y) {
        if (AiKit.field(ui, "search", this.search, x + 22.0F, y + 26.0F, 246.0F, 40.0F, AiWords.t("store.search", "Search plugins"),
                AiIcon.SEARCH)) {
            this.toCards();
        }

        AiIcon[] icons = {AiIcon.SPARK, AiIcon.CHECK, AiIcon.RETRY};
        for (Section s : Section.values()) {
            float ry = y + 84.0F + s.ordinal() * 48.0F;
            boolean on = s == this.section;
            long count = s == Section.DISCOVER ? 0L : plugins.stream()
                    .filter(p -> s == Section.INSTALLED ? StoreShelf.installed(p) : StoreShelf.in(p, s)).count();
            if (this.sideRow(ui, AiKit.part("section", s), x + 18.0F, ry, on)) {
                this.section = s;
                this.kind = null;
                this.search.setText("");
                this.toCards();
            }

            icons[s.ordinal()].draw(ui.canvas(), x + 30.0F, ry + 12.0F, 20.0F, on ? AiLook.accent() : AiLook.muted());
            float right = x + 260.0F;
            if (count > 0L) {
                right -= ui.textMiddle(AiLook.ui(), JelloNumbers.count(count), right, ry + 22.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT) + 10.0F;
            }

            this.sideLabel(ui, s.label(), x + 61.0F, ry, right - x - 61.0F, on);
        }

        AiKit.sect(ui, AiWords.t("store.kinds", "Kinds"), x + 32.0F, y + 252.0F);
        for (Kind k : Kind.values()) {
            float ry = y + 274.0F + k.ordinal() * 44.0F;
            boolean on = k == this.kind;
            if (this.sideRow(ui, AiKit.part("kind", k), x + 18.0F, ry, on)) {
                this.kind = on ? null : k;
                this.toCards();
            }

            this.sideLabel(ui, k.label(), x + 30.0F, ry, 230.0F, on);
        }

        AiKit.para(ui, AiWords.t("store.note", "Every plugin here was checked by Jello. Files from anywhere else still go in the plugins folder by hand."),
                x + 32.0F, y + H - 100.0F, 230.0F, 12.5F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 5, AiLook.ui());
        AiKit.divV(ui, x + 290.0F, y + 24.0F, H - 48.0F);
    }

    private boolean sideRow(Ui6Context ui, Object id, float x, float y, boolean on) {
        return AiKit.row(ui, id, x, y, 254.0F, 44.0F, on, true).clicked();
    }

    private void sideLabel(Ui6Context ui, String label, float x, float y, float w, boolean on) {
        ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), label, 16.0F, w), x, y + 22.0F, 16.0F, on ? AiLook.accent() : AiLook.ink());
    }

    private void toCards() {
        this.open = null;
        Ui6Scroll.of(this.ui, "cards").scrollTo(0.0F);
    }

    // ------------------------------------------------------------------------------------------------ cards

    private void cards(Ui6Context ui, PluginStore store, StoreView view, List<StoreEntry> plugins, float x, float y) {
        boolean plain = this.kind == null && this.search.text().isBlank();
        boolean discover = this.section == Section.DISCOVER;
        if (discover && plugins.stream().noneMatch(p -> p.listing() != null)) {
            this.noList(ui, store, view, x, y);
            return;
        }

        List<StoreEntry> picked = StoreShelf.pick(plugins, this.section, this.kind, this.search.text());
        StoreEntry featured = discover && plain ? StoreShelf.featured(plugins) : null;
        boolean own = discover && plain;
        String wait = StoreShelf.restartLine(plugins, (int) plugins.stream().filter(p -> p.waiting() == null && turned(store, p)).count());

        // The cards scroll; the restart row follows them, and stays in sight at the bottom when there are too many.
        float gridTop = featured != null ? 312.0F : 54.0F;
        int cells = picked.size() + (own ? 1 : 0);
        float gridEnd = gridTop + (cells == 0 ? 120.0F : ((cells + 2) / 3) * 128.0F - 14.0F);
        float waitY = gridEnd + 30.0F;
        float end = END;
        if (!wait.isEmpty() && waitY + 32.0F > END) {
            waitY = END - 36.0F;
            end = waitY - 14.0F;
        }

        Ui6Scroll scroll = Ui6Scroll.of(ui, "cards");
        float top = y + TOP;
        float off = scroll.begin(ui, "cards", x + CX - 12.0F, top, CW + 24.0F, end - TOP, gridEnd + 10.0F - TOP);
        float sy = y - off;
        if (featured != null) {
            this.banner(ui, store, featured, x + CX, sy + 26.0F);
        }

        AiKit.sect(ui, this.gridTitle(plain, discover), x + CX, sy + gridTop - 26.0F);
        for (int i = 0; i < cells; i++) {
            float cx = x + CX + (i % 3) * 422.0F;
            float cy = sy + gridTop + (i / 3) * 128.0F;
            if (cy + 114.0F < top || cy > y + end) {
                continue;
            }

            if (i < picked.size()) {
                this.card(ui, store, picked.get(i), cx, cy);
            } else {
                this.ownCard(ui, cx, cy);
            }
        }

        if (cells == 0) {
            this.nothing(ui, plain, x + CX, sy + gridTop);
        }

        scroll.end(ui);
        if (!wait.isEmpty()) {
            String close = AiWords.t("store.close", "Close the game");
            float bw = AiKit.buttonWidth(ui, Btn.SEC, close, null, true);
            if (AiKit.button(ui, "close", x + CX, y + waitY, Btn.SEC, close, null, true, true)) {
                this.askClose();
            }

            ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), wait, 14.0F, CW - bw - 14.0F), x + CX + bw + 14.0F, y + waitY + 16.0F, 14.0F,
                    AiLook.muted());
        }
    }

    private static boolean turned(PluginStore store, StoreEntry plugin) {
        StorePower power = store.power(plugin.id());
        return power != null && power.state() == StorePower.State.RESTART;
    }

    private String gridTitle(boolean plain, boolean discover) {
        if (!this.search.text().isBlank()) {
            return AiWords.t("store.results", "Found");
        }

        return this.kind != null ? this.kind.label() : discover ? AiWords.t("store.all", "All plugins") : this.section.label();
    }

    /** The search, the kind or the section has no plugin. */
    private void nothing(Ui6Context ui, boolean plain, float x, float y) {
        AiKit.dashedBox(ui, x, y, CW, 120.0F, AiLook.rTile(), 1.5F, AiLook.divider());
        String title;
        String sub;
        if (!plain) {
            title = this.search.text().isBlank() ? AiWords.t("store.none.kind", "No plugins of this kind yet")
                    : AiWords.t("store.none.search", "No plugin like that");
            sub = this.search.text().isBlank() ? AiWords.t("store.none.kindSub", "Click the kind again to see all plugins.")
                    : AiWords.t("store.none.hint", "Try another word, or another kind on the left.");
        } else if (this.section == Section.UPDATES) {
            title = AiWords.t("store.none.updates", "Everything is up to date");
            sub = AiWords.t("store.none.updatesSub", "Newer versions of your plugins show up here.");
        } else {
            title = AiWords.t("store.none.installed", "No plugins installed");
            sub = AiWords.t("store.none.installedSub", "Pick one under Discover. It starts working after a restart.");
        }

        ui.textMiddle(AiLook.ui(), title, x + CW * 0.5F, y + 48.0F, 17.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.ui(), sub, x + CW * 0.5F, y + 74.0F, 14.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
    }

    /** Discover without a list: on its way, no internet, or nothing in it yet. */
    private void noList(Ui6Context ui, PluginStore store, StoreView view, float x, float y) {
        float cx = x + CX + CW * 0.5F;
        float top = y + 206.0F;
        boolean loading = view.source() == StoreView.Source.LOADING || store.refreshing();
        boolean unreachable = !loading && store.offline();
        if (loading) {
            Ui6Controls.spinner(ui, cx, top + 42.0F, 20.0F, 3.5F);
        } else {
            tile(ui, unreachable ? Tile.SHIELD : Tile.SPARK, unreachable ? AiIcon.WARN : AiIcon.SPARK, cx - 42.0F, top, 84.0F, 22.0F);
        }

        String title = loading ? AiWords.t("store.loading", "Getting the list of plugins")
                : unreachable ? AiWords.t("store.unreachable", "Can't get the list of plugins") : AiWords.t("store.empty", "No plugins here yet");
        String sub = loading ? AiWords.t("store.loadingSub", "This takes a moment.")
                : unreachable ? AiWords.t("store.unreachableSub", "Jello got no answer. Check your internet connection. Your installed plugins still work.")
                : AiWords.t("store.emptySub", "New plugins show up here by themselves, without a new Jello. You can also write one.");
        ui.textMiddle(AiLook.medium(), title, cx, top + 120.0F, 22.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), sub, 15.0F, CW), cx, top + 150.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
        if (loading) {
            return;
        }

        String label = unreachable ? AiWords.t("store.retry", "Try again") : AiWords.t("store.guide", "Guide");
        float bw = AiKit.buttonWidth(ui, Btn.PRI, label, null, false);
        if (AiKit.button(ui, "nolist", cx - bw * 0.5F, top + 182.0F, Btn.PRI, label, null, false, true)) {
            if (unreachable) {
                store.refresh();
            } else {
                openLink(GUIDE);
            }
        }
    }

    /** A plugin's picture: its glyph, white, on its two colours (145 degrees, as the board has it). */
    private static void tile(Ui6Context ui, Tile tile, AiIcon icon, float x, float y, float size, float r) {
        Ui6Canvas c = ui.canvas();
        c.gradient(x, y, size, size, r, tile.light, Ui6Color.lerp(tile.light, tile.dark, 0.41F), tile.dark, Ui6Color.lerp(tile.light, tile.dark, 0.59F));
        icon.drawCentered(c, x + size * 0.5F, y + size * 0.5F, size * 0.52F, 0xFFFFFFFF);
    }

    private void banner(Ui6Context ui, PluginStore store, StoreEntry plugin, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float h = 236.0F;
        bannerFill(c, x, y, h);
        this.whiteCaption(ui, AiWords.t("store.featured", "Featured"), x + 32.0F, y + 28.0F);
        // The name opens its page, as its card does.
        Ui6Input.State st = ui.input.widget("featured", x, y, CW, h, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (st.clicked()) {
            this.show(plugin.id());
        }

        Tile tile = Tile.of(plugin.listing());
        c.gradient(x + 32.0F, y + 58.0F, 68.0F, 68.0F, 18.0F, 0x44FFFFFF, 0x32FFFFFF, 0x18FFFFFF, 0x2AFFFFFF);
        tile.icon.drawCentered(c, x + 66.0F, y + 92.0F, 35.0F, 0xFFFFFFFF);
        AiKit.textFit(ui, AiLook.medium(), plugin.title(), x + 118.0F, y + 64.4F, 30.0F, 0xFFFFFFFF, CW - 150.0F);
        AiKit.textFit(ui, AiLook.light(), plugin.listing().summary(), x + 118.0F, y + 100.4F, 16.0F, AiLook.onWorld(0.85F), CW - 150.0F);

        Offer offer = StoreShelf.offer(plugin, store.power(plugin.id()));
        String label = switch (offer) {
            case INSTALL -> AiWords.t("store.install", "Install");
            case UPDATE -> AiWords.t("store.update", "Update");
            case TRY_AGAIN -> AiWords.t("store.retry", "Try again");
            case RESTART -> AiWords.t("store.finish", "Restart to finish");
            case DOWNLOADING -> percent(plugin.progress());
            default -> AiWords.t("store.details", "Details");
        };
        float bw = 44.0F + ui.textWidth(AiLook.ui(), label, 16.0F);
        boolean enabled = offer != Offer.DOWNLOADING;
        Ui6Input.State button = ui.input.widget("featured_button", x + 32.0F, y + 164.0F, bw, 42.0F, enabled);
        c.roundRect(x + 32.0F, y + 164.0F, bw, 42.0F, 21.0F, button.hovered() && enabled ? 0xFFE9EDF2 : 0xFFFFFFFF);
        ui.textMiddle(AiLook.ui(), label, x + 54.0F, y + 185.0F, 16.0F, 0xFF1B1E23);
        if (button.hovered() && enabled) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (button.clicked() && enabled) {
            switch (offer) {
                case INSTALL, UPDATE, TRY_AGAIN -> this.get(store, plugin);
                case RESTART -> this.askClose();
                default -> this.show(plugin.id());
            }
        }

        String where = plugin.listing().legitSafe() ? AiWords.t("store.where.both", "Jello and Jello Legit")
                : AiWords.t("store.where.jello", "Jello only · off in Jello Legit");
        ui.textMiddle(AiLook.ui(), where, x + 44.0F + bw, y + 185.0F, 14.0F, AiLook.onWorld(0.8F));
    }

    /** {@link AiKit#sect} in white, for the banner. */
    private void whiteCaption(Ui6Context ui, String text, float x, float top) {
        float at = x;
        for (int cp : text.toUpperCase(java.util.Locale.ROOT).codePoints().toArray()) {
            at += ui.textMiddle(AiLook.medium(), Character.toString(cp), at, top + 7.2F, 12.0F, AiLook.onWorld(0.7F)) + 0.84F;
        }
    }

    private static final int BANNER_A = 0xFF173B63;
    private static final int BANNER_B = 0xFF2E7F8C;
    private static final int BANNER_C = 0xFF58B08F;

    /**
     * The board's {@code linear-gradient(115deg, A, B 60%, C)}. The canvas blends four corners, so it is drawn in three
     * parts that meet where the middle colour crosses the box: A to B, the strip with the crossing, B to C.
     */
    private static void bannerFill(Ui6Canvas c, float x, float y, float h) {
        double sin = Math.sin(Math.toRadians(115.0));
        double cos = -Math.cos(Math.toRadians(115.0));
        double length = CW * sin + h * cos;
        float from = (float) Math.floor((0.6 * length - h * cos) / sin);
        float to = (float) Math.ceil(0.6 * length / sin);
        float r = 18.0F;
        c.push();
        c.clip(x, y, from + 1.0F, h);
        part(c, x, y, 0.0F, from + r + 1.0F, h, r, sin / length, cos / length, 0);
        c.pop();
        c.push();
        c.clip(x + to - 1.0F, y, CW - to + 1.0F, h);
        part(c, x, y, to - r - 1.0F, CW, h, r, sin / length, cos / length, 1);
        c.pop();
        c.push();
        c.clip(x + from, y, to - from, h); // the same cut as its neighbours', or its top edge sticks out between pixels
        part(c, x, y, from, to, h, 0.0F, sin / length, cos / length, -1);
        c.pop();
    }

    /** The banner from {@code x0} to {@code x1}; {@code half} 0 goes on with A to B past the middle, 1 with B to C, -1 turns at it. */
    private static void part(Ui6Canvas c, float x, float y, float x0, float x1, float h, float r, double dx, double dy, int half) {
        c.gradient(x + x0, y, x1 - x0, h, r, bannerColor(x0 * dx, half), bannerColor(x1 * dx, half), bannerColor(x1 * dx + h * dy, half),
                bannerColor(x0 * dx + h * dy, half));
    }

    private static int bannerColor(double t, int half) {
        boolean first = half < 0 ? t < 0.6 : half == 0;
        double k = first ? t / 0.6 : (t - 0.6) / 0.4;
        int a = first ? BANNER_A : BANNER_B;
        int b = first ? BANNER_B : BANNER_C;
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = a >> shift & 0xFF;
            int to = b >> shift & 0xFF;
            out = out << 8 | Math.max(0, Math.min(255, (int) Math.round(from + (to - from) * k)));
        }

        return out;
    }

    private void card(Ui6Context ui, PluginStore store, StoreEntry plugin, float x, float y) {
        Object id = AiKit.part("card", plugin.id());
        if (AiKit.tileButton(ui, id, x, y, 408.0F, 114.0F, true).clicked()) {
            this.show(plugin.id());
        }

        Tile tile = Tile.of(plugin.listing());
        tile(ui, tile, tile.icon, x + 18.0F, y + 29.0F, 56.0F, 15.0F);
        StorePower power = store.power(plugin.id());
        Offer offer = StoreShelf.offer(plugin, power);
        float left = this.cardControl(ui, store, plugin, offer, x + 390.0F, y + 57.0F);
        float w = left - 14.0F - x - 88.0F;
        AiKit.textFit(ui, AiLook.ui(), plugin.title(), x + 88.0F, y + 38.0F, 17.0F, AiLook.ink(), w);
        boolean failed = plugin.state() == StoreEntry.State.FAILED || offer == Offer.STOPPED;
        // "Not for 26.4.1" beside it says that already.
        boolean said = offer == Offer.NOT_HERE && otherMinecraft(store, plugin);
        String sub = !plugin.message().isEmpty() && !said ? plugin.message() : power != null && !power.why().isEmpty() ? power.why()
                : plugin.listing() != null ? plugin.listing().summary() : "";
        AiKit.textFit(ui, AiLook.ui(), sub, x + 88.0F, y + 60.4F, 13.0F, failed ? AiLook.danger() : AiLook.muted(), w);
    }

    /** What a card has at its right, ending at {@code right}, its middle at {@code middle}; returns its left edge. */
    private float cardControl(Ui6Context ui, PluginStore store, StoreEntry plugin, Offer offer, float right, float middle) {
        return switch (offer) {
            case INSTALL, UPDATE, TRY_AGAIN -> {
                String label = offer == Offer.INSTALL ? AiWords.t("store.install", "Install")
                        : offer == Offer.UPDATE ? AiWords.t("store.update", "Update") : AiWords.t("store.retry", "Try again");
                float bw = AiKit.buttonWidth(ui, Btn.PRI, label, null, true);
                if (AiKit.button(ui, AiKit.part("get", plugin.id()), right - bw, middle - 16.0F, Btn.PRI, label, null, true, !store.busy(plugin.id()))) {
                    this.get(store, plugin);
                }

                yield right - bw;
            }
            case DOWNLOADING -> chip(ui, percent(plugin.progress()), Chip.AC, false, right, middle);
            case RESTART -> chip(ui, AiWords.t("store.chip.restart", "Restart"), Chip.WA, false, right, middle);
            case ON -> chip(ui, AiWords.t("store.chip.on", "On"), Chip.OK, true, right, middle);
            case OFF -> chip(ui, AiWords.t("store.chip.off", "Off"), Chip.NEU, false, right, middle);
            case STOPPED -> chip(ui, AiWords.t("store.chip.error", "Error"), Chip.BAD, false, right, middle);
            case INSTALLED -> chip(ui, AiWords.t("store.installed", "Installed"), Chip.NEU, false, right, middle);
            case NOT_HERE -> chip(ui, notHere(store, plugin), Chip.NEU, false, right, middle);
        };
    }

    private static float chip(Ui6Context ui, String label, Chip kind, boolean dot, float right, float middle) {
        float w = AiKit.chipWidth(ui, label, dot, 13.0F);
        AiKit.chip(ui, label, kind, dot, right - w, middle - 13.0F);
        return right - w;
    }

    private static boolean otherMinecraft(PluginStore store, StoreEntry plugin) {
        return plugin.listing() != null && !plugin.listing().minecraft().equals(store.minecraft());
    }

    private static String notHere(PluginStore store, StoreEntry plugin) {
        return otherMinecraft(store, plugin) ? AiWords.t("store.chip.notFor", "Not for {0}", store.minecraft())
                : AiWords.t("store.chip.cantRun", "Can't run here");
    }

    private static String percent(float progress) {
        return Math.round(progress * 100.0F) + "%";
    }

    private void ownCard(Ui6Context ui, float x, float y) {
        boolean clicked = AiKit.tileButton(ui, "own", x, y, 408.0F, 114.0F, true).clicked();
        tile(ui, Tile.SPARK, AiIcon.SPARK, x + 18.0F, y + 29.0F, 56.0F, 15.0F);
        String guide = AiWords.t("store.guide", "Guide");
        float bw = AiKit.buttonWidth(ui, Btn.SEC, guide, null, true);
        clicked |= AiKit.button(ui, "guide", x + 390.0F - bw, y + 41.0F, Btn.SEC, guide, null, true, true);
        float w = 390.0F - bw - 14.0F - 88.0F;
        AiKit.textFit(ui, AiLook.ui(), AiWords.t("store.own", "Make your own"), x + 88.0F, y + 38.0F, 17.0F, AiLook.ink(), w);
        AiKit.textFit(ui, AiLook.ui(), AiWords.t("store.ownSub", "How to write a plugin"), x + 88.0F, y + 60.4F, 13.0F, AiLook.muted(), w);
        if (clicked) {
            openLink(GUIDE);
        }
    }

    // ------------------------------------------------------------------------------------------------ one plugin

    private void page(Ui6Context ui, PluginStore store, StoreEntry plugin, float x, float y) {
        this.back(ui, x + CX, y + 26.0F);
        StoreListing listing = plugin.listing();
        LoadedPlugin own = listing == null ? PluginManager.byId(plugin.id()) : null;
        Tile tile = Tile.of(listing);
        tile(ui, tile, tile.icon, x + CX, y + 62.0F, 84.0F, 22.0F);
        StorePower power = store.power(plugin.id());
        float left = this.actions(ui, store, plugin, power, x + CX + CW, y + 80.0F);
        float w = left - 24.0F - x - 422.0F;
        String summary = listing != null ? listing.summary() : own != null && own.info().description() != null ? own.info().description() : "";
        AiKit.textFit(ui, AiLook.medium(), plugin.title(), x + 422.0F, y + 75.5F, 30.0F, AiLook.ink(), w);
        AiKit.textFit(ui, AiLook.ui(), summary, x + 422.0F, y + 114.5F, 15.0F, AiLook.muted(), w);

        String line = !plugin.message().isEmpty() ? plugin.message() : !this.answer.isEmpty() ? this.answer : power != null ? power.why() : "";
        if (!line.isEmpty() && plugin.state() != StoreEntry.State.DOWNLOADING) {
            boolean failed = plugin.state() == StoreEntry.State.FAILED || power != null && power.state() == StorePower.State.FAILED;
            AiKit.text(ui, AiLook.ui(), ui.canvas().fit(AiLook.ui(), line, 13.0F, 700.0F), x + CX + CW, y + 134.0F, 13.0F,
                    failed ? AiLook.danger() : plugin.waiting() != null ? AiLook.warnInk() : AiLook.muted(), Ui6Canvas.Align.RIGHT);
        }

        this.facts(ui, plugin, own, x + CX, y + 178.0F);
        AiKit.divH(ui, x + CX, y + 244.0F, CW);
        this.details(ui, plugin, own, x, y);
    }

    private void back(Ui6Context ui, float x, float y) {
        String label = this.kind != null ? this.kind.label() : this.section.label();
        float w = 21.0F + ui.textWidth(AiLook.ui(), label, 15.0F);
        Ui6Input.State st = ui.input.widget("back", x - 6.0F, y - 6.0F, w + 12.0F, 30.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        int ink = st.hovered() ? Ui6Color.darken(AiLook.accent(), 0.12F) : AiLook.accent();
        float u = 15.0F / 24.0F;
        ui.canvas().polyline(new float[] {x + 15.0F * u, y + 1.5F + 5.0F * u, x + 8.0F * u, y + 1.5F + 12.0F * u, x + 15.0F * u, y + 1.5F + 19.0F * u},
                2.0F * u, 0.0F, 0.0F, ink);
        ui.textMiddle(AiLook.ui(), label, x + 21.0F, y + 9.0F, 15.0F, ink);
        if (st.clicked()) {
            this.open = null;
        }
    }

    /** The buttons at the top right, ending at {@code right}; returns their left edge. */
    private float actions(Ui6Context ui, PluginStore store, StoreEntry plugin, @Nullable StorePower power, float right, float y) {
        if (plugin.state() == StoreEntry.State.DOWNLOADING) {
            String cancel = AiWords.t("store.dialog.cancel", "Cancel");
            float bw = AiKit.buttonWidth(ui, Btn.SEC, cancel, null, false);
            if (AiKit.button(ui, "cancel", right - bw, y, Btn.SEC, cancel, null, false, true)) {
                store.cancel(plugin.id());
            }

            float bx = right - bw - 14.0F - 210.0F;
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("store.state.downloading", "Downloading"), bx, y + 6.7F, 13.0F, AiLook.ink(), 160.0F);
            AiKit.text(ui, AiLook.ui(), percent(plugin.progress()), bx + 210.0F, y + 6.7F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            AiKit.bar(ui, bx, y + 29.3F, 210.0F, plugin.progress());
            return bx;
        }

        List<AiKit.Button> row = new ArrayList<>();
        boolean free = !store.busy(plugin.id());
        boolean restart = plugin.waiting() != null || power != null && power.state() == StorePower.State.RESTART;
        if (plugin.canUpdate()) {
            row.add(new AiKit.Button("p_update", Btn.PRI, plugin.state() == StoreEntry.State.FAILED ? AiWords.t("store.retry", "Try again")
                    : AiWords.t("store.update", "Update"), null, false, free));
        }

        if (plugin.canInstall()) {
            boolean keep = plugin.waiting() == StoreEntry.Waiting.REMOVE;
            row.add(new AiKit.Button("p_install", keep ? Btn.SEC : Btn.PRI, keep ? AiWords.t("store.keep", "Keep it")
                    : plugin.state() == StoreEntry.State.FAILED ? AiWords.t("store.retry", "Try again") : AiWords.t("store.install", "Install"), null, false, free));
        }

        if (restart) {
            row.add(new AiKit.Button("p_restart", plugin.canUpdate() ? Btn.SEC : Btn.PRI, AiWords.t("store.finish", "Restart to finish"), null));
        }

        if (power != null && power.canTurn() && plugin.waiting() != StoreEntry.Waiting.REMOVE) {
            row.add(new AiKit.Button("p_turn", Btn.SEC, power.on() ? AiWords.t("store.turnOff", "Turn off") : AiWords.t("store.turnOn", "Turn on"), null));
        }

        if (plugin.canRemove()) {
            row.add(new AiKit.Button("p_remove", Btn.DAN, AiWords.t("store.remove", "Remove"), null, false, free));
        }

        if (row.isEmpty()) {
            boolean here = plugin.state() == StoreEntry.State.INSTALLED;
            return chip(ui, here ? AiWords.t("store.installed", "Installed") : notHere(store, plugin), Chip.NEU, false, right, y + 21.0F);
        }

        float w = 10.0F * (row.size() - 1);
        for (AiKit.Button b : row) {
            w += AiKit.buttonWidth(ui, b.kind(), b.label(), null, false);
        }

        Object hit = AiKit.buttons(ui, right - w, y, w + 1.0F, 10.0F, row);
        if (hit != null) {
            switch ((String) hit) {
                case "p_update", "p_install" -> this.get(store, plugin);
                case "p_restart" -> this.askClose();
                case "p_turn" -> {
                    this.answer = "";
                    store.turn(plugin.id(), !power.on());
                }
                default -> this.askRemove(store, plugin);
            }
        }

        return right - w;
    }

    private void facts(Ui6Context ui, StoreEntry plugin, @Nullable LoadedPlugin own, float x, float y) {
        StoreListing l = plugin.listing();
        String version = l == null ? plugin.installed() : plugin.installed() != null && !plugin.installed().equals(l.version())
                ? AiWords.t("store.fact.newer", "{0}, {1} is out", plugin.installed(), l.version())
                : l.version() + " · " + AiWords.t("store.size", "{0} MB", JelloNumbers.decimal(Math.max(0.1, l.size() / 1_000_000.0), 1));
        this.fact(ui, AiWords.t("store.fact.version", "Version"), version == null ? "" : version, x, y, null);
        if (l == null) {
            if (own != null) {
                this.fact(ui, AiWords.t("store.fact.worksIn", "Works in"), worksIn(own.info().legitSafe()), x + 200.0F, y, null);
                this.fact(ui, AiWords.t("store.fact.by", "Made by"), String.join(", ", own.info().authors()), x + 400.0F, y, null);
            }

            return;
        }

        this.fact(ui, AiWords.t("store.fact.for", "For"), "Minecraft " + l.minecraft(), x + 200.0F, y, null);
        this.fact(ui, AiWords.t("store.fact.worksIn", "Works in"), worksIn(l.legitSafe()), x + 400.0F, y, null);
        this.fact(ui, AiWords.t("store.fact.source", "Source"), StoreShelf.source(l.page()), x + 600.0F, y, l.page());
        this.fact(ui, AiWords.t("store.fact.licence", "Licence"), l.license(), x + 800.0F, y, null);
        this.fact(ui, AiWords.t("store.fact.by", "Made by"), l.author(), x + 1000.0F, y, null);
    }

    private static String worksIn(boolean legitSafe) {
        return legitSafe ? AiWords.t("store.works.both", "Jello and Legit") : AiWords.t("store.works.jello", "Jello, not Legit");
    }

    /** A small caption and its value; one with a {@code link} opens it. */
    private void fact(Ui6Context ui, String label, String value, float x, float y, @Nullable String link) {
        float w = label.equals(AiWords.t("store.fact.by", "Made by")) ? 252.0F : 188.0F;
        AiKit.textFit(ui, AiLook.ui(), label, x, y, 13.0F, AiLook.muted(), w);
        int ink = AiLook.ink();
        String shown = ui.canvas().fit(AiLook.medium(), value, 19.0F, w);
        if (link != null) {
            Ui6Input.State st = ui.input.widget("source", x - 4.0F, y - 2.0F, ui.textWidth(AiLook.medium(), shown, 19.0F) + 8.0F, 46.0F, true);
            if (st.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
                ink = AiLook.accent();
            }

            if (st.clicked()) {
                openLink(link);
            }
        }

        AiKit.text(ui, AiLook.medium(), shown, x, y + 17.6F, 19.0F, ink);
    }

    /** Under the line: what it does and what changed on the left, what it can use and the check on the right. */
    private void details(Ui6Context ui, StoreEntry plugin, @Nullable LoadedPlugin own, float x, float y) {
        StoreListing l = plugin.listing();
        String about = l != null ? l.about().isEmpty() ? l.summary() : l.about()
                : own != null && own.info().description() != null ? own.info().description() : "";
        String changes = l == null ? "" : l.changes().isEmpty() ? AiWords.t("store.noChanges", "Its maker didn't write what changed in this version.") : l.changes();
        List<StoreShelf.Use> uses = l != null ? StoreShelf.uses(l) : own != null && !own.addsSummary().isEmpty()
                ? List.of(new StoreShelf.Use(AiIcon.LIST, own.addsSummary())) : List.of();

        float aboutH = height(ui, about);
        float changesTop = Math.max(420.0F, 292.0F + aboutH + 34.0F);
        float notesTop = Math.max(changesTop + 26.0F + height(ui, changes) + 34.0F, 536.0F);
        boolean notes = l != null && !l.notes().isEmpty();
        float leftEnd = notes ? notesTop + 26.0F + height(ui, l.notes()) : changesTop + 26.0F + height(ui, changes);
        float usesH = Math.max(l != null ? 250.0F : 120.0F, 48.0F + uses.size() * 38.0F + 50.0F);
        float rightEnd = 266.0F + usesH + (l != null ? 20.0F + 128.0F : 0.0F);

        float top = 246.0F;
        Ui6Scroll scroll = Ui6Scroll.of(ui, AiKit.part("details", plugin.id()));
        float off = scroll.begin(ui, AiKit.part("details", plugin.id()), x + CX - 12.0F, y + top, CW + 24.0F, H - 6.0F - top,
                Math.max(leftEnd, rightEnd) + 14.0F - top);
        float sy = y - off;
        float lx = x + CX;
        AiKit.sect(ui, AiWords.t("store.does", "What it does"), lx, sy + 266.0F);
        paragraph(ui, about, lx, sy + 292.0F);
        if (l != null) {
            AiKit.sect(ui, AiWords.t("store.changed", "What changed"), lx, sy + changesTop);
            paragraph(ui, changes, lx, sy + changesTop + 26.0F);
        }

        if (notes) {
            AiKit.sect(ui, AiWords.t("store.goodToKnow", "Good to know"), lx, sy + notesTop);
            paragraph(ui, l.notes(), lx, sy + notesTop + 26.0F);
        }

        float rx = x + 960.0F;
        AiKit.tile(ui, rx, sy + 266.0F, 610.0F, usesH);
        AiKit.sect(ui, AiWords.t("store.canUse", "What it can use"), rx + 24.0F, sy + 286.0F);
        for (int i = 0; i < uses.size(); i++) {
            float ry = sy + 266.0F + 48.0F + i * 38.0F;
            uses.get(i).icon().draw(ui.canvas(), rx + 24.0F, ry, 19.0F, AiLook.muted());
            ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), uses.get(i).label(), 15.0F, 530.0F), rx + 55.0F, ry + 9.5F, 15.0F, AiLook.ink());
        }

        AiKit.textFit(ui, AiLook.ui(), AiWords.t("store.trust", "A plugin is a program on your computer. Only install ones you trust."), rx + 24.0F,
                sy + 266.0F + usesH - 44.0F, 13.0F, AiLook.warnInk(), 560.0F);
        if (l != null) {
            float cy = sy + 266.0F + usesH + 20.0F;
            AiKit.tile(ui, rx, cy, 610.0F, 128.0F);
            AiIcon.SHIELD.draw(ui.canvas(), rx + 24.0F, cy + 49.0F, 30.0F, AiLook.accent());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("store.safe", "Checked before it installs"), rx + 70.0F, cy + 35.0F, 16.0F, AiLook.ink(), 516.0F);
            AiKit.para(ui, AiWords.t("store.safeSub", "The file must match the one Jello checked, byte for byte. If it doesn't, nothing is installed."),
                    rx + 70.0F, cy + 57.0F, 516.0F, 13.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        }

        scroll.end(ui);
    }

    /** A text of the list, as it is: the kit's own marks mean nothing in it. */
    private static float paragraph(Ui6Context ui, String text, float x, float y) {
        return AiKit.para(ui, text.replace("*", ""), x, y, 600.0F, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 60);
    }

    private static float height(Ui6Context ui, String text) {
        return text.isEmpty() ? 0.0F : AiKit.paraHeight(ui, text.replace("*", ""), 600.0F, 15.0F, 22.0F, 60, AiLook.light());
    }

    // ------------------------------------------------------------------------------------------------ actions

    /** Install, Update, Try again and Keep it. */
    private void get(PluginStore store, StoreEntry plugin) {
        this.answered(plugin, plugin.canUpdate() ? store.update(plugin.id()) : store.install(plugin.id()));
    }

    private void askRemove(PluginStore store, StoreEntry plugin) {
        this.showDialog(new StoreDialog(AiWords.t("store.remove.title", "Remove {0}?", plugin.title()),
                AiWords.t("store.remove.body", "Its file leaves the plugins folder, at once or when Minecraft closes. Its settings stay, for when you install it again."),
                AiWords.t("store.remove", "Remove"), Btn.DFILL, () -> this.answered(plugin, store.remove(plugin.id()))));
    }

    /** Minecraft can't start itself again (the launcher does), so this closes the game and says so. */
    private void askClose() {
        this.showDialog(new StoreDialog(AiWords.t("store.close.title", "Close Minecraft?"),
                AiWords.t("store.close.body", "Jello can't start the game again by itself. Start it from your launcher, and the change is made."),
                AiWords.t("store.close", "Close the game"), Btn.PRI, () -> {
                    Client.getInstance().saveClientData();
                    this.minecraft.stop();
                }));
    }

    /** Says how it ended: on the plugin's page when that is open, else in a toast when the card doesn't show it. */
    private void answered(StoreEntry plugin, CompletableFuture<PluginStore.Result> result) {
        this.answer = "";
        result.thenAccept(r -> this.minecraft.execute(() -> {
            if (plugin.id().equals(this.open)) {
                this.answer = r.message();
            } else if (!r.ok()) {
                AiActions.toast(plugin.title(), r.message());
            }
        }));
    }

    private static void openLink(String link) {
        try {
            Blaze3D.openUri(URI.create(link));
        } catch (RuntimeException e) {
            PluginManager.LOGGER.warn("Plugin store: could not open {}", link, e);
        }
    }
}
