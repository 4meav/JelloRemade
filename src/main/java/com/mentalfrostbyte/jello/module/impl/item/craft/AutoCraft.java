package com.mentalfrostbyte.jello.module.impl.item.craft;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.craft.dev.CraftDevCheck;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Crafts the listed items while a crafting table or the inventory's 2x2 grid is open, until the inventory holds the
 * wanted amount of each or the ingredients run out.
 * <p>Uses the recipe book the way vanilla's recipe button does: {@code ServerboundPlaceRecipePacket} with the
 * {@link RecipeDisplayId} from the client recipe book (26.x sends display ids, not recipe ids), and the server fills
 * the grid from the inventory. The result is then shift-clicked, which crafts as long as the grid allows. Only
 * recipes the player has unlocked are known to the client and accepted by the server.
 * <p>Fewer than 64 crafts are placed one by one (one packet each, which the server stacks onto the grid) so the
 * wanted amount is not overshot; 64 or more use the "max" placement.
 */
public class AutoCraft extends Module {
    /** Ticks to wait for the server to fill the grid before giving up on a recipe. */
    private static final int PLACE_TIMEOUT = 20;
    /** Every action waits at least this long, so the server's slot updates have arrived before the next decision. */
    private static final int MIN_GAP = 2;

    private final ItemListSetting items;
    private final StringListSetting amounts;

    private int containerId = -1;
    private int ticksSinceAction;
    private @Nullable Item waitingFor;
    private @Nullable RecipeDisplayId lastRecipe;
    private boolean settling;
    /** Inventory counts of the listed items when the menu was opened, for the "crafted" total. */
    private final Map<Item, Integer> startCounts = new HashMap<>();
    private int waitTicks;
    /** Recipes the server refused (nothing appeared in the result slot), skipped until the menu is reopened. */
    private final Set<RecipeDisplayId> refused = new HashSet<>();
    private String status = "Idle";
    private @Nullable String lastNotified;

    public AutoCraft() {
        super(ModuleCategory.ITEM, "AutoCraft", "Crafts items with the recipe book when a crafting grid is open");
        this.registerSetting(this.items = new ItemListSetting("Items", "Items to craft"));
        this.registerSetting(new NumberSetting<>("Amount", "How many of each item to keep in the inventory", 64.0F, 1.0F, 2304.0F, 1.0F));
        this.registerSetting(this.amounts = new StringListSetting("Amounts", "Per-item amounts as item=count, e.g. stick=128"));
        this.registerSetting(new NumberSetting<>("Delay", "Ticks between actions", 2.0F, 0.0F, 20.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Close", "Closes the crafting screen when everything is crafted", false));
        CraftDevCheck.register(); // TODO(release-remove): dev harness, inert unless SIGMA_CRAFT_TEST is set in a dev launch.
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

    /** Last status line (also sent as a notification when it changes to something the user should know). */
    public String getStatus() {
        return this.status;
    }

    private void reset() {
        this.containerId = -1;
        this.waitingFor = null;
        this.refused.clear();
        this.settling = false;
        this.startCounts.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }

        AbstractCraftingMenu menu = CraftUtil.openMenu(AbstractCraftingMenu.class);
        if (menu == null) {
            if (this.containerId != -1) {
                if (this.waitingFor != null) {
                    this.report(JelloText.t("modtext.autocraft.interrupted", "Interrupted: crafting screen closed"), true);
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
            for (Item item : this.items.getCurrentValue()) {
                this.startCounts.put(item, CraftUtil.countInInventory(item));
            }
        }

        this.ticksSinceAction++;
        if (this.ticksSinceAction < Math.max(MIN_GAP, (int) this.getNumberValueBySettingName("Delay")) || !CraftUtil.cursorEmpty(menu)) {
            return;
        }

        ItemStack result = menu.getResultSlot().getItem();
        if (this.settling) {
            // The client predicts only one craft of a shift-click; the server crafts the whole grid. Decide again
            // once its update emptied the grid, so the inventory count is real and the amount is not overshot.
            if (!result.isEmpty() || menu.getInputGridSlots().stream().anyMatch(Slot::hasItem)) {
                if (++this.waitTicks < PLACE_TIMEOUT) {
                    return;
                }
            }
            this.settling = false;
        }

        if (this.waitingFor != null) {
            if (result.is(this.waitingFor)) {
                if (!ItemModuleUtil.canFit(result)) {
                    this.report(JelloText.t("modtext.autocraft.full", "Inventory full"), true);
                    this.waitingFor = null;
                    return;
                }
                CraftUtil.quickMove(menu, menu.getResultSlot().index);
                this.waitingFor = null;
                this.settling = true;
                this.waitTicks = 0;
                this.ticksSinceAction = 0;
                return;
            }
            if (++this.waitTicks < PLACE_TIMEOUT) {
                return;
            }
            // Nothing arrived: the server refused the recipe (not unlocked there, or the grid could not be cleared).
            if (this.lastRecipe != null) {
                this.refused.add(this.lastRecipe);
            }
            this.waitingFor = null;
        }

        this.craftNext(menu);
    }

    private void craftNext(AbstractCraftingMenu menu) {
        ContextMap context = SlotDisplayContext.fromLevel(mc.level);
        StackedItemContents available = new StackedItemContents();
        mc.player.getInventory().fillStackedContents(available);
        menu.fillCraftSlotsStackedContents(available);

        Item missing = null;
        boolean anyWanted = false;
        for (Item item : this.items.getCurrentValue()) {
            int wanted = this.amountFor(item) - CraftUtil.countInInventory(item);
            if (wanted <= 0) {
                continue;
            }
            anyWanted = true;

            RecipeDisplayEntry recipe = this.findRecipe(menu, item, available, context);
            if (recipe == null) {
                if (missing == null) {
                    missing = item;
                }
                continue;
            }

            int perCraft = Math.max(1, recipe.resultItems(context).getFirst().getCount());
            int crafts = (wanted + perCraft - 1) / perCraft;
            if (crafts >= 64) {
                mc.gameMode.handlePlaceRecipe(menu.containerId, recipe.id(), true);
            } else {
                for (int i = 0; i < crafts; i++) {
                    mc.gameMode.handlePlaceRecipe(menu.containerId, recipe.id(), false);
                }
            }
            this.waitingFor = item;
            this.waitTicks = 0;
            this.ticksSinceAction = 0;
            this.lastRecipe = recipe.id();
            this.status = "Crafting " + CraftUtil.name(item);
            this.notifyOnce(JelloText.t("modtext.autocraft.crafting", "Crafting {0} ({1} more)", CraftUtil.name(item), wanted));
            return;
        }

        if (missing != null) {
            this.report(JelloText.t("modtext.autocraft.missing", "Missing ingredients for {0}", CraftUtil.name(missing)), true);
        } else if (anyWanted) {
            this.report(JelloText.t("modtext.autocraft.noRecipe", "No recipe for the listed items"), true);
        } else if (!this.items.getCurrentValue().isEmpty()) {
            int crafted = 0;
            for (Item item : this.items.getCurrentValue()) {
                crafted += Math.max(0, CraftUtil.countInInventory(item) - this.startCounts.getOrDefault(item, 0));
            }
            this.report(crafted > 0 ? JelloText.t("modtext.autocraft.doneCount", "Done, crafted {0} items", crafted) : JelloText.t("modtext.autocraft.done", "Done"), true);
            if (crafted > 0 && this.getBooleanValueFromSettingName("Close")) {
                mc.player.closeContainer();
            }
        } else {
            this.report(JelloText.t("modtext.autocraft.noItems", "No items listed"), true);
        }
    }

    /** An unlocked crafting recipe for {@code item} that fits {@code menu}'s grid and can be crafted now. */
    private @Nullable RecipeDisplayEntry findRecipe(AbstractCraftingMenu menu, Item item, StackedItemContents available, ContextMap context) {
        for (RecipeCollection collection : mc.player.getRecipeBook().getCollections()) {
            for (RecipeDisplayEntry entry : collection.getRecipes()) {
                if (this.refused.contains(entry.id()) || !fits(entry.display(), menu.getGridWidth(), menu.getGridHeight())) {
                    continue;
                }
                List<ItemStack> results = entry.resultItems(context);
                if (results.isEmpty() || !results.getFirst().is(item) || !entry.canCraft(available)) {
                    continue;
                }
                return entry;
            }
        }
        return null;
    }

    private static boolean fits(RecipeDisplay display, int width, int height) {
        if (display instanceof ShapedCraftingRecipeDisplay shaped) {
            return shaped.width() <= width && shaped.height() <= height;
        }
        return display instanceof ShapelessCraftingRecipeDisplay shapeless && shapeless.ingredients().size() <= width * height;
    }

    /** The "Amounts" entry for {@code item} ({@code stick=128} or {@code minecraft:stick=128}), else "Amount". */
    int amountFor(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        for (String entry : this.amounts.getCurrentValue()) {
            int split = entry.indexOf('=');
            if (split <= 0) {
                continue;
            }
            Identifier key = Identifier.tryParse(entry.substring(0, split).trim());
            if (key != null && key.equals(id)) {
                try {
                    return Math.max(0, Integer.parseInt(entry.substring(split + 1).trim()));
                } catch (NumberFormatException ignored) {
                    return (int) this.getNumberValueBySettingName("Amount");
                }
            }
        }
        return (int) this.getNumberValueBySettingName("Amount");
    }

    private void notifyOnce(String text) {
        if (!text.equals(this.lastNotified)) {
            this.lastNotified = text;
            CraftUtil.notify(this.getName(), text);
        }
    }

    private void report(String text, boolean notify) {
        this.status = text;
        if (notify) {
            this.notifyOnce(text);
        }
    }
}
