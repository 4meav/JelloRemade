package com.mentalfrostbyte.jello.module.impl.movement.speed;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/** Port of upstream {@code speed/BoostSpeed}: a speed burst every few grounded ticks. Same names and defaults. */
@InDevelopment
public class BoostSpeed extends Module {
    private final BooleanSetting autoJump;
    private final BooleanSetting assumeSprinting;
    private final BooleanSetting ignoreSneaking;
    private final BooleanSetting ignoreInWater;
    private final NumberSetting<Integer> boostAfterTicks;
    private final NumberSetting<Double> boostSpeed;
    private final NumberSetting<Double> normalSpeed;
    private int ticksSinceBoost;

    public BoostSpeed() {
        super(ModuleCategory.MOVEMENT, "Boost", "Boost Speed");
        this.registerSetting(this.autoJump = new BooleanSetting("Auto Jump", "Automatically jumps for you.", true));
        this.registerSetting(new SubOptionSetting(
                "Ignore Slowdowns",
                "Ignore slowdowns like sneaking, not sprinting, or being in water",
                true,
                this.assumeSprinting = new BooleanSetting("Assume Sprinting", "Assume you are sprinting (broken with TargetStrafe)", false),
                this.ignoreSneaking = new BooleanSetting("Ignore Sneaking", "Ignore sneaking", true),
                this.ignoreInWater = new BooleanSetting("Ignore In Water", "Ignore being in water", true)));
        this.registerSetting(this.boostAfterTicks = new NumberSetting<>("Boost After Ticks", "Boost after ticks since last boost", 15f, 1f, 40f, 1f));
        this.registerSetting(this.boostSpeed = new NumberSetting<>("Boost Speed", "Boost speed", 1.5f, 1f, 10f, 0.01f));
        this.registerSetting(this.normalSpeed = new NumberSetting<>("Normal Speed", "Normal speed", 1.2f, 1f, 10f, 0.01f));
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && this.autoJump.currentValue && mc.player.onGround() && MovementUtil.isMoving()) {
            mc.player.jumpFromGround();
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        double speed = MovementUtil.getSmartSpeed();
        if (!mc.player.isSprinting() && this.assumeSprinting.currentValue) {
            speed += 0.15;
        }

        if (mc.player.isShiftKeyDown() && this.ignoreSneaking.currentValue) {
            speed *= 1.25;
        }

        if (mc.player.isInWater() && this.ignoreInWater.currentValue) {
            speed *= 1.3;
        }

        if (mc.player.onGround() && this.ticksSinceBoost >= this.boostAfterTicks.currentValue) {
            speed *= this.boostSpeed.currentValue;
            this.ticksSinceBoost = 0;
        } else {
            speed *= this.normalSpeed.currentValue;
            this.ticksSinceBoost++;
        }

        MoveEvents.setMotion(event, speed);
    }
}
