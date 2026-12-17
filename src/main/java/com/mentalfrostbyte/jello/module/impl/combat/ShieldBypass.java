package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * When the entity you hit holds up a shield, hits with an item that disables shields (an axe) instead, then goes
 * back to your weapon. Works for your own clicks and for KillAura, TriggerBot and the other attack modules.
 */
public class ShieldBypass extends Module {
    private int previous = CombatHelper.NONE;
    private int backIn;

    public ShieldBypass() {
        super(ModuleCategory.COMBAT, "ShieldBypass", "Switches to an axe to break a raised shield");
        this.registerSetting(new BooleanSetting("Swap back", "Goes back to your weapon after the hit", true));
        this.registerSetting(new NumberSetting<Float>("Back after", "Ticks before going back", 2.0F, 1.0F, 10.0F, 1.0F)
                .setHidden(() -> !this.getBooleanValueFromSettingName("Swap back")));
    }

    @Override
    public void onDisable() {
        this.previous = CombatHelper.NONE;
        this.backIn = 0;
        super.onDisable();
    }

    /** Runs after AutoWeapon (which picks the best weapon), before AttributeSwap. */
    @EventTarget
    @LowerPriority
    public void onAttack(EventRayTraceResult event) {
        LocalPlayer player = mc.player;
        if (!event.isHovering() || player == null || !(event.getEntity() instanceof LivingEntity target) || !target.isBlocking()) {
            return;
        }
        Inventory inventory = player.getInventory();
        if (breaksShields(inventory.getItem(inventory.getSelectedSlot()))) {
            return;
        }
        int axe = CombatHelper.findHotbar(ShieldBypass::breaksShields);
        if (axe == CombatHelper.NONE) {
            return;
        }
        if (this.previous == CombatHelper.NONE) {
            this.previous = inventory.getSelectedSlot();
        }
        inventory.setSelectedSlot(axe);
        this.backIn = (int) this.getNumberValueBySettingName("Back after");
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (player == null || this.previous == CombatHelper.NONE || --this.backIn > 0) {
            return;
        }
        if (this.getBooleanValueFromSettingName("Swap back")) {
            player.getInventory().setSelectedSlot(this.previous);
        }
        this.previous = CombatHelper.NONE;
    }

    /** True for items whose hit disables a shield (axes in vanilla). */
    public static boolean breaksShields(ItemStack stack) {
        Weapon weapon = stack.get(DataComponents.WEAPON);
        return weapon != null && weapon.disableBlockingForSeconds() > 0.0F;
    }
}
