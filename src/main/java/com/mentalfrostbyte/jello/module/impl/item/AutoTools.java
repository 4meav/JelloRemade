package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Selects the best tool while mining, and the previous slot again when the attack key is released.
 * <p>Display name renamed AutoTools → AutoTool (Meteor parity); the class keeps its upstream name so the registry
 * and stub path are unchanged. Configs and binds saved as "AutoTools" need the legacy-name alias (prep/m3/NEEDS.md).
 * <p>Port notes:
 * <ul>
 *   <li>Upstream restored the slot on the LMB-release event; now on the first tick the attack key is up, so the mouse
 *       button numbering of the 26.3 SDL input does not matter.</li>
 *   <li>Tools in the main inventory are SWAPped into the least valuable hotbar slot (upstream {@code swapToolToHotbar}),
 *       respecting "Inv Mode" and the shared click throttle.</li>
 *   <li>New (Meteor parity): "Prefer" ranks a Fortune or Silk Touch tool first among tools that harvest the block;
 *       "Anti Break" skips tools with 10 or fewer uses left. Efficiency is counted as vanilla does.</li>
 *   <li>The synthetic {@code EventKeyPress(0, .., pos)} of Nuker/MinerTracker still selects a tool for {@code pos}.</li>
 * </ul>
 */
public class AutoTools extends Module {
    private static final int ANTI_BREAK_USES = 10;
    private int previousSlot = -1;

    public AutoTools() {
        super(ModuleCategory.ITEM, "AutoTool", "Picks the best tool when breaking blocks");
        this.addLegacyName("AutoTools");
        this.registerSetting(new ModeSetting("Inv Mode", "The way it will move tools in your inventory", 0, "Basic", "OpenInv", "FakeInv"));
        this.registerSetting(new ModeSetting("Prefer", "Enchantment preferred among tools that harvest the block", 0, "None", "Fortune", "Silk Touch"));
        this.registerSetting(new BooleanSetting("Anti Break", "Skips tools that are about to break", true));
        this.registerSetting(new BooleanSetting("Switch Back", "Selects your previous slot again when you stop mining", true));
    }

    @Override
    public void onDisable() {
        this.restoreSlot();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }

        if (mc.options.keyAttack.isDown() && mc.gui.screen() == null) {
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                this.selectBestTool(hit.getBlockPos());
            }
        } else if (this.previousSlot != -1) {
            if (this.getBooleanValueFromSettingName("Switch Back")) {
                this.restoreSlot();
            } else {
                this.previousSlot = -1;
            }
        }
    }

    /** Synthetic mining requests from other modules (Nuker, MinerTracker) carry the block position. */
    @EventTarget
    public void onKeyPress(EventKeyPress event) {
        if (this.isEnabled() && mc.player != null && event.getKey() == 0 && event.getBlockPos() != null) {
            this.selectBestTool(event.getBlockPos());
        }
    }

    public void selectBestTool(BlockPos pos) {
        if (mc.player.isCreative() || mc.player.isSpectator() || mc.player.isUsingItem()) {
            return;
        }

        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(mc.level, pos) < 0.0F) {
            return;
        }

        Inventory inventory = mc.player.getInventory();
        int best = this.findBestTool(inventory, state);
        int selected = inventory.getSelectedSlot();
        if (best == -1 || best == selected) {
            return;
        }

        if (best < Inventory.getSelectionSize()) {
            this.rememberSlot(selected);
            inventory.setSelectedSlot(best);
            return;
        }

        String invMode = this.getStringSettingValueByName("Inv Mode");
        if (ItemModuleUtil.ticksSinceClick() > 1 && ItemModuleUtil.canUseInventory(invMode)) {
            int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
            this.rememberSlot(selected);
            // Main-inventory indices 9-35 are also their InventoryMenu slot numbers.
            ItemModuleUtil.clickInventory(best, hotbar, ContainerInput.SWAP);
            inventory.setSelectedSlot(hotbar);
            if (ItemModuleUtil.MODE_FAKE_INV.equals(invMode)) {
                ItemModuleUtil.closeFakeInventory();
            }
        }
    }

    /**
     * Inventory index (0-35) of the best tool for {@code state}, or -1 when nothing beats bare hands. Ranking: harvests
     * the block (when the block needs the right tool for drops), then the "Prefer" enchantment, then mining speed.
     * The held item wins ties, then the hotbar, so equal tools never cause a switch or a swap.
     */
    private int findBestTool(Inventory inventory, BlockState state) {
        ResourceKey<Enchantment> preferred = switch (this.getStringSettingValueByName("Prefer")) {
            case "Fortune" -> Enchantments.FORTUNE;
            case "Silk Touch" -> Enchantments.SILK_TOUCH;
            default -> null;
        };
        boolean antiBreak = this.getBooleanValueFromSettingName("Anti Break");

        int selected = inventory.getSelectedSlot();
        int best = -1;
        double bestScore = 1.0;
        double heldScore = this.score(inventory.getItem(selected), state, preferred, antiBreak);
        if (heldScore > bestScore) {
            best = selected;
            bestScore = heldScore;
        }

        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            double score = index == selected ? -1.0 : this.score(inventory.getItem(index), state, preferred, antiBreak);
            if (score > bestScore) {
                best = index;
                bestScore = score;
            }
        }

        return best;
    }

    /** Ranking value of {@code stack} for {@code state}; -1 when it is no better than bare hands or about to break. */
    private double score(ItemStack stack, BlockState state, ResourceKey<Enchantment> preferred, boolean antiBreak) {
        if (stack.isEmpty() || (antiBreak && ItemModuleUtil.remainingDurability(stack) <= ANTI_BREAK_USES)) {
            return -1.0;
        }

        float speed = ItemModuleUtil.miningSpeed(stack, state);
        if (speed <= 1.0F) {
            return -1.0;
        }

        boolean harvests = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
        double score = speed;
        if (harvests && state.requiresCorrectToolForDrops()) {
            score += 10_000.0;
        }
        if (harvests && preferred != null && ItemModuleUtil.enchantLevel(stack, preferred) > 0) {
            score += 1_000.0;
        }
        return score;
    }

    private void rememberSlot(int selected) {
        if (this.previousSlot == -1) {
            this.previousSlot = selected;
        }
    }

    private void restoreSlot() {
        if (this.previousSlot != -1 && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        this.previousSlot = -1;
    }
}
