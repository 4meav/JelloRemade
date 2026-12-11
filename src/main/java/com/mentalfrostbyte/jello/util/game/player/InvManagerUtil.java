package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;

/**
 * Inventory slot queries, item scoring and container clicks (22 dependents upstream). C4 facade.
 * <p>Slot numbers are {@code InventoryMenu} slots, as upstream: 5-8 armor, 9-35 main, 36-44 hotbar, 45 offhand.
 * <p>26.3 rules for lane D:
 * <ul>
 *   <li>Every click goes through {@code mc.gameMode.handleContainerInput(containerId, slot, button, ContainerInput, player)}
 *       (26.3 names: {@code ClickType} → {@link ContainerInput}, {@code windowClick}/{@code handleInventoryMouseClick} →
 *       {@code handleContainerInput}). It sends stateId and HashedStacks; never build {@code ServerboundContainerClickPacket}.</li>
 *   <li>{@code SwordItem/ToolItem/ArmorItem/PotionItem} checks → data components ({@code WEAPON}, {@code TOOL},
 *       {@code EQUIPPABLE}, {@code POTION_CONTENTS}), item tags and attribute modifiers. Enchantments are
 *       {@code Holder<Enchantment>} looked up through the registry access.</li>
 *   <li>{@code mc.player.container} → {@code inventoryMenu}; {@code openContainer} → {@code containerMenu};
 *       {@code inventory.currentItem} → {@code getInventory().getSelectedSlot()/setSelectedSlot()}.</li>
 *   <li>FakeInv/OpenInv modes reduce to "only click while the inventory screen is open" vs "click anyway"; the
 *       1.11- OPEN_INVENTORY status packet is gone.</li>
 * </ul>
 */
public class InvManagerUtil implements MinecraftUtil {

	public static boolean isSlotEmpty(int slotIndex) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Value weight of an item for hotbar placement (sword 2, tools 1.5, blocks/potions 1, food 0.5, ...); -1 for null. */
	public static float getItemUseMultiplier(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Hotbar slot (0-8) → weight; the selected slot counts double. */
	public static HashMap<Integer, Float> getItemUseMultipliers() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Despite the name, returns the hotbar slot with the LOWEST weight (where a new tool goes). Kept as upstream. */
	public static int getSlotWithHighestItemUseMultiplier() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** SWAPs inventory {@code slot} into the least valuable hotbar slot; returns that hotbar slot. */
	public static int swapToolToHotbar(int slot) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Inventory slot (9-44) holding the biggest stack of any of {@code items}; -1 if none. */
	public static int findItemInContainer(Item... items) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Drops the whole stack in {@code slot} (THROW, button 1). */
	public static void clickSlot(int slot) {
		clickInventory(slot, 1, ContainerInput.THROW);
	}

	public static boolean isPotionItem(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static ItemStack getItemInSlot(int slotIndex) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * First empty hotbar slot, else 0.
	 * TODO(D): upstream compared against {@code null} (never true for ItemStack), so it always returned 0. Use isEmpty().
	 */
	public static int isHotbarEmpty() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Slot (9-44, despite the name) of the fastest tool for {@code state}, or of the strongest weapon when
	 * {@code state} is null; -1 when nothing beats bare hands.
	 */
	public static int findBestToolFromHotbarSlotForBlock(BlockState state) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Hotbar slot (0-8) holding the biggest stack of any of {@code items}; -1 if none. */
	public static int getSlotWithMaxItemCount(Item... items) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Inventory slot (9-44) holding the biggest stack of {@code item}; -1 if none. */
	public static int findItemSlot(Item item) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Armor points + Protection level; 0 for non-armor. */
	public static int getArmorProtectionValue(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Sum of {@link #getArmorProtectionValue} over the worn armor.
	 * TODO(D): upstream read {@code inventory.getStackInSlot(5..8)}, which are hotbar slots, not armor. Read the
	 * equipment slots instead.
	 */
	public static int getTotalArmorProtection(Player player) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when inventory slots 9-44 are all occupied. */
	public static boolean hasAllSlotsFilled() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isItemStackValid(ItemStack stack) {
		return stack != null && !stack.isEmpty();
	}

	/** Effects of a potion stack, or null for non-potions. */
	public static List<MobEffectInstance> getPotionEffects(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Potion with poison, instant damage, slowness or weakness. */
	public static boolean hasNegativePotionEffects(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Clicks through {@code handleContainerInput} (which applies the click locally and sends it with the state id and
	 * hashed stacks); returns the stack on the cursor after the click. Returns {@link ItemStack#EMPTY} without
	 * clicking when there is no game mode (not in a world). A {@code containerId} other than the open menu's is
	 * ignored by Minecraft, as on a vanilla client.
	 */
	public static ItemStack clickSlot(int containerId, int slotId, int usedButton, ContainerInput mode, Player entity) {
		if (mc.gameMode == null || entity == null) {
			return ItemStack.EMPTY;
		}
		mc.gameMode.handleContainerInput(containerId, slotId, usedButton, mode, entity);
		return entity.containerMenu.getCarried();
	}

	/**
	 * Same as {@link #clickSlot(int, int, int, ContainerInput, Player)}. {@code fixed} selected upstream's hand-built
	 * ViaVersion packet; it is ignored on 26.x (one protocol, and the packet is never built by hand).
	 */
	public static ItemStack clickSlot(int containerId, int slotId, int usedButton, ContainerInput mode, Player entity, boolean fixed) {
		return clickSlot(containerId, slotId, usedButton, mode, entity);
	}

	/** SWAPs {@code slot} with hotbar slot {@code mouseButton} (40 = offhand). */
	public static void clickSlot(int slot, int mouseButton) {
		clickInventory(slot, mouseButton, ContainerInput.SWAP);
	}

	/** True when no other armor piece in slots 5-44 for the same equipment slot is stronger. */
	public static boolean isBestArmorPiece(ItemStack stack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when the stack in {@code slot} beats what is worn in its equipment slot. */
	public static boolean isArmor(int slot) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Upstream took an {@code ArmorItem}; 26.x armor is any stack whose EQUIPPABLE slot is HEAD. */
	public static boolean isHead(ItemStack armorPiece) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isChestplate(ItemStack armorPiece) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isLeggings(ItemStack armorPiece) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isBoots(ItemStack armorPiece) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@link #getArmorProtectionValue} of the stack in menu {@code slot}. */
	public static int getDamageReduceFromSlot(int slot) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static boolean isArmorStrongerThanSlot(ItemStack itemStack) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@code quickMove} ? QUICK_MOVE : THROW on {@code slotId} with {@code mouseButton}. */
	public static void clickSlot(int slotId, int mouseButton, boolean quickMove) {
		clickInventory(slotId, mouseButton, quickMove ? ContainerInput.QUICK_MOVE : ContainerInput.THROW);
	}

	/** A click in the player's own inventory menu (upstream {@code mc.player.container.windowId}). */
	private static void clickInventory(int slot, int button, ContainerInput mode) {
		if (mc.player != null) {
			clickSlot(mc.player.inventoryMenu.containerId, slot, button, mode, mc.player);
		}
	}

	/** Block item that scaffold may place (not in {@code BlockUtil.blocksToNotPlace}, no buttons/plants/doors/...). */
	public static boolean shouldPlaceItem(Item item) {
		throw new UnsupportedOperationException("TODO(D)");
	}
}
