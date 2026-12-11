package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.autogapple.BasicAutoGapple;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * New (Meteor parity, P0): eats from the offhand or hotbar when hunger or health is low.
 * <p>How it eats: selects the food slot, starts using it with {@code gameMode.useItem} (item use only, so it never
 * right-clicks the block or entity under the crosshair), and keeps vanilla from releasing it by cancelling
 * {@link EventStopUseItem} while the food is in use. Vanilla finishes the item by itself. Then it eats again if still
 * needed, or selects the previous slot ("Swap Back").
 * <p>Other modules: {@link #isEating()} lets auras and AutoGapple stand back while it eats. "Pause Baritone" pauses
 * an active goto through {@link PathingService} and resumes it afterwards (only if AutoEat paused it).
 * <p>Pressing a hotbar key while it eats hands control back: it stops without swapping and waits 2 s.
 */
public class AutoEat extends Module {
    private static final int OFFHAND = -2;
    private static final int NONE = -1;
    private static final int MANUAL_OVERRIDE_TICKS = 40;
    private static final int MAX_FAILED_STARTS = 3;

    private static boolean eating;

    private InteractionHand hand = InteractionHand.MAIN_HAND;
    private int eatSlot = NONE;
    private int previousSlot = NONE;
    private int cooldown;
    private int failedStarts;
    private boolean pausedPathing;

    public AutoEat() {
        super(ModuleCategory.ITEM, "AutoEat", "Eats the best food when you get hungry");
        this.registerSetting(new NumberSetting<Float>("Hunger", "Eats at or below this food level (20 is full)", 16.0F, 1.0F, 19.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Health", "Also eats at or below this many hearts (0 = off)", 0.0F, 0.0F, 10.0F, 0.5F));
        this.registerSetting(new ModeSetting("Prefer", "Which food to pick first", 0, "Saturation", "Nutrition"));
        this.registerSetting(new ItemListSetting("Blacklist", "Food that is never eaten",
                Items.ENCHANTED_GOLDEN_APPLE, Items.GOLDEN_APPLE, Items.CHORUS_FRUIT, Items.POISONOUS_POTATO, Items.PUFFERFISH,
                Items.CHICKEN, Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.SUSPICIOUS_STEW));
        this.registerSetting(new BooleanSetting("Swap Back", "Selects your previous slot again after eating", true));
        this.registerSetting(new BooleanSetting("Pause Baritone", "Pauses pathing while eating", true));
    }

    /** True while AutoEat is eating. KillAura, Nuker and AutoGapple should hold off. */
    public static boolean isEating() {
        return eating;
    }

    @Override
    public void onEnable() {
        this.cooldown = 0;
        this.failedStarts = 0;
    }

    @Override
    public void onDisable() {
        this.stop(true);
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }

        if (this.cooldown > 0) {
            this.cooldown--;
        }

        if (eating) {
            if (!player.isAlive()) {
                this.stop(false);
                return;
            }

            if (this.hand == InteractionHand.MAIN_HAND && player.getInventory().getSelectedSlot() != this.eatSlot) {
                // The player picked another slot: let them have it.
                this.stop(false);
                this.cooldown = MANUAL_OVERRIDE_TICKS;
                return;
            }

            if (player.isUsingItem()) {
                this.failedStarts = 0;
                return;
            }

            // Finished (or the server refused): eat the next one if still needed.
            int next = this.shouldEat(player) ? this.findFood(player) : NONE;
            if (next == NONE || this.failedStarts >= MAX_FAILED_STARTS) {
                this.stop(true);
                if (this.failedStarts >= MAX_FAILED_STARTS) {
                    this.cooldown = MANUAL_OVERRIDE_TICKS;
                }
                return;
            }
            this.start(player, next);
            return;
        }

        if (this.cooldown > 0 || mc.gui.screen() != null || player.isUsingItem() || BasicAutoGapple.isEating() || !this.shouldEat(player)) {
            return;
        }

        int food = this.findFood(player);
        if (food != NONE) {
            this.failedStarts = 0;
            this.start(player, food);
        }
    }

    /** Vanilla releases the use key every tick it is not held; keep eating instead. */
    @EventTarget
    public void onStopUseItem(EventStopUseItem event) {
        if (this.isEnabled() && eating && mc.player != null && mc.player.isUsingItem()) {
            event.setCancelled(true);
        }
    }

    private boolean shouldEat(LocalPlayer player) {
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
            return false;
        }

        boolean hungry = player.getFoodData().getFoodLevel() <= (int) this.getNumberValueBySettingName("Hunger");
        float hearts = this.getNumberValueBySettingName("Health");
        boolean hurt = hearts > 0.0F && player.getHealth() <= hearts * 2.0F;
        return hungry || hurt;
    }

    /** {@link #OFFHAND}, a hotbar slot (0-8), or {@link #NONE}. */
    private int findFood(LocalPlayer player) {
        boolean bySaturation = "Saturation".equals(this.getStringSettingValueByName("Prefer"));
        int best = NONE;
        float bestScore = 0.0F;

        float offhandScore = this.foodScore(player, player.getOffhandItem(), bySaturation);
        if (offhandScore > bestScore) {
            best = OFFHAND;
            bestScore = offhandScore;
        }

        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            float score = this.foodScore(player, inventory.getItem(slot), bySaturation);
            if (score > bestScore) {
                best = slot;
                bestScore = score;
            }
        }
        return best;
    }

    /** 0 when {@code stack} is not edible now or is blacklisted. */
    private float foodScore(LocalPlayer player, ItemStack stack, boolean bySaturation) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || !stack.has(DataComponents.CONSUMABLE) || !player.canEat(food.canAlwaysEat())) {
            return 0.0F;
        }

        ItemListSetting blacklist = (ItemListSetting) this.getSettingMap().get("Blacklist");
        if (blacklist.contains(stack.getItem())) {
            return 0.0F;
        }

        // Tie-break on the other value so the order is stable.
        return bySaturation
                ? food.saturation() * 100.0F + food.nutrition()
                : food.nutrition() * 100.0F + food.saturation();
    }

    private void start(LocalPlayer player, int food) {
        Inventory inventory = player.getInventory();
        if (food == OFFHAND) {
            this.hand = InteractionHand.OFF_HAND;
        } else {
            this.hand = InteractionHand.MAIN_HAND;
            if (inventory.getSelectedSlot() != food) {
                if (this.previousSlot == NONE) {
                    this.previousSlot = inventory.getSelectedSlot();
                }
                inventory.setSelectedSlot(food);
            }
            this.eatSlot = food;
        }

        if (!eating && this.getBooleanValueFromSettingName("Pause Baritone")) {
            PathingService pathing = PathingService.get();
            if (pathing.isAvailable() && pathing.status().isActive() && !pathing.isPaused()) {
                pathing.pause();
                this.pausedPathing = true;
            }
        }

        eating = true;
        mc.gameMode.useItem(player, this.hand);
        if (!player.isUsingItem()) {
            this.failedStarts++;
        }
    }

    private void stop(boolean swapBack) {
        if (swapBack && this.previousSlot != NONE && mc.player != null && this.getBooleanValueFromSettingName("Swap Back")) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }

        if (this.pausedPathing) {
            PathingService.get().resume();
            this.pausedPathing = false;
        }

        eating = false;
        this.previousSlot = NONE;
        this.eatSlot = NONE;
    }
}
