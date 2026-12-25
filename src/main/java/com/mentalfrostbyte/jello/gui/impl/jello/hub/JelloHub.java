package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.mentalfrostbyte.jello.ai.keys.AiKeys;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.SpotlightHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.ui.NetIcons;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Avatar;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The Jello Hub (boards S1 to S8): one window with a menu on the left that Jello's in-game screens are pages of. Every page
 * stays a screen of its own ({@link HubContent}); this draws the window around it, the same one for all of them, and
 * takes the clicks and keys that belong to the window. It always has the Jello 6 look.
 */
public final class JelloHub {
    /** The window on a 1920 x 1080 board. */
    public static final float WIN_W = 1772.0F;
    public static final float WIN_H = 880.0F;
    private static final float RAIL = 230.0F;
    private static final float PANE_X = RAIL + 18.0F;
    private static final float PANE_Y = 96.0F;
    public static final float PANE_W = WIN_W - PANE_X - 18.0F;
    public static final float PANE_H = WIN_H - PANE_Y - 18.0F;
    private static final float RADIUS = 24.0F;
    private static final float SEARCH_W = 236.0F;
    private static final HubPage.Section[] ROWS = {HubPage.Section.HOME, HubPage.Section.AI, HubPage.Section.MAP,
            HubPage.Section.FRIENDS, HubPage.Section.LIBRARY, HubPage.Section.WARDROBE, HubPage.Section.PLUGINS};

    /** The window's own widgets and springs, kept between pages so the selection slides from row to row. */
    private static final Ui6Context UI = new Ui6Context();
    /** When it was drawn last: opened anew, nothing slides in from the page it was closed on. */
    private static long drawnAt;
    /** The page to act on after the frame: a click must not swap the screen while it is being drawn. */
    private static @Nullable Runnable next;

    private JelloHub() {
    }

    /** A rectangle in the units the caller draws in. */
    public record Pane(float x, float y, float w, float h) {
    }

    // ------------------------------------------------------------------------------------------------ what is a page

    /** The page {@code screen} shows, or null when it is a screen of its own. */
    public static @Nullable HubContent content(@Nullable Screen screen) {
        HubContent content = screen instanceof HubContent c ? c
                : screen instanceof SigmaScreenHost host && host.getRoot() instanceof HubContent c ? c : null;
        return content != null && shown(content) ? content : null;
    }

    /** True when {@code content} draws inside the hub: in a world, for a screen that is a page. */
    public static boolean shown(HubContent content) {
        return Minecraft.getInstance().level != null && content.hubPage() != null;
    }

    // ------------------------------------------------------------------------------------------------ geometry

    /** Logical units per board pixel of the window: 1, or less when the game's window is smaller than the board. */
    public static float density() {
        return Math.min(1.0F, Math.min(Ui6Scale.logicalWidth() / AiKit.BOARD_W, Ui6Scale.logicalHeight() / AiKit.BOARD_H));
    }

    private static float winX() {
        return Math.round((Ui6Scale.logicalWidth() / density() - WIN_W) * 0.5F);
    }

    private static float winY() {
        return Math.round((Ui6Scale.logicalHeight() / density() - WIN_H) * 0.5F);
    }

    /** Where a page's content goes, for a screen drawing at {@code density} logical units per unit. */
    public static Pane pane(float density) {
        float k = density() / density;
        return new Pane((winX() + PANE_X) * k, (winY() + PANE_Y) * k, PANE_W * k, PANE_H * k);
    }

    /** The whole window, likewise. */
    public static Pane window(float density) {
        float k = density() / density;
        return new Pane(winX() * k, winY() * k, WIN_W * k, WIN_H * k);
    }

    /** {@link #pane} in window pixels, which the Sigma screens lay out in. */
    public static Pane sigmaPane() {
        return pane(Ui6Scale.pixelRatio() / Ui6Scale.get());
    }

    /** How many times as big as at 1080p the hub is, never under 1: what a {@link HubContent#hubZooms} page is drawn at. */
    public static float zoom() {
        return Math.max(1.0F, sigmaPane().w() / PANE_W);
    }

    /** {@link #sigmaPane} for a page that is drawn at {@link #zoom}. */
    public static Pane zoomPane() {
        Pane pane = sigmaPane();
        float zoom = zoom();
        return new Pane(pane.x() / zoom, pane.y() / zoom, pane.w() / zoom, pane.h() / zoom);
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** Draws the world behind, the window, its menu and its header. A page calls it before anything of its own. */
    public static void draw(GuiGraphicsExtractor graphics, HubContent content) {
        JelloUi.jello6(() -> {
            long now = System.nanoTime();
            if (now - drawnAt > 250_000_000L) {
                UI.anim.clear();
            }

            drawnAt = now;
            float density = density();
            if (UI.begin(graphics, density, Ui6Scale.mouseX() / density, Ui6Scale.mouseY() / density)) {
                paint(UI, content);
            }

            UI.end();
        });
        Runnable todo = next;
        if (todo != null) {
            next = null;
            Minecraft.getInstance().execute(todo);
        }
    }

    private static void paint(Ui6Context ui, HubContent content) {
        AiKit.background(ui);
        float x = winX();
        float y = winY();
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, WIN_W, WIN_H, RADIUS, AiLook.cardShadow());
        c.glass(x, y, WIN_W, WIN_H, RADIUS, new GlassStyle(0xFFFFFFFF, 0.0F, 1.3F, 0.0F, 0.0F, null, false));
        c.roundRect(x, y, WIN_W, WIN_H, RADIUS, AiLook.cardGlass());
        c.push();
        c.clip(x, y, RAIL, WIN_H);
        c.roundRect(x, y, RAIL + RADIUS * 2.0F, WIN_H, RADIUS, 0x1228466E);
        c.pop();

        boolean live = !content.hubModal();
        if (!live) {
            ui.input.pushClip(0.0F, 0.0F, 0.0F, 0.0F);
        }

        rail(ui, content, x, y);
        header(ui, content, x, y);
        if (!live) {
            ui.input.popClip();
        }
    }

    private static void rail(Ui6Context ui, HubContent content, float x, float y) {
        Ui6Canvas c = ui.canvas();
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            Ui6Avatar.head(ui, player.getSkin().body().texturePath(), x + 22.0F, y + 26.0F, 38.0F);
        }

        String name = player != null ? player.getGameProfile().name() : Minecraft.getInstance().getUser().getName();
        AiKit.textFit(ui, AiLook.medium(), name, x + 72.0F, y + 27.0F, 16.0F, AiLook.ink(), RAIL - 86.0F);
        AiKit.textFit(ui, AiLook.ui(), presence(), x + 72.0F, y + 47.0F, 12.5F, AiLook.muted(), RAIL - 86.0F);

        HubPage.Section on = content.hubPage().section();
        float slot = on == HubPage.Section.SETTINGS ? settingsY() : 94.0F + indexOf(on) * 52.0F;
        float at = y + ui.anim.value("hub.rail", 0, slot, com.mentalfrostbyte.jello.ui6.Ui6Tokens.spring("snappy"));
        c.roundRect(x + 14.0F, at, RAIL - 28.0F, 46.0F, 12.0F, AiLook.accent());
        for (int i = 0; i < ROWS.length; i++) {
            row(ui, ROWS[i], ROWS[i] == on, x + 14.0F, y + 94.0F + i * 52.0F);
        }

        row(ui, HubPage.Section.SETTINGS, on == HubPage.Section.SETTINGS, x + 14.0F, y + settingsY());

        float ky = y + WIN_H - 48.0F;
        float kx = x + 28.0F;
        String key = AiKeysText.hub();
        boolean deep = content.hubTitle() != null;
        if (deep) {
            kx += AiKit.keycap(ui, "Esc", kx, ky) + 8.0F;
            kx += ui.textMiddle(AiLook.ui(), JelloText.t("jellohub.back", "back"), kx, ky + 13.0F, 13.0F, AiLook.muted()) + 8.0F;
            if (!key.isEmpty()) {
                kx += ui.textMiddle(AiLook.ui(), "·", kx, ky + 13.0F, 13.0F, AiLook.muted()) + 8.0F;
                kx += AiKit.keycap(ui, key, kx, ky) + 8.0F;
                ui.textMiddle(AiLook.ui(), JelloText.t("jellohub.closes", "closes"), kx, ky + 13.0F, 13.0F, AiLook.muted());
            }
        } else {
            if (!key.isEmpty()) {
                kx += AiKit.keycap(ui, key, kx, ky) + 8.0F;
                kx += ui.textMiddle(AiLook.ui(), JelloText.t("jellohub.or", "or"), kx, ky + 13.0F, 13.0F, AiLook.muted()) + 8.0F;
            }

            kx += AiKit.keycap(ui, "Esc", kx, ky) + 8.0F;
            ui.textMiddle(AiLook.ui(), JelloText.t("jellohub.closes", "closes"), kx, ky + 13.0F, 13.0F, AiLook.muted());
        }
    }

    private static float settingsY() {
        return WIN_H - 112.0F;
    }

    private static int indexOf(HubPage.Section section) {
        for (int i = 0; i < ROWS.length; i++) {
            if (ROWS[i] == section) {
                return i;
            }
        }

        return 0;
    }

    private static void row(Ui6Context ui, HubPage.Section section, boolean on, float x, float y) {
        float w = RAIL - 28.0F;
        Ui6Input.State st = ui.input.widget(AiKit.part("hub.row", section.name()), x, y, w, 46.0F, true);
        Ui6Canvas c = ui.canvas();
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float hv = ui.anim.value01(AiKit.part("hub.row", section.name()), 0, st.hovered() && !on ? 1.0F : 0.0F,
                com.mentalfrostbyte.jello.ui6.Ui6Tokens.spring("quick"));
        if (hv > 0.01F) {
            c.roundRect(x, y, w, 46.0F, 12.0F, Ui6Color.withAlpha(AiLook.ink(), 0.05F * hv));
        }

        if (st.focusVisible()) {
            c.roundRect(x - 2.0F, y - 2.0F, w + 4.0F, 50.0F, 14.0F, 0, 2.0F, AiLook.accent(0.5F));
        }

        int ink = on ? 0xFFFFFFFF : AiLook.ink();
        icon(section).draw(c, x + 14.0F, y + 12.5F, 21.0F, on ? 0xFFFFFFFF : AiLook.muted());
        int count = switch (section) {
            case FRIENDS -> HubNews.friends();
            case PLUGINS -> HubNews.pluginUpdates();
            default -> 0;
        };
        float right = x + w - 14.0F;
        if (section == HubPage.Section.MAP) {
            NetIcons.EXTERNAL.draw(c, right - 15.0F, y + 15.5F, 15.0F, Ui6Color.withAlpha(AiLook.muted(), 0.7F));
            right -= 23.0F;
        } else if (count > 0) {
            String text = count > 99 ? "99+" : String.valueOf(count);
            float bw = Math.max(20.0F, ui.textWidth(AiLook.ui(), text, 12.0F) + 12.0F);
            c.roundRect(right - bw, y + 13.0F, bw, 20.0F, 10.0F, on ? 0x47FFFFFF : AiLook.accentSoft());
            ui.textMiddle(AiLook.ui(), text, right - bw * 0.5F, y + 23.0F, 12.0F, on ? 0xFFFFFFFF : AiLook.accent(), Ui6Canvas.Align.CENTER);
            right -= bw + 8.0F;
        }

        AiKit.textFit(ui, on ? AiLook.medium() : AiLook.ui(), section.label(), x + 48.0F, y + 23.0F - 9.9F, 16.5F, ink, right - x - 48.0F);
        if (st.clicked()) {
            HubPage first = section.first();
            next = first != null ? () -> go(first) : JelloHub::map;
        }
    }

    private static NetIcons icon(HubPage.Section section) {
        return switch (section) {
            case HOME -> NetIcons.HOME;
            case AI -> NetIcons.NAV;
            case MAP -> NetIcons.MAP;
            case FRIENDS -> NetIcons.USERS;
            case LIBRARY -> NetIcons.FILM;
            case WARDROBE -> NetIcons.SHIRT;
            case PLUGINS -> NetIcons.PLUG;
            case SETTINGS -> NetIcons.GEAR;
        };
    }

    private static String presence() {
        NetworkClient orbit = NetworkClient.get();
        if (!orbit.joined()) {
            return JelloText.t("jellohub.in_game", "In game");
        }

        return orbit.status() != NetworkClient.Status.ONLINE ? JelloText.t("jellohub.offline", "Offline")
                : orbit.choices().appearOffline() ? JelloText.t("jellohub.appears_offline", "Appears offline") : JelloText.t("jellohub.online", "Online");
    }

    private static void header(Ui6Context ui, HubContent content, float x, float y) {
        Ui6Canvas c = ui.canvas();
        HubPage page = content.hubPage();
        float at = x + PANE_X + 8.0F;
        float center = y + 48.0F;
        float right = x + WIN_W - 26.0F;
        float searchX = right - SEARCH_W;
        String deep = content.hubTitle();
        if (deep != null) {
            String back = content.hubBackLabel() != null ? content.hubBackLabel() : page.label();
            float bw = 32.0F + ui.textWidth(AiLook.light(), back, 22.0F);
            Ui6Input.State st = ui.input.widget("hub.back", at - 8.0F, center - 20.0F, bw + 14.0F, 40.0F, true);
            if (st.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
                c.roundRect(at - 8.0F, center - 20.0F, bw + 14.0F, 40.0F, 10.0F, Ui6Color.withAlpha(AiLook.ink(), 0.045F));
            }

            NetIcons.BACK.draw(c, at, center - 10.0F, 20.0F, AiLook.accent());
            ui.textMiddle(AiLook.light(), back, at + 32.0F, center, 22.0F, AiLook.muted());
            float tx = at + bw + 12.0F;
            tx += ui.textMiddle(AiLook.light(), "/", tx, center, 20.0F, AiLook.faint()) + 12.0F;
            AiKit.textFit(ui, AiLook.medium(), deep, tx, center - 18.0F, 30.0F, AiLook.ink(), searchX - 20.0F - tx);
            if (st.clicked()) {
                next = content::hubBack;
            }
        } else {
            at += ui.textMiddle(AiLook.medium(), page.section().label(), at, center, 30.0F, AiLook.ink()) + 24.0F;
            List<HubPage> tabs = tabs(page.section());
            if (tabs.size() > 1) {
                String[] words = new String[tabs.size()];
                for (int i = 0; i < words.length; i++) {
                    words[i] = tabs.get(i).label();
                }

                float size = 15.0F;
                while (size > 11.0F && AiKit.segWidth(ui, words, size) > searchX - 20.0F - at) {
                    size -= 0.5F;
                }

                int on = tabs.indexOf(page);
                int picked = AiKit.seg(ui, "hub.tabs." + page.section(), at, center - 18.0F, words, on, size, true);
                if (picked != on) {
                    HubPage to = tabs.get(picked);
                    next = () -> go(to);
                }
            }
        }

        Ui6Input.State find = ui.input.widget("hub.search", searchX, center - 20.0F, SEARCH_W, 40.0F, true);
        if (find.hovered()) {
            ui.cursor(CursorTypes.IBEAM);
        }

        c.roundRect(searchX, center - 20.0F, SEARCH_W, 40.0F, 12.0F, find.hovered() ? Ui6Color.withAlpha(AiLook.ink(), 0.09F) : AiLook.field());
        AiIcon.SEARCH.draw(c, searchX + 13.0F, center - 9.0F, 18.0F, AiLook.faint());
        String key = PaletteIndex.keyLabel(com.mentalfrostbyte.Client.getInstance().moduleManager.getKeyManager().getKeybindFor(KeyManager.SPOTLIGHT_SCREEN));
        key = key == null ? "" : key;
        float kw = key.isEmpty() ? 0.0F : AiKit.keycapWidth(ui, key);
        if (kw > 0.0F) {
            AiKit.keycap(ui, key, searchX + SEARCH_W - 12.0F - kw, center - 13.0F);
        }

        AiKit.textFit(ui, AiLook.ui(), JelloText.t("jellohub.search", "Search Jello"), searchX + 39.0F, center - 9.6F, 16.0F, AiLook.faint(),
                SEARCH_W - 62.0F - kw);
        if (find.clicked()) {
            next = JelloHub::search;
        }
    }

    /** The tabs of a section that have something behind them: Orbit's need it joined, the plugins' need plugins. */
    private static List<HubPage> tabs(HubPage.Section section) {
        List<HubPage> tabs = HubPage.tabs(section);
        tabs.removeIf(page -> !HubPages.available(page));
        return tabs;
    }

    // ------------------------------------------------------------------------------------------------ going places

    /** Opens the hub on Home, or closes it when it is open. */
    public static void toggle() {
        if (content(Minecraft.getInstance().gui.screen()) != null) {
            close();
        } else {
            go(HubPage.HOME);
        }
    }

    /** False while nothing is behind {@code page} (Orbit not joined, Studio off). */
    public static boolean available(HubPage page) {
        return HubPages.available(page);
    }

    /** The map, full screen. */
    static void map() {
        HubUse.used("map");
        UxScreens.openByName(UxScreens.MAPS);
    }

    public static void go(HubPage page) {
        HubUse.used(page.name().toLowerCase(java.util.Locale.ROOT));
        Screen screen = HubPages.create(page);
        if (screen != null) {
            Minecraft.getInstance().gui.setScreen(screen);
        }
    }

    public static void close() {
        Minecraft.getInstance().gui.setScreen(null);
    }

    private static void search() {
        Minecraft.getInstance().gui.setScreen(new SpotlightHolder(Component.literal("Spotlight")));
    }

    /**
     * A page's {@code onClose}: a page of the menu or its tabs closes the hub, one opened from another goes back to
     * {@code parent}. Outside the hub it always goes to {@code parent}.
     */
    public static void leave(HubContent content, @Nullable Screen parent) {
        boolean main = shown(content) && content.hubTitle() == null;
        Minecraft.getInstance().gui.setScreen(main ? null : parent);
    }

    // ------------------------------------------------------------------------------------------------ input

    /** From {@code UxClient}: the window gets the clicks on its own parts before the page does. */
    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof HubContent) && !(screen instanceof SigmaScreenHost)) {
                return;
            }

            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                HubContent content = content(s);
                if (content == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT || !onChrome()) {
                    return true;
                }

                UI.input.mouseDown(false);
                return false;
            });
            ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> {
                if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && UI.input.isPointerDown()) {
                    UI.input.mouseUp();
                    return false;
                }

                return true;
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
                HubContent content = content(s);
                if (content == null || content.hubTyping() || content.hubModal() || !AiKeys.HUB.matches(event)) {
                    return true;
                }

                close();
                return false;
            });
        });
    }

    /** The pointer is over one of the window's own parts. */
    private static boolean onChrome() {
        return UI.input.hot() != null;
    }

    /** Dev (capture runner): the window's own widgets, clicked by id like a page's. */
    public static Ui6Context ui() {
        return UI;
    }
}
