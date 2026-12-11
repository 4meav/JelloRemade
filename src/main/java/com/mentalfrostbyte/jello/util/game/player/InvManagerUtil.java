package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Inventory slot queries, item scoring and container clicks (22 dependents upstream). C4 facade.
 * <p>Item scoring delegates to M3's {@link ItemModuleUtil}, so every lane ranks weapons, tools and armor the same way.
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
		return getItemInSlot(slotIndex).isEmpty();
	}

	/** Value weight of an item for hotbar placement (sword 2, tools 1.5, blocks/potions 1, food 0.5, ...); -1 for null. */
	public static float getItemUseMultiplier(ItemStack itemStack) {
		return itemStack == null ? -1.0F : ItemModuleUtil.hotbarWeight(itemStack);
	}

	/** Hotbar slot (0-8) → weight; the selected slot counts double. */
	public static HashMap<Integer, Float> getItemUseMultipliers() {
		HashMap<Integer, Float> multipliers = new HashMap<>();
		Inventory inventory = mc.player.getInventory();
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			float weight = getItemUseMultiplier(inventory.getItem(slot)) * (slot == inventory.getSelectedSlot() ? 2.0F : 1.0F);
			multipliers.put(slot, weight);
		}
		return multipliers;
	}

	/** Despite the name, returns the hotbar slot with the LOWEST weight (where a new tool goes). Kept as upstream. */
	public static int getSlotWithHighestItemUseMultiplier() {
		return ItemModuleUtil.leastValuableHotbarSlot();
	}

	/** SWAPs inventory {@code slot} into the least valuable hotbar slot; returns that hotbar slot. */
	public static int swapToolToHotbar(int slot) {
		int hotbarSlot = getSlotWithHighestItemUseMultiplier();
		clickInventory(slot, hotbarSlot, ContainerInput.SWAP);
		return hotbarSlot;
	}

	/** Inventory slot (9-44) holding the biggest stack of any of {@code items}; -1 if none. */
	public static int findItemInContainer(Item... items) {
		int bestSlot = -1;
		int highestCount = 0;
		for (int slot = 44; slot >= 9; slot--) {
			ItemStack stack = getItemInSlot(slot);
			if (!stack.isEmpty() && stack.getCount() > highestCount && isAnyOf(stack, items)) {
				bestSlot = slot;
				highestCount = stack.getCount();
			}
		}
		return bestSlot;
	}

	/** Drops the whole stack in {@code slot} (THROW, button 1). */
	public static void clickSlot(int slot) {
		clickInventory(slot, 1, ContainerInput.THROW);
	}

	/** Drinkable, splash or lingering potion (upstream {@code PotionItem}; tipped arrows are not potions). */
	public static boolean isPotionItem(ItemStack itemStack) {
		return itemStack != null
				&& (itemStack.is(Items.POTION) || itemStack.is(Items.SPLASH_POTION) || itemStack.is(Items.LINGERING_POTION));
	}

	/** Stack in {@code InventoryMenu} slot {@code slotIndex}. */
	public static ItemStack getItemInSlot(int slotIndex) {
		return mc.player.inventoryMenu.getSlot(slotIndex).getItem();
	}

	/**
	 * First empty hotbar slot, else 0.
	 * <p>Bug fixed: upstream compared against {@code null} (never true for an ItemStack), so it always returned 0.
	 */
	public static int isHotbarEmpty() {
		Inventory inventory = mc.player.getInventory();
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			if (inventory.getItem(slot).isEmpty()) {
				return slot;
			}
		}
		return 0;
	}

	/**
	 * Slot (9-44, despite the name) of the fastest tool for {@code state}, or of the strongest weapon when
	 * {@code state} is null; -1 when nothing beats bare hands. Scores come from {@link ItemModuleUtil} (mining speed
	 * with Efficiency, sword attack damage with Sharpness), as AutoTool and InventoryTweaks use them.
	 */
	public static int findBestToolFromHotbarSlotForBlock(BlockState state) {
		int bestSlot = -1;
		float bestScore = 1.0F;
		for (int slot = 44; slot >= 9; slot--) {
			ItemStack stack = getItemInSlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			float score;
			if (state == null) {
				if (!stack.is(ItemTags.SWORDS)) {
					continue;
				}
				score = ItemModuleUtil.weaponScore(stack);
			} else {
				score = ItemModuleUtil.miningSpeed(stack, state);
			}
			if (score > bestScore) {
				bestSlot = slot;
				bestScore = score;
			}
		}
		return bestSlot;
	}

	/** Hotbar slot (0-8) holding the biggest stack of any of {@code items}; -1 if none. */
	public static int getSlotWithMaxItemCount(Item... items) {
		Inventory inventory = mc.player.getInventory();
		int bestSlot = -1;
		int maxCount = 0;
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty() && stack.getCount() > maxCount && isAnyOf(stack, items)) {
				bestSlot = slot;
				maxCount = stack.getCount();
			}
		}
		return bestSlot;
	}

	/** Inventory slot (9-44) holding the biggest stack of {@code item}; -1 if none. */
	public static int findItemSlot(Item item) {
		return findItemInContainer(item);
	}

	/**
	 * Armor points + Protection level; 0 for non-armor. Comparisons between pieces ({@link #isBestArmorPiece},
	 * {@link #isArmorStrongerThanSlot}) use {@link ItemModuleUtil#armorScore}, which also counts toughness.
	 */
	public static int getArmorProtectionValue(ItemStack itemStack) {
		EquipmentSlot slot = itemStack == null ? null : ItemModuleUtil.armorSlot(itemStack);
		if (slot == null) {
			return 0;
		}
		ItemAttributeModifiers modifiers = itemStack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		int armor = (int) modifiers.compute(Attributes.ARMOR, 0.0, slot);
		return armor <= 0 ? 0 : armor + ItemModuleUtil.enchantLevel(itemStack, Enchantments.PROTECTION);
	}

	/**
	 * Sum of {@link #getArmorProtectionValue} over the worn armor.
	 * <p>Bug fixed: upstream read {@code inventory.getStackInSlot(5..8)}, which are hotbar slots, not armor.
	 */
	public static int getTotalArmorProtection(Player player) {
		int total = 0;
		for (EquipmentSlot slot : ItemModuleUtil.ARMOR_SLOTS) {
			total += getArmorProtectionValue(player.getItemBySlot(slot));
		}
		return total;
	}

	/** True when inventory slots 9-44 are all occupied. */
	public static boolean hasAllSlotsFilled() {
		for (int slot = 9; slot < 45; slot++) {
			if (!mc.player.inventoryMenu.getSlot(slot).hasItem()) {
				return false;
			}
		}
		return true;
	}

	public static boolean isItemStackValid(ItemStack stack) {
		return stack != null && !stack.isEmpty();
	}

	/** Effects of a potion stack, or null for non-potions. */
	public static List<MobEffectInstance> getPotionEffects(ItemStack itemStack) {
		if (!isPotionItem(itemStack)) {
			return null;
		}
		List<MobEffectInstance> effects = new ArrayList<>();
		itemStack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects().forEach(effects::add);
		return effects;
	}

	/** Potion with poison, instant damage, slowness or weakness. */
	public static boolean hasNegativePotionEffects(ItemStack itemStack) {
		List<MobEffectInstance> effects = getPotionEffects(itemStack);
		if (effects == null) {
			return false;
		}
		for (MobEffectInstance effect : effects) {
			if (effect.is(MobEffects.POISON) || effect.is(MobEffects.INSTANT_DAMAGE)
					|| effect.is(MobEffects.SLOWNESS) || effect.is(MobEffects.WEAKNESS)) {
				return true;
			}
		}
		return false;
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
		EquipmentSlot slot = stack == null ? null : ItemModuleUtil.armorSlot(stack);
		if (slot == null || getArmorProtectionValue(stack) <= 0) {
			return false;
		}
		float score = ItemModuleUtil.armorScore(stack);
		for (int menuSlot = 5; menuSlot < 45; menuSlot++) {
			ItemStack other = getItemInSlot(menuSlot);
			if (!other.isEmpty() && ItemModuleUtil.armorSlot(other) == slot && ItemModuleUtil.armorScore(other) > score) {
				return false;
			}
		}
		return true;
	}

	/** True when the stack in {@code slot} beats what is worn in its equipment slot. */
	public static boolean isArmor(int slot) {
		return isArmorStrongerThanSlot(getItemInSlot(slot));
	}

	/** Upstream took an {@code ArmorItem}; 26.x armor is any stack whose EQUIPPABLE slot is HEAD. */
	public static boolean isHead(ItemStack armorPiece) {
		return ItemModuleUtil.armorSlot(armorPiece) == EquipmentSlot.HEAD;
	}

	public static boolean isChestplate(ItemStack armorPiece) {
		return ItemModuleUtil.armorSlot(armorPiece) == EquipmentSlot.CHEST;
	}

	public static boolean isLeggings(ItemStack armorPiece) {
		return ItemModuleUtil.armorSlot(armorPiece) == EquipmentSlot.LEGS;
	}

	public static boolean isBoots(ItemStack armorPiece) {
		return ItemModuleUtil.armorSlot(armorPiece) == EquipmentSlot.FEET;
	}

	/** {@link #getArmorProtectionValue} of the stack in menu {@code slot}. */
	public static int getDamageReduceFromSlot(int slot) {
		return getArmorProtectionValue(getItemInSlot(slot));
	}

	/** True when {@code itemStack} is armor that scores higher than what is worn in its slot. */
	public static boolean isArmorStrongerThanSlot(ItemStack itemStack) {
		EquipmentSlot slot = itemStack == null ? null : ItemModuleUtil.armorSlot(itemStack);
		if (slot == null || getArmorProtectionValue(itemStack) <= 0) {
			return false;
		}
		return ItemModuleUtil.armorScore(itemStack) > ItemModuleUtil.armorScore(getItemInSlot(ItemModuleUtil.armorMenuSlot(slot)));
	}

	/** {@code quickMove} ? QUICK_MOVE : THROW on {@code slotId} with {@code mouseButton}. */
	public static void clickSlot(int slotId, int mouseButton, boolean quickMove) {
		clickInventory(slotId, mouseButton, quickMove ? ContainerInput.QUICK_MOVE : ContainerInput.THROW);
	}

	private static boolean isAnyOf(ItemStack stack, Item... items) {
		for (Item item : items) {
			if (stack.is(item)) {
				return true;
			}
		}
		return false;
	}

	/** A click in the player's own inventory menu (upstream {@code mc.player.container.windowId}). */
	private static void clickInventory(int slot, int button, ContainerInput mode) {
		if (mc.player != null) {
			clickSlot(mc.player.inventoryMenu.containerId, slot, button, mode, mc.player);
		}
	}

	/** Block item that scaffold may place (not in {@code BlockUtil.blocksToNotPlace}, no buttons/plants/doors/...). Same rule as {@link ItemModuleUtil#isPlaceableBlock}. */
	public static boolean shouldPlaceItem(Item item) {
		return ItemModuleUtil.isPlaceableBlock(item.getDefaultInstance());
	}
}
