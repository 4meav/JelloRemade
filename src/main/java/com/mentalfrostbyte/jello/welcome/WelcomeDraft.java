package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Compass;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.module.impl.render.jello.Waypoints;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkConfig;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;

/**
 * The tour's choices. They are read from the real settings, changed on the board and written back by {@link #apply} when
 * the player presses Done. Only the look is previewed live, and {@link #skip} puts it back.
 */
final class WelcomeDraft {
    private static final String PARTY_PANEL = "network.party";

    private final JelloUi.Style startStyle = JelloUi.style();
    private final boolean startTinted = JelloUi.isGlassTinted();
    /** True when no replay settings were ever saved: the player has not chosen about recording yet. */
    private final boolean replayUnset = !Files.exists(StudioPaths.settings());

    boolean miniMap;
    boolean compass;
    boolean markers;
    boolean party;
    boolean pill;

    boolean appearOffline;
    boolean showServer;
    boolean sharePosition;
    boolean cosmetics;
    /** Already in Jello Network before the tour. */
    boolean joined;
    /** The player pressed Join, or had joined before. */
    boolean join;

    boolean buffer;
    int bufferSeconds;
    String quality;
    InputConstants.@Nullable Key saveKey;

    private WelcomeDraft() {
    }

    /**
     * @param firstRun the tour opened by itself, so replay starts off unless it was chosen before
     * @param fresh    a new install, so the HUD pieces start on; else they are shown as they are
     */
    static WelcomeDraft read(boolean firstRun, boolean fresh) {
        WelcomeDraft draft = new WelcomeDraft();
        draft.readHud(firstRun && fresh);
        StudioPrefs prefs = StudioPrefs.get();

        NetworkConfig config = new NetworkConfig();
        config.refresh();
        NetworkConfig.Account account = config.account(Minecraft.getInstance().getUser().getProfileId());
        draft.joined = account.joined();
        draft.join = account.joined();
        draft.appearOffline = account.appearOffline();
        draft.showServer = account.showServer();
        draft.sharePosition = account.sharePosition();
        draft.cosmetics = account.showCosmetics();

        draft.buffer = !(firstRun && draft.replayUnset) && prefs.buffer;
        draft.bufferSeconds = prefs.bufferSeconds;
        draft.quality = prefs.quality;
        return draft;
    }

    /** The HUD pieces as they are now, or all on. */
    void readHud(boolean allOn) {
        this.miniMap = allOn || enabled(MiniMap.class);
        this.compass = allOn || enabled(Compass.class);
        this.markers = allOn || enabled(Waypoints.class) || enabled(Beacons.class);
        SigmaHudElement panel = HudRegistry.get(PARTY_PANEL);
        this.party = panel == null || HudLayoutStore.get(panel).shown();
        this.pill = StudioPrefs.get().showPill;
    }

    /** Writes every choice to the setting it stands for. */
    void apply() {
        set(MiniMap.class, this.miniMap);
        set(Compass.class, this.compass);
        if (this.markers != (enabled(Waypoints.class) || enabled(Beacons.class))) {
            set(Waypoints.class, this.markers);
            if (!this.markers) {
                set(Beacons.class, false);
            }
        }

        SigmaHudElement panel = HudRegistry.get(PARTY_PANEL);
        if (panel != null && HudLayoutStore.get(panel).shown() != this.party) {
            HudLayoutStore.set(panel.id(), HudLayoutStore.get(panel).withShown(this.party));
            HudLayoutStore.save();
        }

        // A step the tour skipped (Orbit or Studio turned off) changes nothing.
        if (BuiltInFeature.ORBIT.isEnabled()) {
            this.saveNetwork();
        }
        if (BuiltInFeature.STUDIO.isEnabled()) {
            this.saveReplay(this.buffer);
        }
        Client.getInstance().saveClientData();
    }

    /** Whether the replay buffer runs if the first run is skipped. */
    boolean recordsAfterSkip() {
        return !this.replayUnset && StudioPrefs.get().buffer;
    }

    /**
     * Leaves everything as it was. On the first run nothing is recorded unless the player had already chosen to: Studio's
     * buffer is on by default.
     */
    void skip(boolean firstRun) {
        if (JelloUi.style() != this.startStyle) {
            JelloUi.setStyle(this.startStyle);
        }

        if (JelloUi.isGlassTinted() != this.startTinted) {
            JelloUi.setGlassTinted(this.startTinted);
        }

        if (firstRun && this.replayUnset) {
            StudioPrefs prefs = StudioPrefs.get();
            prefs.buffer = false;
            prefs.save();
            InstantReplay.clear();
        }
    }

    private void saveNetwork() {
        if (!this.join) {
            return; // nothing is written, so nothing is ever sent
        }

        NetworkConfig.Account choices = new NetworkConfig.Account(true, this.appearOffline, this.showServer,
                this.sharePosition, this.cosmetics, false);
        NetworkClient.get().join(choices);
    }

    private void saveReplay(boolean on) {
        StudioPrefs prefs = StudioPrefs.get();
        prefs.buffer = on;
        prefs.bufferSeconds = this.bufferSeconds;
        prefs.quality = this.quality;
        prefs.resolution = "720p".equals(this.quality) ? "720p" : "1080p";
        prefs.showPill = this.pill;
        prefs.save();
        if (!on) {
            InstantReplay.clear();
        }

        if (this.saveKey != null) {
            StudioEntry.setSaveKey(this.saveKey);
        }
    }

    private static <T extends Module> boolean enabled(Class<T> type) {
        T module = Client.getInstance().getModule(type);
        return module != null && module.isEnabled();
    }

    /** Switches a module without the toggle sound: several change at once. */
    private static <T extends Module> void set(Class<T> type, boolean on) {
        T module = Client.getInstance().getModule(type);
        if (module != null && module.isEnabled() != on) {
            module.setState(on);
        }
    }
}
