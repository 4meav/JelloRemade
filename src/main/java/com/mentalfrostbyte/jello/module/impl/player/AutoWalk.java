package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.border.WorldBorder;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Port of upstream {@code player/AutoWalk} plus a "Smart" mode (Meteor parity, 07 §B.3): instead of holding the
 * forward key, it asks {@link PathingService} to walk far along the yaw the player faced when it started, so it
 * steers around obstacles and holes. Without a pathing backend Smart falls back to Simple with one notification.
 */
public class AutoWalk extends Module {
    /** How far ahead the Smart goal is placed; clamped to the world border. */
    private static final int SMART_DISTANCE = 100_000;
    /** Goto label; {@link PathStatus#goal()} carries it, which tells AutoWalk's goto from the user's. */
    private static final String LABEL = "AutoWalk";

    private final ModeSetting mode;
    private GotoHandle handle;
    private boolean smartFallback;

    public AutoWalk() {
        super(ModuleCategory.PLAYER, "AutoWalk", "Automatically walks forward");
        this.registerSetting(this.mode = new ModeSetting("Mode", "Simple holds forward, Smart paths around obstacles", 0, "Simple", "Smart"));
        this.registerSetting(new BooleanSetting("Break blocks", "Smart: allow breaking and placing blocks on the way", false)
                .setHidden(() -> !this.isSmart()));
        this.mode.addObserver(setting -> {
            if (this.isEnabled()) {
                this.stopSmart();
                this.smartFallback = false;
            }
        });
    }

    @Override
    public void onEnable() {
        this.smartFallback = false;
    }

    @Override
    public void onDisable() {
        this.stopSmart();
        MovementKeys.release(mc.options.keyUp);
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        if (!this.isSmart() || this.smartFallback) {
            MovementKeys.setDown(mc.options.keyUp, true);
            return;
        }

        PathStatus status = PathingService.get().status();
        boolean ours = LABEL.equals(status.goal());
        if (this.handle != null && ours && status.state() == PathStatus.State.FAILED) {
            this.fallBack(status.message());
        } else if (this.handle != null && ours && status.state() == PathStatus.State.GUIDING) {
            // Guide mode only points the way; it does not walk.
            this.fallBack(JelloText.t("modtext.autowalk.noPathing", "Pathing is not available, walking straight"));
        } else if (!status.isActive()) {
            // Arrived, cancelled from the Hub, or never started: plan the next stretch.
            this.startSmart();
        }
        // Another goto (the user's Goto screen) owns the pathing: wait for it to end.
    }

    /** A dimension change or rejoin invalidates the goal; the next tick plans a new one. */
    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.stopSmart();
    }

    private boolean isSmart() {
        return "Smart".equals(this.mode.getCurrentValue());
    }

    private void startSmart() {
        PathingService pathing = PathingService.get();
        if (!pathing.isAvailable()) {
            this.fallBack(JelloText.t("modtext.autowalk.noPathing", "Pathing is not available, walking straight"));
            return;
        }

        float yaw = mc.player.getYRot() * Mth.DEG_TO_RAD;
        double x = mc.player.getX() - Mth.sin(yaw) * SMART_DISTANCE;
        double z = mc.player.getZ() + Mth.cos(yaw) * SMART_DISTANCE;
        WorldBorder border = mc.level.getWorldBorder();
        x = MthCompat.clamp(x, border.getMinX() + 1, border.getMaxX() - 1);
        z = MthCompat.clamp(z, border.getMinZ() + 1, border.getMaxZ() - 1);

        boolean walkOnly = !this.getBooleanValueFromSettingName("Break blocks");
        GotoOptions options = new GotoOptions(GotoOptions.Precision.XZ_ONLY, 0, walkOnly, false, LABEL);
        this.handle = pathing.goTo(BlockPos.containing(x, mc.player.getY(), z), mc.level.dimension(), options);
        if (!this.handle.accepted()) {
            this.fallBack(this.handle.failureReason());
        }
    }

    private void stopSmart() {
        if (this.handle != null) {
            this.handle.cancel();
            this.handle = null;
        }
    }

    private void fallBack(String reason) {
        if (!this.isEnabled() || this.smartFallback) {
            return;
        }

        this.smartFallback = true;
        this.handle = null;
        if (Client.getInstance().notificationManager != null) {
            Client.getInstance().notificationManager.send("AutoWalk", reason != null ? reason : JelloText.t("modtext.autowalk.smartFailed", "Smart walk failed, walking straight"));
        }
    }
}
