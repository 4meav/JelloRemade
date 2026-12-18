package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Port of upstream {@code misc/DebugSpeed}: on each tick on the ground, prints that tick's horizontal distance as a
 * multiple of vanilla sprint-walking (0.280616) or sprint-jumping (0.312948). Upstream divided by an air-tick counter
 * that never counted ({@code x = x++}, always 1), which is right for a one-tick distance; it is left out here.
 */
public class DebugSpeed extends Module {
    private Vec3 lastPosition;

    public DebugSpeed() {
        super(ModuleCategory.MISC, "DebugSpeed", "");
    }

    @Override
    public void onEnable() {
        this.lastPosition = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        Vec3 position = new Vec3(mc.player.getX(), 0.0, mc.player.getZ());
        if (mc.player.onGround() && this.lastPosition != null) {
            double speed = position.distanceTo(this.lastPosition) * GameTimer.getSpeed();
            boolean walking = Client.getInstance().playerTracker.getGroundTicks() > 1
                    && ((LivingEntityAccessor) mc.player).sigma$getNoJumpDelay() == 0;
            float ratio = new BigDecimal(speed / (walking ? 0.280616 : 0.312948)).setScale(4, RoundingMode.DOWN).floatValue();
            if (ratio > 9.0E-4) {
                StringBuilder text = new StringBuilder(Float.toString(ratio));
                while (text.length() < 6) {
                    text.append('0');
                }

                MinecraftUtil.addChatMessage(Client.getInstance().commandManager.getPrefix() + (walking
                        ? JelloText.t("modtext.debugspeed.walking", "({0}x faster walking)  Speed: {1}", text, speed)
                        : JelloText.t("modtext.debugspeed.jumping", "({0}x faster jumping)  Speed: {1}", text, speed)));
            }
        }

        this.lastPosition = position;
    }
}
