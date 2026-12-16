package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.WelcomeTour;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6.Ui6SpotlightScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.UxDevHarness.shot;

/** TODO(release-remove): the harness scenarios, one block per UX feature. */
final class UxScenarios {
    private static final Logger LOGGER = LogUtils.getLogger();

    private UxScenarios() {
    }

    private static void step(List<UxDevHarness.Step> steps, int wait, String label, Consumer<Minecraft> action) {
        steps.add(new UxDevHarness.Step(wait, null, label, action));
    }

    private static void until(List<UxDevHarness.Step> steps, BooleanSupplier until, String label, Consumer<Minecraft> action) {
        steps.add(new UxDevHarness.Step(0, until, label, action));
    }

    static void add(List<UxDevHarness.Step> steps, Set<String> scenarios) {
        step(steps, 30, "waypoints", mc -> {
            UxDevHarness.waypoint(mc, "Home", 24, 18);
            UxDevHarness.waypoint(mc, "Village", 420, -260);
            UxDevHarness.waypoint(mc, "Mine entrance", -160, 90);
        });
        if (scenarios.contains("spotlight")) {
            spotlight(steps);
        }
        if (scenarios.contains("pill")) {
            pill(steps);
        }
        if (scenarios.contains("tour")) {
            tour(steps);
        }
        if (scenarios.contains("music")) {
            music(steps);
        }
        if (scenarios.contains("maps")) {
            maps(steps);
        }
    }

    private static UxMapFrame mapFrame() {
        return UxDevHarness.root() instanceof MapsScreen screen && screen.field21036.field20614 instanceof UxMapFrame frame ? frame : null;
    }

    private static Waypoint named(String name) {
        return WaypointStore.current().all().stream().filter(w -> w.name().equals(name)).findFirst().orElse(null);
    }

    /** Turns the player toward {@code w}, looking a little down, for in-world shots. */
    private static void faceToward(Minecraft mc, Waypoint w) {
        if (mc.player == null || w == null) {
            return;
        }
        double dx = w.pos().getX() + 0.5 - mc.player.getX(), dz = w.pos().getZ() + 0.5 - mc.player.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        mc.player.setYRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setXRot(30.0F);
        mc.player.xRotO = 30.0F;
    }

    private static void maps(List<UxDevHarness.Step> steps) {
        step(steps, 5, "map waypoints", mc -> {
            UxDevHarness.waypoint(mc, "Lake", 60, -40);
            UxDevHarness.waypoint(mc, "Tower", -70, 30);
            UxDevHarness.waypoint(mc, "Farm", 34, 52);
        });
        step(steps, 5, "maps open", mc -> UxScreens.openByName(UxScreens.MAPS));
        step(steps, 30, "shot open", mc -> {
            LOGGER.info("[UX harness] maps frame is UxMapFrame: {}", mapFrame() != null);
            shot(mc, "maps-1-open");
        });
        step(steps, 0, "zoom at farm", mc -> {
            UxMapFrame f = mapFrame();
            Waypoint farm = named("Farm");
            if (f != null && farm != null) {
                f.view().zoomAt(2.5F, f.view().screenX(farm.pos().getX() + 0.5), f.view().screenY(farm.pos().getZ() + 0.5));
            }
        });
        step(steps, 8, "shot zooming", mc -> shot(mc, "maps-2-zooming-at-cursor"));
        step(steps, 25, "shot zoomed", mc -> shot(mc, "maps-3-zoomed"));
        step(steps, 0, "card", mc -> {
            UxMapFrame f = mapFrame();
            if (f != null && named("Farm") != null) {
                f.openCard(named("Farm"));
            }
        });
        step(steps, 20, "shot card", mc -> shot(mc, "maps-4-callout"));
        step(steps, 0, "go", mc -> {
            UxMapFrame f = mapFrame();
            if (f != null) {
                f.go(named("Farm"));
            }
        });
        step(steps, 40, "shot route", mc -> shot(mc, "maps-5-route"));
        step(steps, 0, "grab", mc -> {
            if (mapFrame() != null) {
                mapFrame().closeCard();
                mapFrame().view().grab();
            }
        });
        for (int i = 0; i < 4; i++) {
            step(steps, 0, "drag", mc -> {
                if (mapFrame() != null) {
                    mapFrame().view().drag(-22, -8);
                }
            });
        }
        step(steps, 0, "release", mc -> {
            if (mapFrame() != null) {
                mapFrame().view().release();
            }
        });
        step(steps, 3, "shot glide", mc -> shot(mc, "maps-6-fling-glide"));
        step(steps, 30, "zoom out", mc -> {
            if (mapFrame() != null) {
                mapFrame().recenter();
                mapFrame().view().zoomTo(24, 0, 0);
            }
        });
        step(steps, 35, "shot zoomed out", mc -> shot(mc, "maps-7-zoomed-out-recentered"));
        step(steps, 0, "stop", mc -> PathingService.get().stop());
        // Escape, as a player closes Maps: MapsScreen's own close drops its blur, which would wash out the thin route
        step(steps, 0, "close", mc -> UxDevHarness.press(mc, InputConstants.KEY_ESCAPE));
        step(steps, 20, "world route", mc -> PaletteIndex.gotoWaypoint(named("Lake")));
        // the route is the first 48 blocks toward the goal at waist height: look along it
        step(steps, 28, "face route", mc -> faceToward(mc, named("Lake")));
        step(steps, 2, "shot world route", mc -> shot(mc, "maps-8-route-in-world"));
        step(steps, 0, "stop", mc -> PathingService.get().stop());
        step(steps, 10, "settle", mc -> {
        });
    }

    private static void tour(List<UxDevHarness.Step> steps) {
        step(steps, 10, "tour open", mc -> {
            UxStore.setTourSeen(false);
            WelcomeTour.open();
        });
        for (int i = 0; i < 4; i++) {
            int page = i;
            if (page > 0) {
                step(steps, 0, "tour next", mc -> UxDevHarness.press(mc, InputConstants.KEY_RIGHT));
            }
            step(steps, 25, "shot tour " + page, mc -> shot(mc, "tour-" + (page + 1) + "-page"));
        }
        step(steps, 0, "tour finish", mc -> UxDevHarness.press(mc, InputConstants.KEY_RETURN));
        step(steps, 15, "tour seen", mc -> LOGGER.info("[UX harness] tour seen after finish: {} (screen {})", UxStore.tourSeen(), mc.gui.screen()));
        step(steps, 5, "empty state", mc -> EmptyStateDemo.open());
        step(steps, 20, "shot empty", mc -> shot(mc, "tour-5-empty-state"));
        step(steps, 0, "close", mc -> UxScreens.close());
        step(steps, 10, "settle", mc -> {
        });
    }

    private static NowPlayingScreen nowPlaying() {
        return UxDevHarness.root() instanceof NowPlayingScreen s ? s : null;
    }

    private static void music(List<UxDevHarness.Step> steps) {
        step(steps, 5, "no music", mc -> NowPlayingScreen.open());
        step(steps, 25, "shot nothing", mc -> shot(mc, "music-1-nothing-playing"));
        step(steps, 0, "close", mc -> UxScreens.close());
        step(steps, 10, "demo source", mc -> {
            NowPlayingSource.install(new DemoMusicSource());
            NowPlayingScreen.open();
        });
        step(steps, 30, "shot playing", mc -> shot(mc, "music-2-playing"));
        step(steps, 0, "pause", mc -> UxDevHarness.press(mc, InputConstants.KEY_SPACE));
        step(steps, 20, "shot paused", mc -> shot(mc, "music-3-paused"));
        step(steps, 0, "play", mc -> UxDevHarness.press(mc, InputConstants.KEY_SPACE));
        step(steps, 2, "next + repeat one + shuffle", mc -> {
            NowPlayingScreen screen = nowPlaying();
            if (screen != null) {
                screen.press("next");
                screen.press("repeat");
                screen.press("shuffle");
            }
        });
        step(steps, 0, "seek", mc -> UxDevHarness.press(mc, InputConstants.KEY_RIGHT));
        step(steps, 25, "shot next", mc -> {
            LOGGER.info("[UX harness] now playing {} at {}s", NowPlayingSource.get().rawTitle(), (int) NowPlayingSource.get().position());
            shot(mc, "music-4-next-repeat-shuffle");
        });
        step(steps, 0, "close", mc -> UxScreens.close());
        step(steps, 20, "shot mini", mc -> shot(mc, "music-5-pill-mini-player"));
        step(steps, 0, "music off", mc -> NowPlayingSource.install(null));
        step(steps, 10, "settle", mc -> {
        });
    }

    private static Ui6SpotlightScreen spotlightScreen() {
        return Ui6SpotlightScreen.current();
    }

    private static boolean settingFocused() {
        return UxDevHarness.root() instanceof ClickGuiScreen click && click.settingGroup != null && click.settingGroup.field20668 != null
                && click.settingGroup.field20668.isFocusing();
    }

    /**
     * The one search: the empty 1.16 bar, a module search with Tab, the Alt+Return menu, a settings search ("range")
     * whose Return opens the ClickGUI scrolled to the setting with a pulse, a long list (100+ rows), commands, and a
     * Left Alt tap through the keyboard handler.
     */
    private static void spotlight(List<UxDevHarness.Step> steps) {
        // the open, 8x slower so a frame mid-way can be caught (180 ms become 1.44 s)
        step(steps, 10, "open spotlight (slow motion)", mc -> {
            Ui6SpotlightScreen.devTimeScale = 8.0F;
            Ui6SpotlightScreen.open();
        });
        step(steps, 7, "shot opening", mc -> shot(mc, "spotlight-0-opening-mid"));
        step(steps, 30, "normal speed", mc -> Ui6SpotlightScreen.devTimeScale = 1.0F);
        step(steps, 4, "shot empty", mc -> {
            LOGGER.info("[UX harness] spotlight open: {} rows={} crosshair hidden: {}", spotlightScreen() != null,
                    spotlightScreen() == null ? -1 : spotlightScreen().rowCount(), Ui6SpotlightScreen.hidesCrosshair());
            shot(mc, "spotlight-1-empty-bar");
        });
        step(steps, 0, "type", mc -> UxDevHarness.type("kil"));
        step(steps, 20, "shot module search", mc -> {
            Ui6SpotlightScreen s = spotlightScreen();
            LOGGER.info("[UX harness] 'kil' -> {} results, first {}", s.visibleItems().size(), s.visibleItems().isEmpty() ? "-" : s.visibleItems().get(0).key);
            shot(mc, "spotlight-2-module-search");
        });
        // "Show N more", 8x slower: the rows after the group slide down while the new ones fade in
        step(steps, 0, "expand settings (slow motion)", mc -> {
            Ui6SpotlightScreen.devTimeScale = 8.0F;
            spotlightScreen().expandKind(PaletteItem.Kind.SETTING);
        });
        step(steps, 6, "shot expanding", mc -> shot(mc, "spotlight-2b-show-more-expanding"));
        step(steps, 30, "shot expanded", mc -> shot(mc, "spotlight-2c-show-more-expanded"));
        step(steps, 0, "normal speed, kil again", mc -> {
            Ui6SpotlightScreen.devTimeScale = 1.0F;
            spotlightScreen().setQuery("");
            spotlightScreen().setQuery("kil");
        });
        step(steps, 0, "down", mc -> UxDevHarness.press(mc, InputConstants.KEY_DOWN));
        step(steps, 2, "up", mc -> UxDevHarness.press(mc, InputConstants.KEY_UP));
        step(steps, 4, "tab", mc -> UxDevHarness.press(mc, InputConstants.KEY_TAB));
        step(steps, 12, "shot tab toggle", mc -> {
            Module m = UxDevHarness.module("KillAura");
            LOGGER.info("[UX harness] Tab toggled KillAura in place: enabled={} spotlight still open={}", m != null && m.isEnabled(), spotlightScreen() != null);
            shot(mc, "spotlight-3-tab-toggle");
        });
        step(steps, 0, "tab back", mc -> UxDevHarness.press(mc, InputConstants.KEY_TAB));
        step(steps, 4, "alt+return", mc -> spotlightScreen().openMore());
        step(steps, 14, "shot more", mc -> shot(mc, "spotlight-4-alt-return-menu"));
        step(steps, 0, "esc menu", mc -> UxDevHarness.press(mc, InputConstants.KEY_ESCAPE));
        step(steps, 4, "clear", mc -> spotlightScreen().setQuery(""));
        step(steps, 2, "type range", mc -> UxDevHarness.type("range"));
        step(steps, 20, "shot settings", mc -> {
            Ui6SpotlightScreen s = spotlightScreen();
            List<PaletteItem> items = s.visibleItems();
            LOGGER.info("[UX harness] 'range' -> {} results: {}", items.size(), items.stream().limit(8).map(i -> i.key).toList());
            boolean found = s.selectKey("setting:KillAura/Range") || (s.expandKind(PaletteItem.Kind.SETTING) && s.selectKey("setting:KillAura/Range"));
            LOGGER.info("[UX harness] KillAura Range selected: {} at {}", found, s.visibleItems().indexOf(s.selectedItem()));
            shot(mc, "spotlight-5-settings-range");
        });
        step(steps, 6, "return on KillAura Range", mc -> UxDevHarness.press(mc, InputConstants.KEY_RETURN));
        step(steps, 9, "shot clickgui pulse", mc -> {
            LOGGER.info("[UX harness] after Return: root={} focusing={}", UxDevHarness.root() == null ? null : UxDevHarness.root().getClass().getSimpleName(), settingFocused());
            shot(mc, "spotlight-6-clickgui-range-pulse");
        });
        step(steps, 5, "shot clickgui pulse 2", mc -> shot(mc, "spotlight-6b-clickgui-range-pulse"));
        step(steps, 30, "shot clickgui settled", mc -> shot(mc, "spotlight-6c-clickgui-range-settled"));
        step(steps, 0, "close clickgui", mc -> UxScreens.close());
        step(steps, 10, "reopen", mc -> Ui6SpotlightScreen.open());
        step(steps, 6, "long list", mc -> {
            Ui6SpotlightScreen s = spotlightScreen();
            long t0 = System.nanoTime();
            s.setQuery("e");
            long t1 = System.nanoTime();
            s.expandKind(PaletteItem.Kind.SETTING);
            s.expandKind(PaletteItem.Kind.MODULE);
            LOGGER.info("[UX harness] 'e': search {} ms, {} rows after expanding", String.format("%.2f", (t1 - t0) / 1e6), s.rowCount());
        });
        step(steps, 0, "wheel", mc -> spotlightScreen().mouseScrolled(0.0, 0.0, 0.0, -30.0));
        step(steps, 40, "shot long list", mc -> {
            LOGGER.info("[UX harness] long list fps {}", mc.getFps());
            shot(mc, "spotlight-7-long-list");
        });
        step(steps, 0, "commands", mc -> spotlightScreen().setQuery("."));
        step(steps, 15, "shot commands", mc -> shot(mc, "spotlight-8-commands"));
        step(steps, 0, "esc", mc -> UxDevHarness.press(mc, InputConstants.KEY_ESCAPE));
        // the dismiss fade is 180 ms; then the crosshair is back
        step(steps, 15, "shot closed", mc -> {
            LOGGER.info("[UX harness] after Esc: spotlight open {} crosshair hidden: {}", spotlightScreen() != null, Ui6SpotlightScreen.hidesCrosshair());
            shot(mc, "spotlight-9-closed-crosshair-back");
        });
        step(steps, 2, "tap left alt", mc -> {
            LOGGER.info("[UX harness] window focused: {} (a tap needs focus)", mc.isWindowActive());
            LOGGER.info("[UX harness] Spotlight key {}", com.mentalfrostbyte.Client.getInstance().moduleManager.getKeyManager().getKeybindFor(com.mentalfrostbyte.jello.gui.impl.jello.KeyManager.SPOTLIGHT_SCREEN));
            UxDevHarness.press(mc, InputConstants.KEY_LALT);
        });
        step(steps, 15, "check keybind", mc -> {
            boolean open = spotlightScreen() != null;
            LOGGER.info("[UX harness] a Left Alt tap opened the Spotlight: {} (query '{}')", open, open ? spotlightScreen().query() : "");
            if (open) {
                UxDevHarness.press(mc, InputConstants.KEY_ESCAPE);
            }
        });
        step(steps, 10, "settle", mc -> {
        });
    }

    private static void pill(List<UxDevHarness.Step> steps) {
        step(steps, 10, "popup", mc -> StatusPill.post(UxIcons.WAYPOINT, "Waypoint added", "Home  24  64  18"));
        step(steps, 6, "shot morphing", mc -> shot(mc, "pill-1-morph"));
        step(steps, 20, "shot popup", mc -> shot(mc, "pill-2-popup"));
        step(steps, 60, "toggle module", mc -> {
            Module m = UxDevHarness.module("Sprint");
            if (m == null) {
                m = UxDevHarness.module("AutoSprint");
            }
            if (m != null) {
                m.toggle();
            }
        });
        step(steps, 15, "shot module", mc -> shot(mc, "pill-3-module-toggle"));
        step(steps, 60, "totem", mc -> StatusPill.post(UxIcons.SHIELD, "Steve popped a totem", "2 pops", UxRender.ORANGE, 2600L));
        step(steps, 18, "shot totem", mc -> shot(mc, "pill-4-totem"));
        step(steps, 60, "goto", mc -> PaletteIndex.gotoWaypoint(UxDevHarness.waypoint(mc, "Village", 420, -260)));
        step(steps, 40, "shot path", mc -> shot(mc, "pill-5-path"));
        step(steps, 60, "shot path later", mc -> shot(mc, "pill-6-path-progress"));
        step(steps, 0, "stop", mc -> PathingService.get().stop());
        step(steps, 30, "goto near", mc -> {
            Waypoint near = Waypoint.create("Camp", mc.player.blockPosition().offset(10, 0, 6), mc.level.dimension(),
                    0xFF3B9BFD, "pin", Waypoint.Type.MANUAL);
            WaypointStore.current().add(near);
            GotoHandle handle = PathingService.get().goTo(near, GotoOptions.defaults(near.name()));
            LOGGER.info("[UX harness] goto near: accepted={} reason={} status={}", handle.accepted(), handle.failureReason(), PathingService.get().status());
        });
        step(steps, 20, "path started", mc -> LOGGER.info("[UX harness] status {}", PathingService.get().status()));
        until(steps, () -> !PathingService.get().status().isActive(), "wait arrive", mc ->
                LOGGER.info("[UX harness] arrived? status {}", PathingService.get().status()));
        step(steps, 8, "shot arrived", mc -> shot(mc, "pill-7-arrived"));
        step(steps, 100, "music", mc -> NowPlayingSource.install(new DemoMusicSource()));
        step(steps, 30, "shot music", mc -> shot(mc, "pill-8-music"));
        step(steps, 0, "music off", mc -> NowPlayingSource.install(null));
        step(steps, 30, "hud editor", mc -> UxScreens.openByName(UxScreens.HUD_EDITOR));
        step(steps, 25, "shot editor", mc -> shot(mc, "pill-9-hud-editor"));
        step(steps, 0, "close", mc -> UxScreens.close());
        step(steps, 10, "settle", mc -> {
        });
    }
}
