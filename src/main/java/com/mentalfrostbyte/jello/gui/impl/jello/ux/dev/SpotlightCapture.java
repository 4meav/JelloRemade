package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.AltTap;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.SpotlightScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayFile;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6.Ui6SpotlightScreen;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Collectors;

/** TODO(release-remove): the capture runner's {@code spotlight ...} commands. Mock names only. */
public final class SpotlightCapture {
    private static final Logger LOGGER = LogUtils.getLogger();

    private SpotlightCapture() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        Ui6SpotlightScreen screen = Ui6SpotlightScreen.current();
        switch (a[0]) {
            case "seed" -> seed(mc);
            case "studio-seed" -> seedStudio();
            case "query" -> {
                if (screen != null) {
                    screen.setQuery(rest);
                } else if (SigmaScreenHost.current() != null && SigmaScreenHost.current().getRoot() instanceof SpotlightScreen old) {
                    old.setQuery(rest);
                }
            }
            case "menu" -> {
                if (screen != null) {
                    screen.openMore();
                } else if (SigmaScreenHost.current() != null && SigmaScreenHost.current().getRoot() instanceof SpotlightScreen old) {
                    old.openMore();
                }
            }
            case "button" -> require(screen).focusButton(Integer.parseInt(rest));
            case "select" -> {
                if (!require(screen).selectKey(rest)) {
                    LOGGER.warn("[capture] spotlight: no result starts with {}", rest);
                }
            }
            case "expand" -> require(screen).expandKind(PaletteItem.Kind.valueOf(rest));
            // the screen this one replaced, for the side by side
            case "old" -> SigmaScreenHost.open(new SpotlightScreen());
            case "close" -> mc.gui.setScreen(null);
            case "tap" -> {
                alt(mc, 1);
                alt(mc, 0);
            }
            case "alt-down" -> alt(mc, 1);
            case "alt-up" -> alt(mc, 0);
            // another key or a mouse button while Alt is down, and a lost focus: none of these is a tap
            case "other-key" -> {
                key(mc, InputConstants.KEY_F12, 1);
                key(mc, InputConstants.KEY_F12, 0);
            }
            case "click-mouse" -> AltTap.cancel();
            case "blur" -> focus(mc, false);
            case "unbind" -> Client.getInstance().moduleManager.getKeyManager().unbind(KeyManager.SPOTLIGHT_SCREEN);
            // the call the Keybind Manager makes, and any key through the keyboard handler (SDL scancode)
            case "rebind" -> Client.getInstance().moduleManager.getKeyManager().bindScreen(rest, KeyManager.SPOTLIGHT_SCREEN);
            case "press" -> {
                key(mc, Integer.parseInt(rest), 1);
                key(mc, Integer.parseInt(rest), 0);
            }
            case "log" -> log(mc, rest);
            default -> throw new UnsupportedOperationException("spotlight " + a[0]);
        }
    }

    private static Ui6SpotlightScreen require(Ui6SpotlightScreen screen) {
        if (screen == null) {
            throw new IllegalStateException("the Spotlight is not open");
        }

        return screen;
    }

    private static void log(Minecraft mc, String what) {
        Ui6SpotlightScreen screen = Ui6SpotlightScreen.current();
        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        LOGGER.info("[capture] spotlight {}: screen={} bind={} focused={}", what,
                mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(),
                keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), mc.isWindowActive());
        if (screen != null) {
            LOGGER.info("[capture] spotlight {}: query='{}' rows={} results={}", what, screen.query(), screen.rowCount(),
                    screen.visibleItems().stream().limit(24).map(item -> item.key).collect(Collectors.joining(", ")));
        }
    }

    /** Left Alt through vanilla's keyboard handler, so the input mixin and the tap detector see it. */
    private static void alt(Minecraft mc, int action) {
        // a run in the background has no focus, and a tap needs it; a press starts focused
        if (action == 1) {
            focus(mc, true);
        }

        key(mc, InputConstants.KEY_LALT, action);
    }

    private static void key(Minecraft mc, int code, int action) {
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, new KeyEvent(code, 0, 0, false));
    }

    private static void focus(Minecraft mc, boolean value) {
        try {
            Field focused = Window.class.getDeclaredField("focused");
            focused.setAccessible(true);
            focused.setBoolean(mc.getWindow(), value);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[capture] spotlight: cannot set the window focus", e);
        }
    }

    private static void seed(Minecraft mc) {
        BlockPos here = mc.player.blockPosition();
        Waypoint home = place(mc, "Home", here.offset(28, 0, -38), Level.OVERWORLD, 0xFF3D99F6);
        place(mc, "Village market", here.offset(-190, 0, 120), Level.OVERWORLD, 0xFF34C759);
        place(mc, "Pinegrove spawn", here.offset(640, 0, -310), Level.OVERWORLD, 0xFFF5A623);
        place(mc, "Nether hub", new BlockPos(12, 70, -4), Level.NETHER, 0xFFE5534B);

        ServerList list = new ServerList(mc);
        list.load();
        if (list.size() == 0) {
            list.add(new ServerData("Pinegrove SMP", "play.pinegrove.example", ServerData.Type.OTHER), false);
            list.add(new ServerData("Bluecove Survival", "mc.bluecove.example", ServerData.Type.OTHER), false);
            list.add(new ServerData("Skyfall Creative", "skyfall.example", ServerData.Type.OTHER), false);
            list.save();
        }

        long now = System.currentTimeMillis();
        UxStore.setServerPing("play.pinegrove.example", new UxStore.ServerPing(38, 14, 100, "1.21", now));
        UxStore.setServerPing("mc.bluecove.example", new UxStore.ServerPing(52, 7, 60, "1.21", now));
        UxStore.setServerPing("skyfall.example", new UxStore.ServerPing(-1, 0, 0, "", now));

        pin("waypoint:" + home.id());
        pin("friend:Mira_Fox");
        pin("server:play.pinegrove.example");
        UxStore.addRecent("action:open:hud");
        UxStore.addRecent("server:mc.bluecove.example");
    }

    /** A few library entries made from the replay the scenario just saved. */
    private static void seedStudio() {
        Library.Item newest = Library.scan().stream()
                .filter(item -> item.kind == Library.Kind.REPLAY && !item.broken && !item.recording)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("spotlight studio-seed: no saved replay"));
        try {
            Path second = StudioPaths.clips().resolve("fortress" + ReplayFile.EXTENSION);
            Files.copy(newest.file, second, StandardCopyOption.REPLACE_EXISTING);
            copyPoster(newest, Library.idOf(second));
            Library.describeExport(Library.idOf(second), "Replay clip - Nether fortress", "Bluecove Survival",
                    newest.durationMs, 0, 0, 0, "", List.of());

            StudioProject project = StudioProject.fromReplay(newest.file);
            if (project != null) {
                project.name = "Spring tour (replay edit)";
                project.save();
            }

            Path video = StudioPaths.exports().resolve("spring-tour-replay-1080p60.mp4");
            Files.createDirectories(video.getParent());
            Files.write(video, new byte[2048]); // only listed, never played
            copyPoster(newest, Library.idOf(video));
            Library.describeExport(Library.idOf(video), "spring-tour-replay-1080p60.mp4", "Pinegrove SMP",
                    newest.durationMs, 1920, 1080, 60, "", List.of());
        } catch (IOException e) {
            throw new IllegalStateException("spotlight studio-seed", e);
        }
    }

    private static void copyPoster(Library.Item from, String id) throws IOException {
        if (Files.isRegularFile(from.poster())) {
            Files.copy(from.poster(), Library.posterFor(id), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void pin(String key) {
        if (!UxStore.isPinned(key)) {
            UxStore.togglePin(key);
        }
    }

    private static Waypoint place(Minecraft mc, String name, BlockPos pos, ResourceKey<Level> dimension, int color) {
        for (Waypoint waypoint : WaypointStore.current().all()) {
            if (waypoint.name().equals(name)) {
                return waypoint;
            }
        }

        Waypoint waypoint = Waypoint.create(name, pos, dimension, color, "pin", Waypoint.Type.MANUAL);
        WaypointStore.current().add(waypoint);
        return waypoint;
    }
}
