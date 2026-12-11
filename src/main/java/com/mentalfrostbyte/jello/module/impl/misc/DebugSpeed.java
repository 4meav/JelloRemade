package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Port of upstream {@code misc/DebugSpeed}: on each landing, prints the horizontal speed since the last landing as a
 * multiple of vanilla sprint-walking (0.280616) or sprint-jumping (0.312948). Upstream's air-tick counter never
 * counted ({@code x = x++}), so the speed was per hop, not per tick; here it is per tick.
 */
@InDevelopment
public class DebugSpeed extends Module {
    private int airTicks = 1;
    private Vec3 lastLanding;

    public DebugSpeed() {
        super(ModuleCategory.MISC, "DebugSpeed", "");
    }

    @Override
    public void onEnable() {
        this.airTicks = 1;
        this.lastLanding = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        Vec3 position = new Vec3(mc.player.getX(), 0.0, mc.player.getZ());
        if (mc.player.onGround() && this.lastLanding != null) {
            double speed = position.distanceTo(this.lastLanding) / this.airTicks * GameTimer.getSpeed();
            boolean walking = Client.getInstance().playerTracker.getGroundTicks() > 1
                    && ((LivingEntityAccessor) mc.player).sigma$getNoJumpDelay() == 0;
            float ratio = new BigDecimal(speed / (walking ? 0.280616 : 0.312948)).setScale(4, RoundingMode.DOWN).floatValue();
            if (ratio > 9.0E-4) {
                StringBuilder text = new StringBuilder(Float.toString(ratio));
                while (text.length() < 6) {
                    text.append('0');
                }

                MinecraftUtil.addChatMessage(Client.getInstance().commandManager.getPrefix() + "(" + text + "x faster "
                        + (walking ? "walking" : "jumping") + ")  Speed: " + speed);
            }
        }

        this.airTicks = mc.player.onGround() ? 1 : this.airTicks + 1;
        this.lastLanding = position;
    }
}
