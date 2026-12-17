package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * ReverseStep and FastFall in one module.
 * <ul>
 *   <li><b>Step</b>: walking off a ledge drops straight down when the ground is at most "Height" below, the way Step
 *       goes up.</li>
 *   <li><b>Fast fall</b>: any fall is sped up to "Speed" once the player is falling.</li>
 * </ul>
 * Never while jumping, swimming, climbing, gliding, flying, riding, or under levitation or slow falling.
 */
public class ReverseStep extends Module {
    private final ModeSetting mode;
    private boolean wasOnGround;

    public ReverseStep() {
        super(ModuleCategory.MOVEMENT, "ReverseStep", "Drop down ledges and fall faster");
        this.registerSetting(this.mode = new ModeSetting("Mode", "Step: only small drops, Fast fall: every fall", 0, "Step", "Fast fall"));
        this.registerSetting(new NumberSetting<>("Height", "Step: highest drop to step down", 2.0F, 0.5F, 6.0F, 0.5F)
                .setHidden(() -> !"Step".equals(this.mode.getCurrentValue())));
        this.registerSetting(new NumberSetting<>("Speed", "Downward speed in blocks per tick", 1.0F, 0.2F, 4.0F, 0.1F));
    }

    @Override
    public void onEnable() {
        this.wasOnGround = false;
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null) {
            return;
        }

        boolean wasOnGround = this.wasOnGround;
        this.wasOnGround = mc.player.onGround();
        if (mc.player.onGround() || !this.canFall()) {
            return;
        }

        double speed = this.getNumberValueBySettingName("Speed");
        if ("Step".equals(this.mode.getCurrentValue())) {
            double height = this.getNumberValueBySettingName("Height");
            if (!wasOnGround || event.getY() > 0.0 || !this.groundWithin(height)) {
                return;
            }
        } else if (event.getY() >= 0.0) {
            return;
        }

        event.setY(-speed);
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, -speed, motion.z);
    }

    private boolean canFall() {
        return !mc.player.isInLiquid() && !mc.player.onClimbable() && !mc.player.isFallFlying() && !mc.player.isPassenger()
                && !mc.player.getAbilities().flying && !((LivingEntityAccessor) mc.player).sigma$isJumping()
                && !mc.player.hasEffect(MobEffects.LEVITATION) && !mc.player.hasEffect(MobEffects.SLOW_FALLING);
    }

    /** True when the player's box hits something within {@code height} blocks straight down. */
    private boolean groundWithin(double height) {
        AABB box = mc.player.getBoundingBox();
        for (double drop = 0.5; drop <= height + 0.01; drop += 0.5) {
            if (!mc.level.noCollision(mc.player, box.move(0.0, -drop, 0.0))) {
                return true;
            }
        }

        return false;
    }
}
