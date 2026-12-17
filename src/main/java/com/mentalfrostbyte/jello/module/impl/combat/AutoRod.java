package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Casts your fishing rod at an enemy in range (the hit knocks it back and breaks its sprint), then reels in when the
 * hook catches it or after "Reel after" ticks. Aims through the use packet only, so your camera does not move.
 */
public class AutoRod extends Module {
    private int hookTicks = -1;

    public AutoRod() {
        super(ModuleCategory.COMBAT, "AutoRod", "Throws your fishing rod at nearby enemies");
        this.registerSetting(new NumberSetting<Float>("Min range", "Closer enemies are left to your sword", 3.0F, 0.0F, 8.0F, 0.5F));
        this.registerSetting(new NumberSetting<Float>("Max range", "Furthest enemy to rod", 8.0F, 3.0F, 20.0F, 0.5F));
        this.registerSetting(new NumberSetting<Float>("Reel after", "Ticks before the rod is pulled back", 8.0F, 2.0F, 30.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Swap back", "Goes back to the item you held", true));
    }

    @Override
    public void onDisable() {
        this.hookTicks = -1;
        super.onDisable();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.gui.screen() != null || player.isUsingItem()) {
            return;
        }
        int rod = CombatHelper.findHotbar(Items.FISHING_ROD);
        if (rod == CombatHelper.NONE) {
            return;
        }
        boolean swapBack = this.getBooleanValueFromSettingName("Swap back");
        FishingHook hook = player.fishing;
        if (hook != null) {
            this.hookTicks++;
            if (hook.getHookedIn() != null || this.hookTicks >= this.getNumberValueBySettingName("Reel after")) {
                CombatHelper.withSlot(rod, swapBack, () -> mc.gameMode.useItem(player, InteractionHand.MAIN_HAND));
                this.hookTicks = -1;
            }
            return;
        }
        if (player.getCooldowns().isOnCooldown(player.getInventory().getItem(rod))) {
            return;
        }
        LivingEntity target = CombatTargets.nearest(this.getNumberValueBySettingName("Max range"), false);
        if (target == null || player.distanceTo(target) < this.getNumberValueBySettingName("Min range") || !player.hasLineOfSight(target)) {
            return;
        }
        // The bobber drops on its way: aim a little above the target's eyes, more the further it is.
        double distance = player.distanceTo(target);
        Vec3 aim = target.getEyePosition().add(0.0, distance * 0.06, 0.0);
        float[] rotation = CombatHelper.aim(aim);
        CombatHelper.withSlot(rod, swapBack, () -> CombatHelper.useLooking(player, InteractionHand.MAIN_HAND, rotation[0], rotation[1]));
        this.hookTicks = 0;
    }
}
