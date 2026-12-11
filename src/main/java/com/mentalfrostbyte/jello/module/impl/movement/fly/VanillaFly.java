package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code fly/VanillaFly}.
 * <ul>
 *   <li>Sneak capture: upstream cancelled the sneak key press/release events so holding sneak flew down without
 *       crouching. Here {@link EventMoveInput} clears the shift input instead (CR-M2-3) and remembers it.</li>
 *   <li>Upstream read jump with {@code isPressed()} (consumes clicks, so it stuttered on key repeat); {@code isDown()}
 *       here.</li>
 *   <li>Kick bypass: every 30 airborne ticks the move packet goes 0.04 lower, which resets the server's floating
 *       counter. The 1.8 ladder-packet branch is dropped (single protocol).</li>
 * </ul>
 */
@InDevelopment
public class VanillaFly extends Module {
    private boolean descending;
    private int ticksInAir;

    public VanillaFly() {
        super(ModuleCategory.MOVEMENT, "Vanilla", "Regular vanilla fly");
        this.registerSetting(new NumberSetting<>("Speed", "Fly speed", 4.0F, 0.28F, 10.0F, 0.01F));
        this.registerSetting(new BooleanSetting("Kick bypass", "Bypass vanilla kick for flying", true));
    }

    @Override
    public void onEnable() {
        this.descending = false;
        this.ticksInAir = 0;
    }

    @Override
    public void onDisable() {
        if (mc.player == null) {
            return;
        }

        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, -0.08, motion.z);
        MovementUtil.moveInDirection(MovementUtil.getSmartSpeed());
    }

    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        this.descending = event.sneaking;
        event.sneaking = false;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player.onGround() || !this.getBooleanValueFromSettingName("Kick bypass")) {
            return;
        }

        if (this.ticksInAir > 0 && this.ticksInAir % 30 == 0 && !BlockUtil.isAboveBounds(mc.player, 0.01F)) {
            event.setY(event.getY() - 0.04);
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (!BlockUtil.isAboveBounds(mc.player, 0.01F)) {
            this.ticksInAir++;
        } else {
            this.ticksInAir = 0;
        }

        double speed = this.getNumberValueBySettingName("Speed");
        boolean jump = mc.options.keyJump.isDown();
        double vertical = 0.0;
        if (jump && !this.descending) {
            vertical = speed / 2.0;
        } else if (this.descending && !jump) {
            vertical = -speed / 2.0;
        }

        MoveEvents.setMotion(event, speed);
        event.setY(vertical);
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, vertical, motion.z);
    }
}
