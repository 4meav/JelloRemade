package com.mentalfrostbyte.jello.module.impl.movement.fly;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.world.entity.player.Abilities;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New mode (Meteor parity, "Abilities"-style flight): turns on creative flight client-side, so vanilla handles
 * controls, sprint-fly and the camera. The server still runs its floating check, so the same kick bypass as Vanilla
 * applies.
 */
@InDevelopment
public class CreativeFly extends Module {
    private static final float VANILLA_FLYING_SPEED = 0.05F;
    private int ticksInAir;

    public CreativeFly() {
        super(ModuleCategory.MOVEMENT, "Creative", "Creative mode flight");
        this.registerSetting(new NumberSetting<>("Speed", "Flying speed multiplier", 1.0F, 0.1F, 5.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Kick bypass", "Bypass vanilla kick for flying", true));
    }

    @Override
    public void onEnable() {
        this.ticksInAir = 0;
    }

    @Override
    public void onDisable() {
        if (mc.player == null || mc.gameMode == null) {
            return;
        }

        Abilities abilities = mc.player.getAbilities();
        abilities.setFlyingSpeed(VANILLA_FLYING_SPEED);
        if (!mc.gameMode.getPlayerMode().isCreative() && !mc.player.isSpectator()) {
            abilities.mayfly = false;
            abilities.flying = false;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        Abilities abilities = mc.player.getAbilities();
        abilities.mayfly = true;
        abilities.flying = true;
        abilities.setFlyingSpeed(VANILLA_FLYING_SPEED * this.getNumberValueBySettingName("Speed"));
        this.ticksInAir = BlockUtil.isAboveBounds(mc.player, 0.01F) ? 0 : this.ticksInAir + 1;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (event.isPre() && this.getBooleanValueFromSettingName("Kick bypass") && this.ticksInAir > 0 && this.ticksInAir % 30 == 0) {
            event.setY(event.getY() - 0.04);
        }
    }
}
