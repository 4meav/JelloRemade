package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Locale;

/**
 * Which mode Jello starts in (lane b5-splash).
 * <ul>
 *   <li>"Remember my choice" on the mode-select screen keeps the mode in {@link UxStore} (off by default): the next start
 *   goes straight to that mode, with "Starting Jello Legit" under the loading bar.</li>
 *   <li>Holding Ctrl while Jello loads skips the remembered mode for that start: the screen shows again.</li>
 *   <li>The launcher's {@code -Djello.mode=jello|legit|noaddons} preselects (focuses) that mode's card; the screen still
 *   shows unless a mode is remembered.</li>
 * </ul>
 * The ways back to the screen once a mode is remembered: Switch on the main menu, Ctrl while loading, and the No Addons
 * label on the vanilla title screen.
 */
public final class ModeStart {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The launcher's preselect. */
    public static final String PROPERTY = "jello.mode";

    private static volatile boolean ctrlSeen;
    private static boolean tickRegistered;
    /** The mode the mode-select screen is starting now (its splash); null otherwise. */
    private static @Nullable ClientMode starting;
    private static boolean startingRemembered;

    private ModeStart() {
    }

    /** Watches for Ctrl while the game loads, until a mode is picked. Called once at start-up ({@code GuiManager}). */
    public static void init() {
        if (tickRegistered) {
            return;
        }
        tickRegistered = true;
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> sampleCtrl());
    }

    /** Notes Ctrl held before the first mode is picked (the loading screen calls it every frame too). */
    public static void sampleCtrl() {
        if (!ctrlSeen && undecided() && ctrlDown()) {
            ctrlSeen = true;
            if (remembered() != null) {
                LOGGER.info("Ctrl is held: the mode-select screen shows instead of the remembered mode");
            }
        }
    }

    private static boolean undecided() {
        Client client = Client.getInstance();
        return client == null || client.clientMode == ClientMode.INDETERMINATE;
    }

    private static boolean ctrlDown() {
        try {
            return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
        } catch (RuntimeException | LinkageError e) {
            return false; // no window yet
        }
    }

    /** The mode to start without showing the screen, or null to show it. Asked when the title screen first opens. */
    public static @Nullable ClientMode rememberedStart() {
        sampleCtrl();
        return decide(remembered(), ctrlSeen);
    }

    /** A remembered mode starts unless Ctrl was held. */
    static @Nullable ClientMode decide(@Nullable ClientMode remembered, boolean ctrlHeld) {
        return ctrlHeld ? null : remembered;
    }

    /** The mode "Remember my choice" kept, or null. */
    public static @Nullable ClientMode remembered() {
        return parse(UxStore.rememberedMode());
    }

    /** Keeps {@code mode} for the next starts, or forgets the kept one; either way it is the last used. */
    public static void remember(ClientMode mode, boolean remember) {
        UxStore.setRememberedMode(remember ? mode.name() : null);
        UxStore.setLastMode(mode.name());
    }

    /** The mode picked last time on the screen (its card shows "Last used"), or null before the first pick. */
    public static @Nullable ClientMode lastUsed() {
        return parse(UxStore.lastMode());
    }

    /** The launcher's {@code -Djello.mode}, or null when it set none (or one this client does not know). */
    public static @Nullable ClientMode launcherMode() {
        return parse(System.getProperty(PROPERTY));
    }

    /**
     * A mode by its launcher or saved name: {@code jello}, {@code legit} (or {@code jello-legit}), {@code noaddons} (or
     * {@code no-addons}), in any case; null for anything else, Classic and the undecided state included.
     */
    static @Nullable ClientMode parse(@Nullable String name) {
        if (name == null) {
            return null;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT).replace("_", "-")) {
            case "jello" -> ClientMode.JELLO;
            case "legit", "jello-legit", "jellolegit" -> ClientMode.LEGIT;
            case "noaddons", "no-addons" -> ClientMode.NOADDONS;
            default -> null;
        };
    }

    /**
     * The card the screen focuses when it first shows at start-up: the launcher's mode, else the remembered one Ctrl
     * skipped. Null focuses none.
     */
    public static @Nullable ClientMode preselect() {
        ClientMode launcher = launcherMode();
        if (launcher != null) {
            return launcher;
        }
        return ctrlSeen ? remembered() : null;
    }

    // ---- the splash lines ----------------------------------------------------------------------------------------

    /** The mode-select screen is starting {@code mode} (its splash shows "Starting ..."); null when it is done. */
    static void setStarting(@Nullable ClientMode mode, boolean remembered) {
        starting = mode;
        startingRemembered = remembered;
    }

    /**
     * The mode whose start the splash announces: the one being started from the screen, or while the game loads the
     * remembered one that will start without asking. Null when there is none.
     */
    public static @Nullable ClientMode startingMode() {
        if (starting != null) {
            return starting;
        }
        return undecided() && !ctrlSeen ? remembered() : null;
    }

    private static boolean announcedAsRemembered() {
        return starting != null ? startingRemembered : true;
    }

    /** The mode's name as the player knows it. */
    public static String displayName(ClientMode mode) {
        return switch (mode) {
            case JELLO -> JelloText.t("mode.jello", "Jello");
            case LEGIT -> JelloText.t("mode.legit", "Jello Legit");
            case NOADDONS -> JelloText.t("mode.noaddons", "No Addons");
            default -> mode.name();
        };
    }

    /**
     * Under the splash bar: "Starting Jello Legit", and for a remembered mode how to choose again. Returns the height
     * drawn (0 when there is nothing to announce).
     */
    public static float drawStartingLines(float centerX, float y, float opacity) {
        ClientMode mode = startingMode();
        if (mode == null || opacity <= 0.0F) {
            return 0.0F;
        }
        String head = JelloText.t("splash.starting", "Starting {0}", displayName(mode));
        String sub = announcedAsRemembered()
                ? JelloText.t("splash.remembered", "Remembered. Hold Ctrl while Jello loads to choose again.") : null;
        int white = 0xFFFEFEFE;
        GuiUx.draw(c -> {
            c.text(HudLook.text(), head, centerX, y, 20.0F, GuiUx.alpha(white, 0.95F * opacity), Ui6Canvas.Align.CENTER);
            if (sub != null) {
                c.text(HudLook.text(), sub, centerX, y + 30.0F, 16.0F, GuiUx.alpha(white, 0.62F * opacity), Ui6Canvas.Align.CENTER);
            }
        });
        return sub != null ? 56.0F : 28.0F;
    }
}
