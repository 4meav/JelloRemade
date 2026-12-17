package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.screens.inventory.SmithingScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipePropertySet;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.function.Predicate;

/**
 * Upgrades diamond gear to netherite while a smithing table is open. New module (module wave, player lane).
 * <p>With the smithing screen open it shift-clicks a netherite upgrade template, a netherite ingot and a diamond item
 * from your inventory into the table, then shift-clicks the netherite result back out, one click every "Delay" ticks,
 * until you run out of diamond items, templates or ingots. A diamond item counts when a "netherite_" item of the same
 * name exists (armor, tools, weapons). Templates and ingots left in the table go back to you when you close it, as in
 * vanilla. It stops if the table holds something else (a trim template, another material).
 */
public class AutoUpgrade extends Module {
    private final BooleanSetting armor;
    private final BooleanSetting tools;
    private final NumberSetting<Float> delay;
    private int ticksSinceClick;

    public AutoUpgrade() {
        super(ModuleCategory.ITEM, "AutoUpgrade", "Upgrade diamond gear to netherite at a smithing table");
        this.registerSetting(this.armor = new BooleanSetting("Armor", "Upgrade diamond armor", true));
        this.registerSetting(this.tools = new BooleanSetting("Tools", "Upgrade diamond tools and weapons", true));
        this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between clicks", 2.0F, 0.0F, 10.0F, 1.0F));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null
                || !(player.containerMenu instanceof SmithingMenu menu) || !(mc.gui.screen() instanceof SmithingScreen)) {
            this.ticksSinceClick = 0;
            return;
        }
        if (++this.ticksSinceClick <= this.delay.getCurrentValue().intValue() || !menu.getCarried().isEmpty()) {
            return;
        }

        int slot = this.nextClick(player, menu);
        if (slot != -1) {
            ItemModuleUtil.click(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE);
            this.ticksSinceClick = 0;
        }
    }

    /** The menu slot to shift-click next; -1 when there is nothing to do. */
    private int nextClick(LocalPlayer player, SmithingMenu menu) {
        if (menu.getSlot(SmithingMenu.RESULT_SLOT).hasItem()) {
            return SmithingMenu.RESULT_SLOT;
        }

        ItemStack template = menu.getSlot(SmithingMenu.TEMPLATE_SLOT).getItem();
        ItemStack addition = menu.getSlot(SmithingMenu.ADDITIONAL_SLOT).getItem();
        ItemStack base = menu.getSlot(SmithingMenu.BASE_SLOT).getItem();
        if (!template.isEmpty() && !template.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                || !addition.isEmpty() && !addition.is(Items.NETHERITE_INGOT)
                || !base.isEmpty() && !this.isUpgradable(base)) {
            return -1; // the table holds something else: leave it to the player
        }
        if (template.isEmpty()) {
            return findInventory(player, menu, stack -> stack.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
        }
        if (addition.isEmpty()) {
            return findInventory(player, menu, stack -> stack.is(Items.NETHERITE_INGOT));
        }
        if (base.isEmpty()) {
            // Only what the table takes as a base (the client's copy of the smithing recipes), so an item without an
            // upgrade recipe is not shift-clicked again and again.
            RecipePropertySet bases = mc.level.recipeAccess().propertySet(RecipePropertySet.SMITHING_BASE);
            return findInventory(player, menu, stack -> this.isUpgradable(stack) && bases.test(stack));
        }
        return -1; // all three in, result not shown yet: wait for the server
    }

    /** A diamond item with a netherite version, of a kind the settings allow. */
    private boolean isUpgradable(ItemStack stack) {
        String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (!path.startsWith("diamond_") || !BuiltInRegistries.ITEM.containsKey(Identifier.withDefaultNamespace("netherite_" + path.substring("diamond_".length())))) {
            return false;
        }
        return ItemModuleUtil.armorSlot(stack) != null ? this.armor.getCurrentValue() : this.tools.getCurrentValue();
    }

    /** The first menu slot backed by the player's inventory whose item matches; -1 if none. */
    private static int findInventory(LocalPlayer player, SmithingMenu menu, Predicate<ItemStack> filter) {
        for (Slot slot : menu.slots) {
            if (slot.container == player.getInventory() && slot.hasItem() && filter.test(slot.getItem())) {
                return slot.index;
            }
        }
        return -1;
    }
}
