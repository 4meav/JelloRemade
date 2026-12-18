package com.mentalfrostbyte.jello.module.impl.item.craft;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Brews the chosen potion in an open brewing stand: fills the three bottle slots with water bottles (or bottles
 * already part-way along the chain), keeps blaze powder in the fuel slot, adds the next reagent each time a brew
 * finishes, and takes the finished potions out. Batches repeat while water bottles remain.
 * <p>The reagent chain comes from {@link BrewPlanner}. A batch is kept at one stage: bottles at another stage are
 * taken out and come back in a later batch, so a closed-and-reopened stand resumes where it was.
 */
public class AutoBrew extends Module {
    private static final int MIN_GAP = 2;
    private static final int BOTTLE_SLOTS = 3;
    private static final int INGREDIENT_SLOT = 3;
    private static final int FUEL_SLOT = 4;

    private int containerId = -1;
    private int ticksSinceAction;
    private boolean worked;
    private int finished;
    private String status = "Idle";
    private @Nullable String lastNotified;

    public AutoBrew() {
        super(ModuleCategory.ITEM, "AutoBrew", "Brews potions in an open brewing stand");
        this.registerSetting(new ModeSetting("Potion", "The potion to brew", BrewPlanner.NAMES.getFirst(), BrewPlanner.NAMES.toArray(String[]::new)));
        this.registerSetting(new ModeSetting("Type", "Bottle type of the result", 0, "Drinkable", "Splash", "Lingering"));
        this.registerSetting(new BooleanSetting("Close", "Closes the brewing stand when no water bottles are left", false));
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
        this.finished = 0;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }

        BrewingStandMenu menu = CraftUtil.openMenu(BrewingStandMenu.class);
        if (menu == null) {
            if (this.containerId != -1) {
                if (this.worked && !this.status.equals(JelloText.t("modtext.autobrew.done", "Done, brewed {0} potions", this.finished))) {
                    this.report(JelloText.t("modtext.autobrew.interrupted", "Interrupted: brewing stand closed"));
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

        BrewPlanner.Plan plan = BrewPlanner.plan(this.getStringSettingValueByName("Potion"), this.getStringSettingValueByName("Type"));
        if (plan == null) {
            this.report(JelloText.t("modtext.autobrew.unknown", "Unknown potion"));
            return;
        }

        if (this.step(menu, plan)) {
            this.ticksSinceAction = 0;
            this.worked = true;
        }
    }

    /** One action; true when a click was made. */
    private boolean step(BrewingStandMenu menu, BrewPlanner.Plan plan) {
        if (menu.getBrewingTicks() > 0) {
            this.status = "Brewing (" + (menu.getBrewingTicks() + 19) / 20 + "s)";
            return false;
        }

        int goal = plan.stages().size() - 1;

        // 1. Finished potions and foreign bottles out; find the batch stage (the lowest stage present).
        int batch = Integer.MAX_VALUE;
        for (int i = 0; i < BOTTLE_SLOTS; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack.isEmpty()) {
                continue;
            }
            int stage = plan.stageOf(stack);
            if (stage == goal || stage == -1) {
                if (!ItemModuleUtil.canFit(stack)) {
                    this.report(JelloText.t("modtext.autobrew.full", "Inventory full"));
                    return false;
                }
                if (stage == goal) {
                    this.finished++;
                }
                CraftUtil.quickMove(menu, i);
                return true;
            }
            batch = Math.min(batch, stage);
        }

        // 2. Mixed stages (after an interruption): bottles ahead of the batch wait for a later batch.
        for (int i = 0; i < BOTTLE_SLOTS && batch != Integer.MAX_VALUE; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty() && plan.stageOf(stack) != batch && ItemModuleUtil.canFit(stack)) {
                CraftUtil.quickMove(menu, i);
                return true;
            }
        }

        // 3. A reagent that does not belong to this batch's next step comes out.
        Slot ingredient = menu.getSlot(INGREDIENT_SLOT);
        Item needed = batch != Integer.MAX_VALUE ? plan.reagents().get(batch) : null;
        if (ingredient.hasItem() && !ingredient.getItem().is(needed) && ItemModuleUtil.canFit(ingredient.getItem())) {
            CraftUtil.quickMove(menu, INGREDIENT_SLOT);
            return true;
        }

        // 4. Fill empty bottle slots: same stage as the batch, or the furthest-along stage available for a new batch.
        int fill = batch != Integer.MAX_VALUE ? batch : this.bestStartStage(menu, plan, goal);
        if (fill != -1 && !ingredient.hasItem()) {
            for (int i = 0; i < BOTTLE_SLOTS; i++) {
                if (!menu.getSlot(i).hasItem()) {
                    int stage = fill;
                    int source = CraftUtil.findPlayerSlot(menu, stack -> plan.stageOf(stack) == stage && stack.getCount() == 1);
                    if (source != -1 && CraftUtil.moveStack(menu, source, i)) {
                        return true;
                    }
                    break;
                }
            }
        }

        if (batch == Integer.MAX_VALUE) {
            if (fill == -1) {
                this.finish();
            }
            return false;
        }

        // 5. Fuel: blaze powder (anything with the brewing fuel component) once the stand has none left.
        Slot fuel = menu.getSlot(FUEL_SLOT);
        if (menu.getFuel() <= 0 && !fuel.hasItem()) {
            int source = CraftUtil.findPlayerSlot(menu, stack -> stack.has(DataComponents.BREWING_FUEL));
            if (source == -1) {
                this.report(JelloText.t("modtext.autobrew.noBlaze", "No blaze powder for fuel"));
                return false;
            }
            return CraftUtil.moveOne(menu, source, FUEL_SLOT);
        }

        // 6. The next reagent, one item per brew.
        if (!ingredient.hasItem()) {
            int source = CraftUtil.findPlayerSlot(menu, stack -> stack.is(needed));
            if (source == -1) {
                this.report(JelloText.t("modtext.autobrew.missing", "Missing {0}", CraftUtil.name(needed)));
                return false;
            }
            if (CraftUtil.moveOne(menu, source, INGREDIENT_SLOT)) {
                this.status = "Adding " + CraftUtil.name(needed);
                this.notifyOnce("Brewing " + this.getStringSettingValueByName("Potion") + ": adding " + CraftUtil.name(needed));
                return true;
            }
        }
        return false;
    }

    /** The highest unfinished stage with a bottle in the inventory, -1 when there is none. */
    private int bestStartStage(BrewingStandMenu menu, BrewPlanner.Plan plan, int goal) {
        int best = -1;
        for (Slot slot : menu.slots) {
            if (CraftUtil.isPlayerSlot(slot) && slot.hasItem()) {
                int stage = plan.stageOf(slot.getItem());
                if (stage >= 0 && stage < goal && stage > best) {
                    best = stage;
                }
            }
        }
        return best;
    }

    private void finish() {
        if (this.finished > 0 || this.worked) {
            this.report(JelloText.t("modtext.autobrew.done", "Done, brewed {0} potions", this.finished));
            if (this.getBooleanValueFromSettingName("Close")) {
                mc.player.closeContainer();
            }
        } else {
            this.report(JelloText.t("modtext.autobrew.noWater", "No water bottles"));
        }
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
