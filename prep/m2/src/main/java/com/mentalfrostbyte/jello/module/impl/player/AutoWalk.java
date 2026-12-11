package com.mentalfrostbyte.jello.module.impl.player;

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

/**
 * Port of upstream {@code player/AutoWalk} plus a "Smart" mode (Meteor parity, 07 §B.3): instead of holding the
 * forward key, it asks {@link PathingService} to walk far along the yaw the player faced when it started, so it
 * steers around obstacles and holes. Without a pathing backend Smart falls back to Simple with one notification.
 */
public class AutoWalk extends Module {
    /** How far ahead the Smart goal is placed; clamped to the world border. */
    private static final int SMART_DISTANCE = 100_000;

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

        if (this.handle == null || this.handle.state().isTerminal()) {
            this.startSmart();
        }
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
            this.fallBack("Pathing is not available, walking straight");
            return;
        }

        float yaw = mc.player.getYRot() * Mth.DEG_TO_RAD;
        double x = mc.player.getX() - Mth.sin(yaw) * SMART_DISTANCE;
        double z = mc.player.getZ() + Mth.cos(yaw) * SMART_DISTANCE;
        WorldBorder border = mc.level.getWorldBorder();
        x = Mth.clamp(x, border.getMinX() + 1, border.getMaxX() - 1);
        z = Mth.clamp(z, border.getMinZ() + 1, border.getMaxZ() - 1);

        boolean walkOnly = !this.getBooleanValueFromSettingName("Break blocks");
        GotoOptions options = new GotoOptions(GotoOptions.Precision.XZ, 0, walkOnly, false);
        this.handle = pathing.goTo(BlockPos.containing(x, mc.player.getY(), z), mc.level.dimension(), options);
        this.handle.completion().thenAccept(state -> {
            if (state == PathStatus.State.FAILED) {
                mc.execute(() -> this.fallBack(this.handle != null ? this.handle.failureReason() : null));
            }
        });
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
            Client.getInstance().notificationManager.send("AutoWalk", reason != null ? reason : "Smart walk failed, walking straight");
        }
    }
}
