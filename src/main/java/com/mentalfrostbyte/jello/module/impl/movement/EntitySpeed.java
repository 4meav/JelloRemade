package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveRideable;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import com.mentalfrostbyte.mixin.movement.LocalPlayerAccessor;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/EntitySpeed}: rides at 2.75 blocks/tick along the input, drops fast off ledges,
 * floats on water, steps one block on the ground.
 * <ul>
 *   <li>Step height is the STEP_HEIGHT attribute on 26.x, so only living vehicles (horses, pigs, striders) step; boats
 *       have none. The vehicle's own base value is restored on disable or when the player rides something else.</li>
 *   <li>Upstream's empty receive-packet handler and dead jump check are not ported.</li>
 * </ul>
 */
@InDevelopment
public class EntitySpeed extends Module {
    private static final float SPEED = 2.75F;

    private int vehiclePackets;
    private LivingEntity steppingVehicle;
    private double originalStepHeight;

    public EntitySpeed() {
        super(ModuleCategory.MOVEMENT, "EntitySpeed", "Speed up your rideable entities");
    }

    @Override
    public void onDisable() {
        this.restoreStepHeight();
    }

    @EventTarget
    public void onMoveRideable(EventMoveRideable event) {
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null) {
            return;
        }

        if (!vehicle.horizontalCollision && !vehicle.onGround() && BlockUtil.isAboveBounds(vehicle, 5.0F) && !vehicle.isInWater()
                && !mc.level.getBlockState(vehicle.blockPosition()).is(Blocks.WATER)) {
            event.setY(-2.0);
        }

        if (vehicle.isInWater()) {
            event.setY(vehicle.horizontalCollision ? -1.0 : (Math.floor(vehicle.getY()) + 0.7725465413369861 - vehicle.getY()) / 2.0);
        }

        Vec2 input = mc.player.input.getMoveVector();
        if (input.x == 0.0F && input.y == 0.0F) {
            event.setX(0.0);
            event.setZ(0.0);
            return;
        }

        float yaw = MovementUtil.getYaw();
        event.setX(Math.cos(Math.toRadians(yaw)) * SPEED);
        event.setZ(Math.sin(Math.toRadians(yaw)) * SPEED);
        if (vehicle instanceof AbstractHorse && vehicle.onGround() && mc.options.keyJump.isDown()) {
            ((LocalPlayerAccessor) mc.player).sigma$setJumpRidingScale(1.0F);
        }

        if (this.vehiclePackets < 2 || !vehicle.onGround()) {
            this.setStepHeight(vehicle, 0.0);
        }
    }

    /** Client thread: vehicle moves are sent from the tick. */
    @EventTarget
    public void onSendPacket(EventSendPacket event) {
        if (event.packet instanceof ServerboundMoveVehiclePacket && mc.player.getVehicle() != null && this.vehiclePackets++ > 2
                && mc.player.getVehicle().onGround()) {
            this.setStepHeight(mc.player.getVehicle(), 1.0);
        }
    }

    private void setStepHeight(Entity vehicle, double height) {
        if (!(vehicle instanceof LivingEntity living)) {
            return;
        }

        AttributeInstance step = living.getAttribute(Attributes.STEP_HEIGHT);
        if (step == null) {
            return;
        }

        if (this.steppingVehicle != living) {
            this.restoreStepHeight();
            this.steppingVehicle = living;
            this.originalStepHeight = step.getBaseValue();
        }

        step.setBaseValue(height);
    }

    private void restoreStepHeight() {
        if (this.steppingVehicle != null) {
            AttributeInstance step = this.steppingVehicle.getAttribute(Attributes.STEP_HEIGHT);
            if (step != null) {
                step.setBaseValue(this.originalStepHeight);
            }

            this.steppingVehicle = null;
        }
    }
}
