package com.mentalfrostbyte.jello.module.impl.item.craft;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.SmokerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipePropertySet;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Runs an open furnace, blast furnace or smoker: moves smeltable items from the inventory into the input, keeps one
 * fuel item from the priority list in the fuel slot, and takes the results out. "Close" shuts the screen when
 * nothing is left to smelt.
 * <p>Smeltability is the menu's own input set ({@code RecipePropertySet} furnace/blast furnace/smoker input, synced
 * to the client), so the module never offers what the furnace would refuse. Fuel is fed one item at a time (the
 * furnace takes a new item only once the last burned out), so no more fuel ends up in the furnace than needed.
 * "All smeltables" skips damageable items (tools and armor would melt into nuggets) and the fuel items themselves.
 */
public class AutoSmelt extends Module {
    private static final int MIN_GAP = 2;

    private final ItemListSetting items;
    private final ItemListSetting fuels;

    private int containerId = -1;
    private int ticksSinceAction;
    private boolean worked;
    private int taken;
    private String status = "Idle";
    private @Nullable String lastNotified;

    public AutoSmelt() {
        super(ModuleCategory.ITEM, "AutoSmelt", "Smelts items in an open furnace");
        this.registerSetting(new ModeSetting("Smelt", "What to put in the furnace", 0, "All smeltables", "List"));
        this.registerSetting(this.items = new ItemListSetting("Items", "Items to smelt in List mode"));
        this.registerSetting(this.fuels = new ItemListSetting("Fuel", "Fuels to use, best first",
                Items.COAL, Items.CHARCOAL, Items.COAL_BLOCK, Items.BLAZE_ROD, Items.DRIED_KELP_BLOCK));
        this.registerSetting(new BooleanSetting("Take Results", "Takes the smelted items out", true));
        this.registerSetting(new BooleanSetting("Close", "Closes the furnace when nothing is left to smelt", false));
        this.registerSetting(new NumberSetting<>("Delay", "Ticks between actions", 2.0F, 0.0F, 20.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        this.reset();
        this.lastNotified = null;
        this.status = "Idle";
    }

    @Override
    public void onDisable() {
        this.reset();
        this.status = "Idle";
    }

    public String getStatus() {
        return this.status;
    }

    private void reset() {
        this.containerId = -1;
        this.worked = false;
        this.taken = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }

        AbstractFurnaceMenu menu = CraftUtil.openMenu(AbstractFurnaceMenu.class);
        if (menu == null) {
            if (this.containerId != -1) {
                if (this.worked && !JelloText.t("modtext.autosmelt.done", "Done").equals(this.status)) {
                    this.report(JelloText.t("modtext.autosmelt.interrupted", "Interrupted: furnace closed"));
                }
                this.reset();
            }
            return;
        }

        if (menu.containerId != this.containerId) {
            this.reset();
            this.containerId = menu.containerId;
            this.lastNotified = null;
            this.status = "Working";
            this.ticksSinceAction = MIN_GAP;
        }

        this.ticksSinceAction++;
        if (this.ticksSinceAction < Math.max(MIN_GAP, (int) this.getNumberValueBySettingName("Delay")) || !CraftUtil.cursorEmpty(menu)) {
            return;
        }

        if (this.step(menu)) {
            this.ticksSinceAction = 0;
            this.worked = true;
        }
    }

    /** One action; true when a click was made. */
    private boolean step(AbstractFurnaceMenu menu) {
        Slot input = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT);
        Slot fuel = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT);
        Slot result = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT);
        RecipePropertySet accepted = mc.level.recipeAccess().propertySet(inputSet(menu));

        // 1. Results out.
        if (result.hasItem() && this.getBooleanValueFromSettingName("Take Results")) {
            if (ItemModuleUtil.canFit(result.getItem())) {
                this.taken += result.getItem().getCount();
                CraftUtil.quickMove(menu, result.index);
                return true;
            }
            this.report(JelloText.t("modtext.autosmelt.full", "Inventory full"));
            return false;
        }

        // 2. A bucket left by lava fuel blocks the fuel slot.
        if (fuel.hasItem() && !fuel.getItem().has(DataComponents.COOKING_FUEL) && ItemModuleUtil.canFit(fuel.getItem())) {
            CraftUtil.quickMove(menu, fuel.index);
            return true;
        }

        // 3. Input: start or top up the stack being smelted.
        ItemStack current = input.getItem();
        int source = CraftUtil.findPlayerSlot(menu, stack -> this.shouldSmelt(stack, accepted)
                && (current.isEmpty() || ItemStack.isSameItemSameComponents(stack, current)));
        if (source != -1 && current.getCount() < current.getMaxStackSize()) {
            Item moving = menu.getSlot(source).getItem().getItem();
            if (CraftUtil.moveStack(menu, source, input.index)) {
                this.status = "Smelting " + CraftUtil.name(moving);
                return true;
            }
        }

        // 4. Fuel: one item at a time while there is something to smelt.
        if (input.hasItem() && !fuel.hasItem()) {
            int fuelSlot = this.findFuel(menu);
            if (fuelSlot == -1) {
                if (!menu.isLit()) {
                    this.report(JelloText.t("modtext.autosmelt.noFuel", "No fuel"));
                }
                return false;
            }
            CraftUtil.moveOne(menu, fuelSlot, fuel.index);
            this.notifyOnce(JelloText.t("modtext.autosmelt.smelting", "Smelting {0}", CraftUtil.name(input.getItem().getItem())));
            return true;
        }

        if (input.hasItem()) {
            this.status = "Smelting " + CraftUtil.name(input.getItem().getItem());
            return false;
        }

        // 5. Nothing in the input and nothing left to add.
        if (this.worked || this.taken > 0) {
            this.report(JelloText.t("modtext.autosmelt.done", "Done"));
            if (this.getBooleanValueFromSettingName("Close")) {
                mc.player.closeContainer();
            }
        } else {
            this.report(JelloText.t("modtext.autosmelt.nothing", "Nothing to smelt"));
        }
        return false;
    }

    private boolean shouldSmelt(ItemStack stack, RecipePropertySet accepted) {
        if (!accepted.test(stack)) {
            return false;
        }
        if ("List".equals(this.getStringSettingValueByName("Smelt"))) {
            return this.items.contains(stack.getItem());
        }
        return !stack.isDamageableItem() && !this.fuels.contains(stack.getItem());
    }

    /** The menu slot of the first fuel from the priority list found in the inventory; -1 if none. */
    private int findFuel(AbstractFurnaceMenu menu) {
        for (Item item : this.fuels.getCurrentValue()) {
            int slot = CraftUtil.findPlayerSlot(menu, stack -> stack.is(item) && stack.has(DataComponents.COOKING_FUEL));
            if (slot != -1) {
                return slot;
            }
        }
        return -1;
    }

    private static ResourceKey<RecipePropertySet> inputSet(AbstractFurnaceMenu menu) {
        if (menu instanceof BlastFurnaceMenu) {
            return RecipePropertySet.BLAST_FURNACE_INPUT;
        }
        return menu instanceof SmokerMenu ? RecipePropertySet.SMOKER_INPUT : RecipePropertySet.FURNACE_INPUT;
    }

    private void notifyOnce(String text) {
        if (!text.equals(this.lastNotified)) {
            this.lastNotified = text;
            CraftUtil.notify(this.getName(), text);
        }
    }

    private void report(String text) {
        this.status = text;
        this.notifyOnce(text);
    }
}
