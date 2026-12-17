package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Jabs with the spear you hold once its attack is charged: picks an enemy inside the spear's reach (its minimum and
 * maximum range), turns to it with this tick's movement packet and stabs through vanilla's own spear attack, which the
 * server traces along that look. Same target rules as KillAura, and TargetLock.
 */
public class SpearKill extends Module {
    private @Nullable PiercingWeapon stab;

    public SpearKill() {
        super(ModuleCategory.COMBAT, "SpearKill", "Jabs enemies with your spear when it is charged");
        this.registerSetting(new NumberSetting<Float>("Charge", "How charged the spear must be (1 = full)", 1.0F, 0.5F, 1.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Mobs", "Also jabs animals and monsters", false));
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        if (!event.isPre()) {
            if (this.stab != null) {
                ItemStack stack = player.getMainHandItem();
                mc.gameMode.piercingAttack(stack.getAttackAnimation(), this.stab);
                this.stab = null;
            }
            return;
        }
        this.stab = null;
        if (mc.gui.screen() != null || player.isUsingItem()) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        PiercingWeapon piercing = stack.get(DataComponents.PIERCING_WEAPON);
        if (piercing == null || player.cannotAttackWithItem(stack, 0)
                || player.getAttackStrengthScale(0.5F) < this.getNumberValueBySettingName("Charge")) {
            return;
        }
        AttackRange range = stack.get(DataComponents.ATTACK_RANGE);
        double min = range == null ? 0.0 : range.effectiveMinRange(player);
        double max = range == null ? 3.0 : range.effectiveMaxRange(player);
        Vec3 eye = player.getEyePosition();
        for (LivingEntity target : CombatTargets.enemies(max + 2.0, this.getBooleanValueFromSettingName("Mobs"))) {
            AABB box = target.getBoundingBox();
            double distance = CombatHelper.distanceToBox(eye, box);
            if (distance >= min && distance <= max && player.hasLineOfSight(target)) {
                CombatHelper.rotate(event, CombatHelper.aim(box.getCenter()));
                this.stab = piercing;
                return;
            }
        }
    }
}
