package com.mentalfrostbyte.jello.changelog;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DevRuns;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Arrays;

/**
 * When the changelog opens by itself: once, over the main menu, on the first start of a version newer than the last one
 * whose changelog was seen ({@code changelogSeen} in {@code sigma5/ux.json}). The welcome tour goes first when it is due;
 * the changelog waits until the tour has closed and the main menu is back. A new install shows the tour only: it counts
 * the running version's changelog as seen. It also opens again from the main menu's Changelog button, from Jello settings,
 * About, and on a start with {@link #FLAG} (the launcher's "See what's new").
 */
public final class Changelog {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** A game argument: open the changelog on the main menu once in this run. */
    public static final String FLAG = "--jello-show-whats-new";
    private static final String FRESH = "fresh";
    /** Ticks the main menu has been up before the changelog covers it. */
    private static final int SETTLE_TICKS = 10;

    private static boolean done;
    private static int settled;
    private static @Nullable Boolean flag;
    /** TODO(release-remove): a capture asked for the real trigger, which automated runs otherwise skip. */
    static boolean underCapture;
    /** TODO(release-remove): a capture stands in for the launch flag. */
    static boolean flagUnderCapture;

    private Changelog() {
    }

    /** Called every client tick in Jello mode, after the welcome tour's tick. */
    public static void tick(Minecraft mc) {
        if (done || DevRuns.automated() && !underCapture) {
            return;
        }

        boolean asked = launchFlag();
        if (!asked && !due()) {
            if (!UxStore.welcomeSeen()) {
                return; // the tour decides first whether this is a new install
            }

            done = true;
            return;
        }

        // Queued behind the welcome tour: wait for it to be seen and closed, then for the main menu to settle.
        if (!UxStore.welcomeSeen() || mc.gui.overlay() != null || !mainMenu(mc.gui.screen())) {
            settled = 0;
            return;
        }

        if (!asked && FRESH.equals(UxStore.welcomeInstall()) && UxStore.changelogSeen() == null) {
            // A new install had the tour; this version's changelog has nothing new for it.
            markSeen();
            done = true;
            return;
        }

        if (++settled >= SETTLE_TICKS) {
            done = true;
            LOGGER.info("Changelog: opening by itself ({})", asked ? "launch flag" : "new version");
            open();
        }
    }

    /** The running version is newer than the last one whose changelog was seen, or none was. */
    public static boolean due() {
        String seen = UxStore.changelogSeen();
        return seen == null || newer(Client.FULL_VERSION, seen);
    }

    /** The main menu's Changelog button carries a New dot until this version's changelog has been opened. */
    public static boolean unseen() {
        return due() && !(FRESH.equals(UxStore.welcomeInstall()) && UxStore.changelogSeen() == null);
    }

    public static void markSeen() {
        UxStore.setChangelogSeen(Client.FULL_VERSION);
    }

    /** Opens the changelog over whatever is on screen; leaving it goes back there. */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new ChangelogScreen(mc.gui.screen()));
    }

    /** {@link #FLAG} among the game's arguments, or the {@code jello.showWhatsNew} system property. */
    private static boolean launchFlag() {
        if (flagUnderCapture) {
            return true;
        }

        if (flag == null) {
            boolean found = Boolean.getBoolean("jello.showWhatsNew");
            try {
                found |= Arrays.asList(FabricLoader.getInstance().getLaunchArguments(true)).contains(FLAG);
            } catch (RuntimeException e) {
                LOGGER.warn("Changelog: could not read the launch arguments", e);
            }

            flag = found;
        }

        return flag;
    }

    /** Dotted versions compared number by number ("6.0.10" is newer than "6.0.9"); a beta suffix counts as older. */
    static boolean newer(String a, String b) {
        int[] x = parts(a);
        int[] y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) {
                return p > q;
            }
        }

        return false;
    }

    private static int[] parts(String version) {
        String[] words = version.split("b", 2)[0].split("[^0-9]+");
        int[] out = new int[words.length];
        for (int i = 0; i < words.length; i++) {
            try {
                out[i] = words[i].isEmpty() ? 0 : Integer.parseInt(words[i]);
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }

        return out;
    }

    private static boolean mainMenu(@Nullable Screen screen) {
        return screen instanceof TitleScreen
                || screen instanceof SigmaScreenHost host && host.getRoot() instanceof MainMenuScreen;
    }

    /** TODO(release-remove): captures start over from a state they set. */
    static void resetForCapture() {
        done = false;
        settled = 0;
    }
}
