package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.AttackRunnable;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.item.ChestSwap;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Lands mace smash attacks. While you fall (more than "Min fall" blocks, not gliding) with an enemy in reach, it takes
 * out your mace and hits; the server's own fall distance makes it a smash. Two ways up, both real movement:
 * "Wind charge" jumps and throws a wind charge at your feet when an enemy is near; "Elytra" swaps your elytra for a
 * chestplate (ChestSwap) when you glide above an enemy, so you drop onto it, and can put the elytra back after.
 */
public class MaceKill extends Module {
    private int previous = CombatHelper.NONE;
    private boolean dived;
    private int cooldown;

    public MaceKill() {
        super(ModuleCategory.COMBAT, "MaceKill", "Lands mace smashes from wind-charge jumps or elytra dives");
        this.registerSetting(new ModeSetting("Mode", "How you get up high", 0, "Wind charge", "Elytra"));
        this.registerSetting(new NumberSetting<Float>("Reach", "How close the enemy must be to hit", 3.0F, 1.0F, 4.5F, 0.1F));
        this.registerSetting(new NumberSetting<Float>("Min fall", "Blocks of fall before the hit (a smash needs more than 1.5)", 3.0F, 1.6F, 30.0F, 0.1F));
        this.registerSetting(new BooleanSetting("Auto launch", "Jumps and throws the wind charge for you", true)
                .setHidden(() -> !this.getStringSettingValueByName("Mode").equals("Wind charge")));
        this.registerSetting(new NumberSetting<Float>("Launch range", "How close an enemy must be to launch", 3.0F, 1.0F, 6.0F, 0.5F)
                .setHidden(() -> !this.getStringSettingValueByName("Mode").equals("Wind charge")));
        this.registerSetting(new NumberSetting<Float>("Dive range", "How close (sideways) an enemy must be to dive", 4.0F, 1.0F, 12.0F, 0.5F)
                .setHidden(() -> !this.getStringSettingValueByName("Mode").equals("Elytra")));
        this.registerSetting(new BooleanSetting("Re-equip elytra", "Puts the elytra back on after the hit", true)
                .setHidden(() -> !this.getStringSettingValueByName("Mode").equals("Elytra")));
        this.registerSetting(new BooleanSetting("Swap back", "Goes back to the item you held after landing", true));
    }

    @Override
    public void onDisable() {
        this.previous = CombatHelper.NONE;
        this.dived = false;
        super.onDisable();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.gui.screen() != null) {
            return;
        }
        if (this.cooldown > 0) {
            this.cooldown--;
        }
        int mace = CombatHelper.findHotbar(stack -> stack.getItem() instanceof MaceItem);
        if (mace == CombatHelper.NONE) {
            return;
        }
        boolean elytra = this.getStringSettingValueByName("Mode").equals("Elytra");
        double reach = this.getNumberValueBySettingName("Reach");
        double minFall = this.getNumberValueBySettingName("Min fall");

        if (player.onGround()) {
            this.landed(player);
            if (!elytra && this.getBooleanValueFromSettingName("Auto launch")) {
                this.launch(player);
            }
            return;
        }
        if (elytra && player.isFallFlying()) {
            this.dive(player, minFall);
            return;
        }
        if (player.isFallFlying() || player.fallDistance <= 0.5) {
            return;
        }
        // Take the mace out early, so the switch is done before the hit.
        if (player.getInventory().getSelectedSlot() != mace) {
            if (this.previous == CombatHelper.NONE) {
                this.previous = player.getInventory().getSelectedSlot();
            }
            player.getInventory().setSelectedSlot(mace);
        }
        if (player.fallDistance < minFall || this.cooldown > 0) {
            return;
        }
        LivingEntity target = CombatTargets.nearest(reach + 3.0, false);
        if (target != null && CombatHelper.distanceToBox(player.getEyePosition(), target.getBoundingBox()) <= reach
                && AttackRunnable.attackEntity(target, true)) {
            this.cooldown = 10;
            if (elytra && this.dived && this.getBooleanValueFromSettingName("Re-equip elytra")) {
                this.toggleChestSwap();
                this.dived = false;
            }
        }
    }

    private void launch(LocalPlayer player) {
        if (this.cooldown > 0) {
            return;
        }
        int wind = CombatHelper.findHotbar(Items.WIND_CHARGE);
        if (wind == CombatHelper.NONE || player.getCooldowns().isOnCooldown(player.getInventory().getItem(wind))) {
            return;
        }
        LivingEntity target = CombatTargets.nearest(this.getNumberValueBySettingName("Launch range") + 1.0, false);
        if (target == null) {
            return;
        }
        double dx = target.getX() - player.getX();
        double dz = target.getZ() - player.getZ();
        if (dx * dx + dz * dz > Math.pow(this.getNumberValueBySettingName("Launch range"), 2)) {
            return;
        }
        player.jumpFromGround();
        CombatHelper.withSlot(wind, true, () -> CombatHelper.useLooking(player, InteractionHand.MAIN_HAND, player.getYRot(), 90.0F));
        this.cooldown = 10;
    }

    private void dive(LocalPlayer player, double minFall) {
        if (this.dived || !ItemModuleUtil.isElytra(player.getItemBySlot(EquipmentSlot.CHEST))) {
            return;
        }
        LivingEntity target = CombatTargets.nearest(64.0, false);
        if (target == null) {
            return;
        }
        double dx = target.getX() - player.getX();
        double dz = target.getZ() - player.getZ();
        double range = this.getNumberValueBySettingName("Dive range");
        if (dx * dx + dz * dz <= range * range && player.getY() - target.getY() >= minFall + 2.0) {
            this.toggleChestSwap();
            this.dived = true;
        }
    }

    private void landed(LocalPlayer player) {
        if (this.previous != CombatHelper.NONE && this.getBooleanValueFromSettingName("Swap back")) {
            player.getInventory().setSelectedSlot(this.previous);
        }
        this.previous = CombatHelper.NONE;
        if (this.dived && this.getBooleanValueFromSettingName("Re-equip elytra")) {
            this.toggleChestSwap();
        }
        this.dived = false;
    }

    /** ChestSwap does one elytra/chestplate swap and turns itself off. */
    private void toggleChestSwap() {
        ChestSwap swap = Client.getInstance().getModule(ChestSwap.class);
        if (swap != null && !swap.isEnabled()) {
            swap.setEnabled(true);
        }
    }
}
