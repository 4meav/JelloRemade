package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Small shared pieces of the combat modules: finding an item in the hotbar, using it from its slot and going back,
 * aiming through {@link EventMotion}, and clicking a block. Everything goes through the vanilla game-mode calls
 * ({@code useItem}, {@code useItemOn}, {@code attack}), so the server sees ordinary clicks.
 */
public final class CombatHelper {
    public static final int NONE = -1;
    private static final Minecraft mc = Minecraft.getInstance();

    private CombatHelper() {
    }

    /** The hotbar slot holding an item that passes {@code test}: the selected slot if it does, else the first. */
    public static int findHotbar(Predicate<ItemStack> test) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return NONE;
        }
        Inventory inventory = player.getInventory();
        if (test.test(inventory.getItem(inventory.getSelectedSlot()))) {
            return inventory.getSelectedSlot();
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (test.test(inventory.getItem(slot))) {
                return slot;
            }
        }
        return NONE;
    }

    public static int findHotbar(Item item) {
        return findHotbar(stack -> stack.is(item));
    }

    /** Count of items passing {@code test} in the whole inventory (offhand included). */
    public static int count(Predicate<ItemStack> test) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return 0;
        }
        int count = 0;
        Inventory inventory = player.getInventory();
        for (int index = 0; index < inventory.getContainerSize(); index++) {
            ItemStack stack = inventory.getItem(index);
            if (test.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Selects {@code slot}, runs {@code action}, then selects the old slot again (with {@code swapBack}). */
    public static void withSlot(int slot, boolean swapBack, Runnable action) {
        LocalPlayer player = mc.player;
        if (player == null || slot == NONE) {
            return;
        }
        Inventory inventory = player.getInventory();
        int previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(slot);
        action.run();
        if (swapBack) {
            inventory.setSelectedSlot(previous);
        }
    }

    /** True when {@code stack} places {@code block}. */
    public static boolean places(ItemStack stack, Block block) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() == block;
    }

    /** Obsidian, crying obsidian or ender chests: blocks that survive crystals and anchors. */
    public static boolean isBlastProofBlock(ItemStack stack) {
        return places(stack, Blocks.OBSIDIAN) || places(stack, Blocks.CRYING_OBSIDIAN) || places(stack, Blocks.ENDER_CHEST);
    }

    public static boolean isBlastProof(BlockState state) {
        return state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN) || state.is(Blocks.BEDROCK)
                || state.is(Blocks.ENDER_CHEST) || state.is(Blocks.REINFORCED_DEEPSLATE);
    }

    /** {yaw, pitch} from your eye to {@code target}. */
    public static float[] aim(Vec3 target) {
        return ItemModuleUtil.rotationTo(target);
    }

    /** Sends {@code rotation} with this tick's movement packet (call on motion pre). */
    public static void rotate(EventMotion event, float[] rotation) {
        event.setYaw(rotation[0]);
        event.setPitch(rotation[1]);
        RotationService.setRotation(rotation[0], rotation[1]);
    }

    /**
     * Uses the selected item as if you looked at {@code yaw}/{@code pitch}: the use packet carries the look, so a
     * thrown item flies that way. Your own camera is put back right after.
     */
    public static void useLooking(LocalPlayer player, InteractionHand hand, float yaw, float pitch) {
        float oldYaw = player.getYRot();
        float oldPitch = player.getXRot();
        player.setYRot(yaw);
        player.setXRot(pitch);
        mc.gameMode.useItem(player, hand);
        player.setYRot(oldYaw);
        player.setXRot(oldPitch);
    }

    /** Right-clicks {@code face} of the block at {@code pos} with the item in {@code hand}. */
    public static boolean clickBlock(LocalPlayer player, InteractionHand hand, BlockPos pos, Direction face) {
        Vec3 hit = new Vec3(pos.getX() + 0.5 + face.getStepX() * 0.5, pos.getY() + 0.5 + face.getStepY() * 0.5,
                pos.getZ() + 0.5 + face.getStepZ() * 0.5);
        InteractionResult result = mc.gameMode.useItemOn(player, hand, new BlockHitResult(hit, face, pos, false));
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            player.swing(hand, player.getItemInHand(hand).getInteractAnimation(), false);
        }
        return result.consumesAction();
    }

    /** The block an entity's feet are in (a hair above its position, so standing on a slab or soul sand counts). */
    public static BlockPos feet(Entity entity) {
        return BlockPos.containing(entity.getX(), entity.getY() + 0.4, entity.getZ());
    }

    /** The block columns {@code entity}'s hitbox covers, at its feet. One for a centred player, up to four. */
    public static List<BlockPos> cells(Entity entity) {
        AABB box = entity.getBoundingBox();
        int y = feet(entity).getY();
        List<BlockPos> cells = new ArrayList<>();
        for (int x = Mth.floor(box.minX + 0.01); x <= Mth.floor(box.maxX - 0.01); x++) {
            for (int z = Mth.floor(box.minZ + 0.01); z <= Mth.floor(box.maxZ - 0.01); z++) {
                cells.add(new BlockPos(x, y, z));
            }
        }
        return cells;
    }

    /** The blocks around {@code entity}'s cells, {@code dy} blocks above its feet (0 = a surround, 1 = head level). */
    public static List<BlockPos> ring(Entity entity, int dy) {
        List<BlockPos> cells = cells(entity);
        Set<BlockPos> ring = new LinkedHashSet<>();
        for (BlockPos cell : cells) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos side = cell.relative(direction);
                if (!cells.contains(side)) {
                    ring.add(side.above(dy));
                }
            }
        }
        return new ArrayList<>(ring);
    }

    /** Distance from {@code eye} to the nearest point of {@code box} (how vanilla measures attack reach). */
    public static double distanceToBox(Vec3 eye, AABB box) {
        double x = Math.max(box.minX, Math.min(eye.x, box.maxX));
        double y = Math.max(box.minY, Math.min(eye.y, box.maxY));
        double z = Math.max(box.minZ, Math.min(eye.z, box.maxZ));
        return eye.distanceTo(new Vec3(x, y, z));
    }

    /** Your health plus absorption. */
    public static float health(LocalPlayer player) {
        return player.getHealth() + player.getAbsorptionAmount();
    }
}
