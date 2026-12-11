package com.mentalfrostbyte.jello.module.impl.world.construct;

import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.function.Predicate;

/**
 * Tool and block lookup in the player's 36 main slots (0-8 hotbar, 9-35 main), and the two inventory actions the
 * builders take: selecting a hotbar slot and SWAPping a main-inventory stack into the hotbar (one container click
 * through lane D's {@link InvManagerUtil#clickSlot}).
 */
public final class ConstructInventory {
	public static final int HOTBAR_SIZE = Inventory.getSelectionSize();
	public static final int MAIN_SIZE = 36;
	/** {@link #toolFor}: mine with whatever is selected. */
	public static final int KEEP_SELECTED = -1;
	/** {@link #toolFor}: the block needs a tool and none is usable (missing, or at the durability limit). */
	public static final int NO_USABLE_TOOL = -2;

	private ConstructInventory() {
	}

	/** True when {@code stack} is not a damageable item, or still has more than {@code minDurability} uses left. */
	public static boolean usable(ItemStack stack, int minDurability) {
		return !stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > minDurability;
	}

	public static boolean isBlockOf(ItemStack stack, List<Block> blocks) {
		return !stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blocks.contains(blockItem.getBlock());
	}

	/** Torches that give full light (not redstone torches). */
	public static boolean isTorch(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof TorchBlock;
	}

	public static boolean isTool(ItemStack stack) {
		return stack.has(DataComponents.TOOL);
	}

	/** Slot of the first stack matching {@code filter}: the selected slot, then the hotbar, then the main inventory; -1 if none. */
	public static int find(LocalPlayer player, Predicate<ItemStack> filter) {
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		if (filter.test(inventory.getItem(selected))) {
			return selected;
		}
		for (int slot = 0; slot < MAIN_SIZE; slot++) {
			if (filter.test(inventory.getItem(slot))) {
				return slot;
			}
		}
		return -1;
	}

	public static int count(LocalPlayer player, Predicate<ItemStack> filter) {
		Inventory inventory = player.getInventory();
		int total = 0;
		for (int slot = 0; slot < MAIN_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (filter.test(stack)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	/**
	 * The slot to mine {@code state} with: the fastest usable stack that can harvest it, preferring the selected
	 * slot and then the hotbar on ties. {@link #KEEP_SELECTED} when no stack beats the bare hand (and the selected item
	 * may be worn); {@link #NO_USABLE_TOOL} when the block needs a correct tool and none is above {@code minDurability}.
	 * A selected tool at the durability limit is swapped for a stack that cannot be worn down.
	 */
	public static int toolFor(LocalPlayer player, BlockState state, int minDurability) {
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		boolean needsTool = state.requiresCorrectToolForDrops();
		int best = -1;
		float bestScore = 1.0F;
		for (int slot = 0; slot < MAIN_SIZE; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty() || !usable(stack, minDurability)) {
				continue;
			}
			if (needsTool && !stack.isCorrectToolForDrops(state)) {
				continue;
			}
			float score = stack.getDestroySpeed(state);
			if (score <= 1.0F) {
				continue;
			}
			score += (slot == selected ? 0.02F : 0.0F) + (slot < HOTBAR_SIZE ? 0.01F : 0.0F);
			if (score > bestScore) {
				best = slot;
				bestScore = score;
			}
		}
		if (best >= 0) {
			return best;
		}
		if (needsTool) {
			return NO_USABLE_TOOL;
		}
		if (!usable(inventory.getItem(selected), minDurability)) {
			for (int slot = 0; slot < HOTBAR_SIZE; slot++) {
				if (!inventory.getItem(slot).isDamageableItem()) {
					return slot;
				}
			}
		}
		return KEEP_SELECTED;
	}

	/**
	 * Hotbar slot a stack from the main inventory should be swapped into: an empty slot, else one holding something
	 * the builder does not use ({@code ours} false and not a tool), else one of its own blocks, else a tool. Ties go to
	 * the highest slot, and {@code avoid} (a slot about to be used) is skipped.
	 */
	public static int swapTarget(LocalPlayer player, Predicate<ItemStack> ours, int avoid) {
		Inventory inventory = player.getInventory();
		int best = HOTBAR_SIZE - 1;
		int bestScore = Integer.MAX_VALUE;
		for (int slot = HOTBAR_SIZE - 1; slot >= 0; slot--) {
			if (slot == avoid) {
				continue;
			}
			ItemStack stack = inventory.getItem(slot);
			int score = stack.isEmpty() ? 0 : isTool(stack) ? 3 : ours.test(stack) ? 2 : 1;
			if (score < bestScore) {
				best = slot;
				bestScore = score;
			}
		}
		return best;
	}

	/** SWAPs main-inventory slot {@code mainSlot} (9-35) with hotbar slot {@code hotbarSlot}. Only valid with no container open. */
	public static void swapIntoHotbar(LocalPlayer player, int mainSlot, int hotbarSlot) {
		// InventoryMenu slots 9-35 are the main inventory, the same numbers as Inventory indices.
		InvManagerUtil.clickSlot(player.inventoryMenu.containerId, mainSlot, hotbarSlot, ContainerInput.SWAP, player);
	}

	/** Selects {@code hotbarSlot} and tells the server now, so a dig sent this tick uses the new item. */
	public static void select(LocalPlayer player, int hotbarSlot) {
		if (player.getInventory().getSelectedSlot() != hotbarSlot) {
			player.getInventory().setSelectedSlot(hotbarSlot);
			player.connection.send(new ServerboundSetCarriedItemPacket(hotbarSlot));
		}
	}

	/** True when clicks in the player's own inventory menu are valid (no chest or other container open). */
	public static boolean canClick(LocalPlayer player) {
		return player.containerMenu == player.inventoryMenu && !player.isCreative();
	}
}
