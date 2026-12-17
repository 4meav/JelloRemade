package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * A charged Timer: each tick standing still stores one tick (up to "Charge"), and moving spends them at "Speed" game
 * speed, one per tick, then drops back to normal speed. Uses {@link GameTimer} like Timer, and gives it back on
 * disable.
 */
public class TickShift extends Module {
    private int charge;
    private boolean boosting;

    public TickShift() {
        super(ModuleCategory.MOVEMENT, "TickShift", "Store ticks standing still, spend them moving");
        this.registerSetting(new NumberSetting<>("Charge", "Most ticks stored", 20.0F, 5.0F, 100.0F, 1.0F));
        this.registerSetting(new NumberSetting<>("Speed", "Game speed while spending", 2.0F, 1.1F, 5.0F, 0.1F));
    }

    @Override
    public void onEnable() {
        this.charge = 0;
        this.boosting = false;
    }

    @Override
    public void onDisable() {
        this.stopBoost();
        this.charge = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        if (!MovementUtil.isMoving()) {
            this.stopBoost();
            int max = (int) this.getNumberValueBySettingName("Charge");
            if (this.charge < max) {
                this.charge++;
            }
            return;
        }

        if (this.charge <= 0) {
            this.stopBoost();
            return;
        }

        this.charge--;
        this.boosting = true;
        GameTimer.setSpeed(this.getNumberValueBySettingName("Speed"));
    }

    @Override
    public String getSuffix() {
        return String.valueOf(this.charge);
    }

    private void stopBoost() {
        if (this.boosting) {
            GameTimer.reset();
            this.boosting = false;
        }
    }
}
