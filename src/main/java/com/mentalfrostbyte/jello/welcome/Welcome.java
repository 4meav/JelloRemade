package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DevRuns;
import com.mentalfrostbyte.jello.network.NetworkClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.jspecify.annotations.Nullable;

/**
 * Where the welcome tour is opened from: by itself over the main menu on the first start of Jello 6 (a new install or an
 * update from 5.1), and again from Jello settings, About. Finishing or skipping it counts as seen; a game closed halfway
 * shows it again.
 */
public final class Welcome {
    private static final String FRESH = "fresh";
    private static final String UPDATE = "update";
    /** Ticks the main menu has been up before the tour covers it. */
    private static final int SETTLE_TICKS = 10;

    private static boolean opened;
    private static int settled;
    /** TODO(release-remove): a capture asked for the real first start, which automated runs otherwise skip. */
    static boolean underCapture;

    private Welcome() {
    }

    /**
     * Called every client tick, from before a mode is picked: whether this is a new install is decided on the first start
     * and kept, since a config with modules in it exists soon after, whatever this was.
     */
    public static void noteInstall() {
        if (!skipped() && Client.getInstance().guiManager != null && UxStore.welcomeInstall() == null) {
            UxStore.setWelcomeInstall(newInstall() ? FRESH : UPDATE);
        }
    }

    /** Called every client tick in Jello mode. */
    public static void tick(Minecraft mc) {
        if (opened || skipped() || UxStore.welcomeSeen()) {
            return;
        }

        if (mc.gui.overlay() != null || !mainMenu(mc.gui.screen())) {
            settled = 0;
            return;
        }

        if (++settled >= SETTLE_TICKS) {
            opened = true;
            openFirstRun(mc);
        }
    }

    /** Harness runs wait for screens of their own. */
    private static boolean skipped() {
        return DevRuns.automated() && !underCapture;
    }

    /** The tour again: it shows the settings as they are, and skipping it changes nothing. */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        boolean fresh = FRESH.equals(UxStore.welcomeInstall());
        mc.gui.setScreen(new WelcomeScreen(new WelcomeScreen.Facts(mc.getUser().getName(), NetworkClient.canSignIn(),
                false, fresh, null, null, null), mc.gui.screen()));
    }

    private static void openFirstRun(Minecraft mc) {
        boolean fresh = !UPDATE.equals(UxStore.welcomeInstall());
        SetupImport.Found older = fresh ? offer(SetupImport.find()) : null;
        SetupImport.Found kept = fresh ? null : offer(SetupImport.current());
        mc.gui.setScreen(new WelcomeScreen(new WelcomeScreen.Facts(mc.getUser().getName(), NetworkClient.canSignIn(),
                true, fresh, older, kept, null), mc.gui.screen()));
    }

    /** A setup with nothing in it is not worth a step. */
    private static SetupImport.@Nullable Found offer(SetupImport.@Nullable Found found) {
        return found == null || found.items().isEmpty() ? null : found;
    }

    private static boolean newInstall() {
        Client client = Client.getInstance();
        return client.freshConfig || !client.config.has("profile") && !client.config.has("keybinds")
                && !client.config.has("mods");
    }

    private static boolean mainMenu(@Nullable Screen screen) {
        return screen instanceof TitleScreen
                || screen instanceof SigmaScreenHost host && host.getRoot() instanceof MainMenuScreen;
    }
}
