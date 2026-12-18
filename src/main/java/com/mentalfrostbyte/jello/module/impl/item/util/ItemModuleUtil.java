package com.mentalfrostbyte.jello.module.impl.item.util;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.tracker.PlayerStateTracker;
import com.mentalfrostbyte.jello.util.game.player.tracker.SlotChangeTracker;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Lane M3's shared inventory helpers: clicks, the Basic/OpenInv/FakeInv rules, and 26.x item scoring (components,
 * attributes and enchantment holders instead of {@code ArmorItem}/{@code SwordItem}/{@code ToolItem}).
 * <p>Every container click goes through {@link #click}, i.e. lane D's {@code InvManagerUtil.clickSlot}, which calls
 * {@code MultiPlayerGameMode#handleContainerInput} (26.3's name for {@code handleInventoryMouseClick}): it predicts the
 * click locally and sends the state id and hashed stacks. No module in this lane builds
 * {@code ServerboundContainerClickPacket} itself.
 * <p>Slot numbers called "menu slot" are {@link InventoryMenu} slots (5-8 armor, 9-35 main, 36-44 hotbar,
 * 45 offhand), as upstream. "Inventory index" means a {@link Inventory} index (0-8 hotbar, 9-35 main, 36-39 armor
 * feet→head, 40 offhand).
 */
public final class ItemModuleUtil {
    public static final String MODE_BASIC = "Basic";
    public static final String MODE_OPEN_INV = "OpenInv";
    public static final String MODE_FAKE_INV = "FakeInv";

    /** Humanoid armor slots in upstream's equip order. */
    public static final List<EquipmentSlot> ARMOR_SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private static final Minecraft mc = Minecraft.getInstance();

    private ItemModuleUtil() {
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Click rules

    /** True when no other container is open, so clicks on menu 0 (the player's inventory) are valid. */
    public static boolean isInventoryMenuOpen() {
        LocalPlayer player = mc.player;
        return player != null && player.containerMenu == player.inventoryMenu;
    }

    public static boolean isInventoryScreenOpen() {
        return mc.gui.screen() instanceof InventoryScreen;
    }

    /**
     * Whether an inventory module may click in the player's own inventory now, following Sigma's "Mode"/"Inv Mode"
     * values. Basic and FakeInv: with no screen, the chat or the inventory screen open (upstream's rule). OpenInv:
     * only while the inventory screen is open. Never while another container is open, in creative or as a spectator.
     * <p>FakeInv used to send the 1.11- "open inventory" status packet; that packet is gone, so FakeInv only differs
     * by {@link #closeFakeInventory()} after a batch of clicks.
     */
    public static boolean canUseInventory(String invMode) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || player.isCreative() || player.isSpectator() || !isInventoryMenuOpen()) {
            return false;
        }

        Screen screen = mc.gui.screen();
        if (MODE_OPEN_INV.equals(invMode)) {
            return screen instanceof InventoryScreen;
        }
        return screen == null || screen instanceof InventoryScreen || screen instanceof ChatScreen;
    }

    /** FakeInv: tells the server the inventory is closed again, as closing the screen would. No-op with the screen open. */
    public static void closeFakeInventory() {
        if (mc.getConnection() != null && mc.player != null && !isInventoryScreenOpen()) {
            mc.getConnection().send(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
        }
    }

    /** Ticks since the last container click: the throttle every inventory module shares (upstream {@code playerTracker.getMode()}). */
    public static int ticksSinceClick() {
        PlayerStateTracker tracker = Client.getInstance().playerTracker;
        return tracker == null ? Integer.MAX_VALUE : tracker.getTicksSinceInventoryClick();
    }

    /** Ms since the server last set an inventory-menu slot (AutoArmor "Fake Items"). Never-set slots count as old. */
    public static long millisSinceServerSetSlot(int menuSlot) {
        SlotChangeTracker tracker = Client.getInstance().slotChangeTracker;
        return tracker == null ? Long.MAX_VALUE : tracker.getMillisSinceChange(menuSlot);
    }

    /**
     * One click in {@code containerId}: lane D's {@link InvManagerUtil#clickSlot(int, int, int, ContainerInput,
     * net.minecraft.world.entity.player.Player)}, which goes through {@code gameMode.handleContainerInput} (state id +
     * hashed stacks). The only place M3 clicks.
     */
    public static void click(int containerId, int slot, int button, ContainerInput input) {
        if (mc.gameMode != null && mc.player != null) {
            InvManagerUtil.clickSlot(containerId, slot, button, input, mc.player);
        }
    }

    /** One click in the player's own inventory menu. */
    public static void clickInventory(int menuSlot, int button, ContainerInput input) {
        if (mc.player != null) {
            click(mc.player.inventoryMenu.containerId, menuSlot, button, input);
        }
    }

    /** SWAPs {@code menuSlot} of {@code menu} with hotbar slot {@code hotbarOrOffhand} (0-8), or the offhand (40). */
    public static void swap(AbstractContainerMenu menu, int menuSlot, int hotbarOrOffhand) {
        click(menu.containerId, menuSlot, hotbarOrOffhand, ContainerInput.SWAP);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Slot mapping

    /** InventoryMenu slot of an inventory index: hotbar 0-8 → 36-44, main 9-35 → 9-35, armor 36-39 → 8-5, offhand 40 → 45. */
    public static int inventoryIndexToMenuSlot(int index) {
        if (index >= 0 && index < Inventory.getSelectionSize()) {
            return InventoryMenu.USE_ROW_SLOT_START + index;
        } else if (index >= Inventory.getSelectionSize() && index < Inventory.INVENTORY_SIZE) {
            return index;
        } else if (index >= Inventory.INVENTORY_SIZE && index < Inventory.INVENTORY_SIZE + 4) {
            return InventoryMenu.ARMOR_SLOT_END - 1 - (index - Inventory.INVENTORY_SIZE);
        } else {
            return index == Inventory.SLOT_OFFHAND ? InventoryMenu.SHIELD_SLOT : -1;
        }
    }

    /** The slot of {@code menu} backed by player inventory index {@code inventoryIndex}; -1 if the menu has none. */
    public static int findMenuSlot(AbstractContainerMenu menu, int inventoryIndex) {
        Inventory inventory = mc.player.getInventory();
        for (Slot slot : menu.slots) {
            if (slot.container == inventory && slot.getContainerSlot() == inventoryIndex) {
                return slot.index;
            }
        }
        return -1;
    }

    /** InventoryMenu slot of a worn armor piece: HEAD 5, CHEST 6, LEGS 7, FEET 8 (upstream {@code 8 - type.getIndex()}). */
    public static int armorMenuSlot(EquipmentSlot slot) {
        return InventoryMenu.ARMOR_SLOT_END - 1 - slot.getIndex();
    }

    /** True when {@code stack} can go somewhere in inventory indices 0-35 (an empty slot or a stack with room). */
    public static boolean canFit(ItemStack stack) {
        Inventory inventory = mc.player.getInventory();
        return inventory.getFreeSlot() != -1 || inventory.getSlotWithRemainingSpace(stack) != -1;
    }

    /**
     * Hotbar slot (0-8) where a fetched item does the least harm: the lowest weight from {@link #hotbarWeight}, with the
     * selected slot counting double, ties going to the higher slot (upstream {@code getSlotWithHighestItemUseMultiplier},
     * which despite its name returned the lowest).
     */
    public static int leastValuableHotbarSlot() {
        Inventory inventory = mc.player.getInventory();
        int best = Inventory.getSelectionSize() - 1;
        float bestWeight = Float.MAX_VALUE;
        for (int slot = Inventory.getSelectionSize() - 1; slot >= 0; slot--) {
            float weight = hotbarWeight(inventory.getItem(slot)) * (slot == inventory.getSelectedSlot() ? 2.0F : 1.0F);
            if (weight < bestWeight) {
                best = slot;
                bestWeight = weight;
            }
        }
        return best;
    }

    /** Upstream {@code getItemUseMultiplier}: weapon 2, tools/buckets/compass/bow 1.5, blocks/potions/pearls/golden apples 1, food 0.5, eggs/snowballs 0.25. */
    public static float hotbarWeight(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0.0F;
        } else if (stack.is(ItemTags.SWORDS)) {
            return 2.0F;
        } else if (stack.has(DataComponents.TOOL) || stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET) || stack.is(Items.LAVA_BUCKET)
                || stack.is(Items.COMPASS) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW)) {
            return 1.5F;
        } else if (stack.has(DataComponents.POTION_CONTENTS) || stack.getItem() instanceof BlockItem) {
            return 1.0F;
        } else if (stack.has(DataComponents.FOOD)) {
            return stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE) ? 1.0F : 0.5F;
        } else if (stack.is(Items.ENDER_PEARL)) {
            return 1.0F;
        } else {
            return stack.is(Items.EGG) || stack.is(Items.SNOWBALL) ? 0.25F : 0.0F;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Item scoring

    /** Level of {@code enchantment} on {@code stack}; 0 without a level (enchantments are data-driven holders on 26.x). */
    public static int enchantLevel(ItemStack stack, ResourceKey<Enchantment> enchantment) {
        if (stack.isEmpty() || mc.level == null) {
            return 0;
        }
        return mc.level.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT)
                .get(enchantment)
                .map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, stack))
                .orElse(0);
    }

    /** Humanoid armor slot {@code stack} equips into (elytra: CHEST), or null. Heads and pumpkins count; score them with {@link #armorScore}. */
    public static @Nullable EquipmentSlot armorSlot(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR ? equippable.slot() : null;
    }

    public static boolean isElytra(ItemStack stack) {
        return stack.has(DataComponents.GLIDER) && armorSlot(stack) == EquipmentSlot.CHEST;
    }

    /** An elytra that can still glide (vanilla refuses one whose next damage breaks it). */
    public static boolean isUsableElytra(ItemStack stack) {
        return isElytra(stack) && !stack.nextDamageWillBreak();
    }

    /**
     * Armor value of {@code stack} in its own slot: armor points + toughness / 2 + Protection level. Upstream used
     * armor points + Protection; toughness is added so netherite beats diamond. 0 for anything without armor points
     * (heads, carved pumpkins, elytra).
     */
    public static float armorScore(ItemStack stack) {
        EquipmentSlot slot = armorSlot(stack);
        if (slot == null) {
            return 0.0F;
        }

        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        double armor = modifiers.compute(Attributes.ARMOR, 0.0, slot);
        if (armor <= 0.0) {
            return 0.0F;
        }

        double toughness = modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
        return (float) (armor + toughness / 2.0 + enchantLevel(stack, Enchantments.PROTECTION));
    }

    public static boolean hasBindingCurse(ItemStack stack) {
        return enchantLevel(stack, Enchantments.BINDING_CURSE) > 0;
    }

    /**
     * Melee value: main-hand attack damage + 1.25 per Sharpness level + 0.01 per Fire Aspect level (upstream
     * {@code InvManager.calculateItemDamageBonus} weights; it also added tool durability, which made a fresh shovel
     * "stronger" than a used one).
     */
    public static float weaponScore(ItemStack stack) {
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        double damage = modifiers.compute(Attributes.ATTACK_DAMAGE, 0.0, EquipmentSlot.MAINHAND);
        return (float) (damage + enchantLevel(stack, Enchantments.SHARPNESS) * 1.25 + enchantLevel(stack, Enchantments.FIRE_ASPECT) * 0.01);
    }

    /** Mining speed on {@code state} including Efficiency as vanilla applies it (level² + 1 once the tool is effective). */
    public static float miningSpeed(ItemStack stack, BlockState state) {
        float speed = stack.getDestroySpeed(state);
        if (speed > 1.0F) {
            int efficiency = enchantLevel(stack, Enchantments.EFFICIENCY);
            if (efficiency > 0) {
                speed += efficiency * efficiency + 1;
            }
        }
        return speed;
    }

    /** Remaining uses before {@code stack} breaks; {@code Integer.MAX_VALUE} for undamageable items. */
    public static int remainingDurability(ItemStack stack) {
        return stack.isDamageableItem() ? stack.getMaxDamage() - stack.getDamageValue() : Integer.MAX_VALUE;
    }

    /**
     * True when nothing in the inventory hits harder than {@code stack} (upstream {@code InvManager.method16431}). With
     * {@code swordsOnly} (InvManager "Sword") only swords compete and only a sword can be best.
     */
    public static boolean isBestWeapon(ItemStack stack, boolean swordsOnly) {
        if (swordsOnly && !stack.is(ItemTags.SWORDS)) {
            return false;
        }

        float score = weaponScore(stack);
        Inventory inventory = mc.player.getInventory();
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack other = inventory.getItem(index);
            if (other != stack && !other.isEmpty() && (!swordsOnly || other.is(ItemTags.SWORDS)) && weaponScore(other) > score) {
                return false;
            }
        }
        return true;
    }

    /** Pickaxe, axe, shovel or hoe: true when no tool of the same kind in the inventory is better (upstream method16442/16444/isHoe). */
    public static boolean isBestToolOfKind(ItemStack stack) {
        TagKey<Item> kind = toolKind(stack);
        if (kind == null) {
            return false;
        }

        float score = toolKindScore(stack, kind);
        Inventory inventory = mc.player.getInventory();
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack other = inventory.getItem(index);
            if (other != stack && other.is(kind) && toolKindScore(other, kind) > score) {
                return false;
            }
        }
        return true;
    }

    public static @Nullable TagKey<Item> toolKind(ItemStack stack) {
        if (stack.is(ItemTags.PICKAXES)) {
            return ItemTags.PICKAXES;
        } else if (stack.is(ItemTags.AXES)) {
            return ItemTags.AXES;
        } else if (stack.is(ItemTags.SHOVELS)) {
            return ItemTags.SHOVELS;
        } else {
            return stack.is(ItemTags.HOES) ? ItemTags.HOES : null;
        }
    }

    /**
     * Upstream {@code method16445}: speed on a reference block (stone, oak log, dirt; hay for hoes, which had no
     * meaningful reference upstream), minus 5 for gold tools, which are fast but wear out at once.
     */
    public static float toolKindScore(ItemStack stack, TagKey<Item> kind) {
        BlockState reference = kind == ItemTags.PICKAXES ? Blocks.STONE.defaultBlockState()
                : kind == ItemTags.AXES ? Blocks.OAK_LOG.defaultBlockState()
                : kind == ItemTags.SHOVELS ? Blocks.DIRT.defaultBlockState()
                : Blocks.HAY_BLOCK.defaultBlockState();
        float score = miningSpeed(stack, reference);
        return itemPath(stack).startsWith("golden_") ? score - 5.0F : score;
    }

    /**
     * Upstream {@code InvManagerUtil.shouldPlaceItem}: a full, solid-ish block scaffold may place. Ported class checks:
     * OreBlock → id ends with "_ore"; SandBlock → FallingBlock; BushBlock → VegetationBlock.
     */
    public static boolean isPlaceableBlock(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        }

        Block block = blockItem.getBlock();
        return !BlockUtil.blocksToNotPlace.contains(block)
                && !(block instanceof ButtonBlock)
                && !(block instanceof VegetationBlock)
                && !(block instanceof TrapDoorBlock)
                && !(block instanceof BasePressurePlateBlock)
                && !(block instanceof FallingBlock)
                && !(block instanceof AbstractSkullBlock)
                && !(block instanceof BedBlock)
                && !(block instanceof AbstractBannerBlock)
                && !(block instanceof AbstractChestBlock)
                && !(block instanceof DoorBlock)
                && !itemPath(stack).endsWith("_ore");
    }

    /** Registry path of the item ({@code "wheat_seeds"}); replaces upstream's localized-name substring checks. */
    public static String itemPath(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Shared lookups

    /** The first registered module with one of {@code names}, or null. By name so renames and lane moves do not break the build. */
    public static @Nullable Module findModule(String... names) {
        ModuleManager manager = Client.getInstance().moduleManager;
        if (manager == null) {
            return null;
        }
        for (String name : names) {
            Module module = manager.getModuleByName(name);
            if (module != null) {
                return module;
            }
        }
        return null;
    }

    /** Upstream {@code hasNegativePotionEffects}: poison, instant damage, slowness or weakness. */
    public static boolean hasNegativeEffects(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return false;
        }
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().is(MobEffects.POISON) || effect.getEffect().is(MobEffects.INSTANT_DAMAGE)
                    || effect.getEffect().is(MobEffects.SLOWNESS) || effect.getEffect().is(MobEffects.WEAKNESS)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Rotation

    /** {yaw, pitch} from the player's eye to {@code target}. Local copy so lane M3 does not wait on RotationService. */
    public static float[] rotationTo(Vec3 target) {
        Vec3 eye = mc.player.getEyePosition();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float pitch = (float) -(Mth.atan2(dy, horizontal) * (180.0 / Math.PI));
        return new float[]{Mth.wrapDegrees(yaw), MthCompat.clamp(pitch, -90.0F, 90.0F)};
    }
}
