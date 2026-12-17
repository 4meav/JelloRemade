package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.AttackRunnable;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Attacks only what is under your crosshair (vanilla's own pick, so only within your reach), once the attack charge
 * is full enough. It never turns you: you aim, it clicks. Same target rules as KillAura, and TargetLock.
 */
public class TriggerBot extends Module {
    private int wait;

    public TriggerBot() {
        super(ModuleCategory.COMBAT, "TriggerBot", "Attacks what is under your crosshair");
        this.registerSetting(new BooleanSetting("Mobs", "Also attacks animals and monsters", false));
        this.registerSetting(new NumberSetting<Float>("Charge", "How charged the attack must be (1 = full)", 0.95F, 0.1F, 1.0F, 0.05F));
        this.registerSetting(new NumberSetting<Float>("Random delay", "Up to this many extra ticks before a hit", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Swing", "Shows your arm swing", true));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gui.screen() != null || player.isUsingItem() || !(mc.hitResult instanceof EntityHitResult hit)) {
            return;
        }
        Entity entity = hit.getEntity();
        if (!CombatTargets.isEnemy(player, entity, 8.0, this.getBooleanValueFromSettingName("Mobs"))) {
            return;
        }
        Entity locked = TargetLock.locked();
        if (locked != null && locked != entity) {
            return;
        }
        if (player.getAttackStrengthScale(0.5F) < this.getNumberValueBySettingName("Charge")) {
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        if (AttackRunnable.attackEntity(entity, this.getBooleanValueFromSettingName("Swing"))) {
            this.wait = (int) Math.round(Math.random() * this.getNumberValueBySettingName("Random delay"));
        }
    }
}
