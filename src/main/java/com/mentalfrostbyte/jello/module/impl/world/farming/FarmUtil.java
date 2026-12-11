package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/**
 * Lane FARM's shared helpers: finding and holding items, aiming through {@link RotationService}, and block and entity
 * use shaped like vanilla's {@code Minecraft.startUseItem} / {@code startAttack} (same game-mode calls, same swing).
 * <p>Inventory indices: 0-8 hotbar, 9-35 main inventory. Every container click goes through lane D's
 * {@link InvManagerUtil#clickSlot(int, int, int, ContainerInput, net.minecraft.world.entity.player.Player)}.
 */
final class FarmUtil {
    private static final Minecraft mc = Minecraft.getInstance();

    private FarmUtil() {
    }

    // -------------------------------------------------------------------------------------------------------------
    // Items

    /** Hotbar slot (0-8) with a matching stack, the selected slot first; -1 if none. */
    static int findHotbar(Predicate<ItemStack> filter) {
        Inventory inventory = mc.player.getInventory();
        if (filter.test(inventory.getItem(inventory.getSelectedSlot()))) {
            return inventory.getSelectedSlot();
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (filter.test(inventory.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }

    /** Main-inventory index (9-35) with a matching stack; -1 if none. */
    static int findMain(Predicate<ItemStack> filter) {
        Inventory inventory = mc.player.getInventory();
        for (int index = Inventory.getSelectionSize(); index < Inventory.INVENTORY_SIZE; index++) {
            if (filter.test(inventory.getItem(index))) {
                return index;
            }
        }
        return -1;
    }

    static boolean has(Predicate<ItemStack> filter, boolean useInventory) {
        return findHotbar(filter) != -1 || useInventory && findMain(filter) != -1;
    }

    /** Items in matching stacks: the hotbar, plus the main inventory with {@code useInventory}. */
    static int count(Predicate<ItemStack> filter, boolean useInventory) {
        Inventory inventory = mc.player.getInventory();
        int end = useInventory ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
        int total = 0;
        for (int index = 0; index < end; index++) {
            ItemStack stack = inventory.getItem(index);
            if (!stack.isEmpty() && filter.test(stack)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /**
     * Makes the main hand hold a stack matching {@code filter}: selects it in the hotbar or, with {@code useInventory}
     * and no container open, SWAPs it from the main inventory into a hotbar slot first (one click, predicted locally,
     * so the item is usable in the same tick). The server learns the slot from the game mode's
     * {@code ensureHasSentCarriedItem} before the next use. Returns true when the main hand now holds one.
     */
    static boolean hold(Predicate<ItemStack> filter, boolean useInventory, SlotKeeper keeper) {
        LocalPlayer player = mc.player;
        if (filter.test(player.getMainHandItem())) {
            return true;
        }

        int hotbar = findHotbar(filter);
        if (hotbar == -1 && useInventory && player.containerMenu == player.inventoryMenu) {
            int index = findMain(filter);
            if (index != -1) {
                hotbar = swapTarget(keeper);
                // InventoryMenu slots 9-35 are inventory indices 9-35; SWAP's button is the hotbar slot.
                InvManagerUtil.clickSlot(player.inventoryMenu.containerId, index, hotbar, ContainerInput.SWAP, player);
            }
        }

        if (hotbar == -1) {
            return false;
        }
        keeper.select(hotbar);
        return filter.test(player.getMainHandItem());
    }

    /**
     * Hotbar slot an inventory item is swapped into: an empty one, else the one this module last swapped into, else
     * the least valuable one (lane M3's weighting).
     */
    private static int swapTarget(SlotKeeper keeper) {
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        return keeper.lastUsed() != -1 ? keeper.lastUsed() : ItemModuleUtil.leastValuableHotbarSlot();
    }

    /** Destroy speed for picking a tool; swords win on bamboo, which they break at once. */
    static float toolScore(ItemStack stack, BlockState state) {
        float speed = stack.getDestroySpeed(state);
        if (state.is(Blocks.BAMBOO) && stack.is(ItemTags.SWORDS)) {
            speed += 1000.0F;
        }
        return speed;
    }

    /** Inventory index of a better tool for {@code state} than the held item (hotbar, or inventory with {@code useInventory}), or -1. */
    static int bestTool(BlockState state, boolean useInventory) {
        LocalPlayer player = mc.player;
        Inventory inventory = player.getInventory();
        int end = useInventory && player.containerMenu == player.inventoryMenu ? Inventory.INVENTORY_SIZE : Inventory.getSelectionSize();
        int best = -1;
        float bestScore = toolScore(player.getMainHandItem(), state);
        for (int index = 0; index < end; index++) {
            ItemStack stack = inventory.getItem(index);
            if (!stack.isEmpty() && !stack.nextDamageWillBreak()) {
                float score = toolScore(stack, state);
                if (score > bestScore + 0.01F) {
                    best = index;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    /** Selects the best tool for {@code state} when it beats the held item. */
    static void holdBestTool(BlockState state, boolean useInventory, SlotKeeper keeper) {
        int best = bestTool(state, useInventory);
        if (best != -1) {
            ItemStack target = mc.player.getInventory().getItem(best).copy();
            hold(stack -> ItemStack.isSameItemSameComponents(stack, target), useInventory, keeper);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Aim and use

    /**
     * Server-side ("silent") rotation to {@code target} for this tick's movement packet: published to
     * {@link RotationService} and written into the Motion pre event, the same way KillAura aims.
     */
    static void aim(EventMotion event, Vec3 target) {
        LocalPlayer player = mc.player;
        float[] rotation = RotationService.getRotationsToVector(player.getEyePosition(), target);
        float yaw = RotationService.calculate(player.getYRot(), rotation[0], 360.0F);
        float pitch = Math.max(-90.0F, Math.min(90.0F, rotation[1]));
        RotationService.setRotation(yaw, pitch);
        event.setYaw(yaw);
        event.setPitch(pitch);
    }

    /** Center of {@code face} of the block at {@code pos}. */
    static Vec3 faceCenter(BlockPos pos, Direction face) {
        return Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
    }

    /** The block face that points at the player's eye. */
    static Direction faceToward(BlockPos pos) {
        return Direction.getApproximateNearest(mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
    }

    /** Point of {@code box} closest to the player's eye. */
    static Vec3 closestPoint(AABB box) {
        Vec3 eye = mc.player.getEyePosition();
        return new Vec3(clamp(eye.x, box.minX, box.maxX), clamp(eye.y, box.minY, box.maxY), clamp(eye.z, box.minZ, box.maxZ));
    }

    private static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    /** Right click on a block with the main hand, as vanilla's {@code startUseItem} does it. True if it did something. */
    static boolean useOn(BlockHitResult hit) {
        LocalPlayer player = mc.player;
        ItemStack stack = player.getMainHandItem();
        InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(InteractionHand.MAIN_HAND, stack.getInteractAnimation(), false);
        }
        return result.consumesAction();
    }

    /** Right click on an entity with the main hand, as vanilla's {@code startUseItem} does it. True if it did something. */
    static boolean interact(Entity entity) {
        LocalPlayer player = mc.player;
        ItemStack stack = player.getMainHandItem();
        EntityHitResult hit = new EntityHitResult(entity, closestPoint(entity.getBoundingBox()));
        InteractionResult result = mc.gameMode.interact(player, entity, hit, InteractionHand.MAIN_HAND);
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(InteractionHand.MAIN_HAND, stack.getInteractAnimation(), false);
        }
        return result.consumesAction();
    }

    /** The arm swing and punch packet vanilla's {@code startAttack} sends after hitting a block. */
    static void swingAttack() {
        LocalPlayer player = mc.player;
        player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
        player.connection.send(ServerboundPunchPacket.INSTANCE);
    }

    /** Within {@code range} of the eye and the server's entity interaction range. */
    static boolean canReach(Entity entity, double range) {
        LocalPlayer player = mc.player;
        return player.isWithinEntityInteractionRange(entity, 0.0)
                && closestPoint(entity.getBoundingBox()).distanceToSqr(player.getEyePosition()) <= range * range;
    }

    // -------------------------------------------------------------------------------------------------------------

    /**
     * Remembers the slot the player had selected before a module switched, and selects it again once the module has
     * been idle for a few ticks (or is disabled). A slot the player picks by hand in between is kept.
     */
    static final class SlotKeeper {
        private static final int RESTORE_AFTER_TICKS = 10;

        private int original = -1;
        private int lastUsed = -1;
        private int idleTicks;

        void select(int slot) {
            Inventory inventory = mc.player.getInventory();
            if (this.original == -1) {
                this.original = inventory.getSelectedSlot();
            }
            inventory.setSelectedSlot(slot);
            this.lastUsed = slot;
            this.idleTicks = 0;
        }

        int lastUsed() {
            return this.lastUsed;
        }

        /** Call on ticks where the module did nothing. */
        void idle() {
            if (this.original != -1 && ++this.idleTicks >= RESTORE_AFTER_TICKS) {
                this.restore();
            }
        }

        void restore() {
            if (this.original != -1 && mc.player != null) {
                Inventory inventory = mc.player.getInventory();
                if (inventory.getSelectedSlot() == this.lastUsed) {
                    inventory.setSelectedSlot(this.original);
                }
            }
            this.original = -1;
            this.lastUsed = -1;
            this.idleTicks = 0;
        }
    }
}
