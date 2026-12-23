package com.mentalfrostbyte.jello.schematic.print;

import com.mentalfrostbyte.jello.schematic.BlockMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds a click that places a wanted block state: which neighbour face to click, where on it, and which way the
 * player must look. Every candidate is tried with the game's own placement code (the item's
 * {@code getPlacementState} on a {@link BlockPlaceContext}, the player's rotation set for the call), so facing, axis,
 * half, slab type, hinge, attach face, sign rotation and the like come out exactly as the server will compute them.
 * Client thread only (it briefly changes the player's rotation and restores it).
 */
public final class PlacementSolver {
    /**
     * One way to place: click {@code hit} while the server sees the player at {@code yaw}/{@code pitch}; with
     * {@code sneak} the clicked block reacts to right-clicks (chest, furnace ...), so the click must be sneaking.
     */
    public record Plan(BlockPos pos, BlockHitResult hit, float yaw, float pitch, BlockState result, boolean sneak) {
    }

    private record Hit(BlockHitResult hit, boolean sneak) {
    }

    private static final double[] OFFSETS = {0.0, 0.25, -0.25};
    private static final float[] PITCHES = {0.0F, 90.0F, -90.0F};
    private static final float[] YAWS = {0.0F, 90.0F, 180.0F, -90.0F};
    private static final Method GET_PLACEMENT_STATE;
    private static final Map<Class<?>, Boolean> INTERACTIVE = new ConcurrentHashMap<>();

    static {
        try {
            GET_PLACEMENT_STATE = BlockItem.class.getDeclaredMethod("getPlacementState", BlockPlaceContext.class);
            GET_PLACEMENT_STATE.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private PlacementSolver() {
    }

    /**
     * A plan for placing {@code desired} at {@code pos}, or null.
     *
     * @param rotations rotations to try, in order of preference ({yaw, pitch} pairs)
     * @param airPlace  also allow clicking the target position itself when it is empty (no neighbour needed)
     */
    public static @Nullable Plan solve(Player player, Level level, BlockPos pos, BlockState desired, ItemStack stack,
                                       InteractionHand hand, List<float[]> rotations, boolean airPlace) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        BlockState current = level.getBlockState(pos);
        List<Hit> hits = hitCandidates(player, level, pos, current, desired, airPlace);
        if (hits.isEmpty()) {
            return null;
        }
        float yRot = player.getYRot();
        float xRot = player.getXRot();
        try {
            for (float[] rotation : rotations) {
                player.setYRot(rotation[0]);
                player.setXRot(rotation[1]);
                for (Hit hit : hits) {
                    BlockState result = simulate(player, item, stack, hand, hit.hit(), pos);
                    if (result != null && advances(current, result, desired)) {
                        return new Plan(pos, hit.hit(), rotation[0], rotation[1], result, hit.sneak());
                    }
                }
            }
        } finally {
            player.setYRot(yRot);
            player.setXRot(xRot);
        }
        return null;
    }

    /**
     * As {@link #solve}, but only clicks the player can see and make by looking straight at them: the crosshair is on the
     * spot, and that look also turns the block the right way.
     */
    public static @Nullable Plan solveSeen(Player player, Level level, BlockPos pos, BlockState desired, ItemStack stack,
                                           InteractionHand hand) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        BlockState current = level.getBlockState(pos);
        float yRot = player.getYRot();
        float xRot = player.getXRot();
        Vec3 eye = player.getEyePosition();
        try {
            for (Hit hit : hitCandidates(player, level, pos, current, desired, false)) {
                Vec3 to = hit.hit().getLocation();
                Vec3 d = to.subtract(eye);
                Vec3 past = to.add(d.normalize().scale(0.01));
                BlockHitResult seen = level.clip(new ClipContext(eye, past, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                if (seen.getType() != HitResult.Type.BLOCK || !seen.getBlockPos().equals(hit.hit().getBlockPos())
                        || seen.getDirection() != hit.hit().getDirection()) {
                    continue;
                }
                float yaw = wrap((float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0F);
                float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
                player.setYRot(yaw);
                player.setXRot(pitch);
                BlockState result = simulate(player, item, stack, hand, hit.hit(), pos);
                if (result != null && advances(current, result, desired)) {
                    return new Plan(pos, hit.hit(), yaw, pitch, result, hit.sneak());
                }
            }
        } finally {
            player.setYRot(yRot);
            player.setXRot(xRot);
        }
        return null;
    }

    /** The rotations a full search tries: {@code first} (if not null), sign/skull yaws for {@code desired}, then the cardinal yaws x level/down/up. */
    public static List<float[]> searchRotations(float @Nullable [] first, BlockState desired) {
        List<float[]> rotations = new ArrayList<>();
        if (first != null) {
            rotations.add(first);
        }
        if (desired.hasProperty(BlockStateProperties.ROTATION_16)) {
            float degrees = desired.getValue(BlockStateProperties.ROTATION_16) * 22.5F;
            rotations.add(new float[]{wrap(degrees - 180.0F), 0.0F});
            rotations.add(new float[]{wrap(degrees), 0.0F});
        }
        for (float pitch : PITCHES) {
            for (float yaw : YAWS) {
                rotations.add(new float[]{yaw, pitch});
            }
        }
        return rotations;
    }

    private static float wrap(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    private static @Nullable BlockState simulate(Player player, BlockItem item, ItemStack stack, InteractionHand hand, BlockHitResult hit, BlockPos target) {
        BlockPlaceContext context = item.updatePlacementContext(new BlockPlaceContext(player, hand, stack, hit));
        if (context == null || !context.canPlace() || !context.getClickedPos().equals(target)) {
            return null;
        }
        try {
            return (BlockState) GET_PLACEMENT_STATE.invoke(item, context);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * True when placing {@code result} over {@code current} is a step to {@code desired}: same block and placement
     * properties, and for blocks built by repeated clicks (slabs, candles, snow layers ...) not past the wanted count.
     */
    static boolean advances(BlockState current, BlockState result, BlockState desired) {
        if (result.getBlock() != desired.getBlock()) {
            return false;
        }
        IntegerProperty count = BlockMatch.countProperty(desired);
        boolean doubleSlab = desired.hasProperty(BlockStateProperties.SLAB_TYPE) && desired.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE;
        for (Property<?> property : desired.getProperties()) {
            if (!BlockMatch.PLACEMENT_PROPERTIES.contains(property)) {
                continue;
            }
            if (property == count) {
                int value = result.getValue(count);
                int before = current.getBlock() == desired.getBlock() ? current.getValue(count) : 0;
                if (value > desired.getValue(count) || value <= before) {
                    return false;
                }
            } else if (property == BlockStateProperties.SLAB_TYPE && doubleSlab) {
                // Any half first; the second click makes it double.
                continue;
            } else if (!result.getValue(property).equals(desired.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    /** Clicks that could put a block at {@code pos}; clicks on interactive blocks (need sneaking) come last. */
    private static List<Hit> hitCandidates(Player player, Level level, BlockPos pos, BlockState current, BlockState desired, boolean airPlace) {
        List<Hit> hits = new ArrayList<>();
        if (current.getBlock() == desired.getBlock()) {
            // Clicking the block itself grows it (slab to double, more candles/pickles/layers).
            for (Direction face : Direction.values()) {
                addFacePoints(hits, player, pos, face, false);
            }
            return hits;
        }
        boolean sneaking = player.isSecondaryUseActive();
        List<Hit> sneakHits = new ArrayList<>();
        for (Direction toNeighbour : Direction.values()) {
            BlockPos neighbour = pos.relative(toNeighbour);
            BlockState state = level.getBlockState(neighbour);
            // Air, fluids, grass and the like are replaced instead of clicked on.
            if (state.isAir() || state.canBeReplaced()) {
                continue;
            }
            if (!sneaking && isInteractive(state.getBlock())) {
                addFacePoints(sneakHits, player, neighbour, toNeighbour.getOpposite(), true);
            } else {
                addFacePoints(hits, player, neighbour, toNeighbour.getOpposite(), false);
            }
        }
        hits.addAll(sneakHits);
        if (airPlace && (current.isAir() || current.canBeReplaced())) {
            // Any face of the empty cell itself: blocks that face away from the clicked face (hoppers, logs) need all six.
            for (Direction face : Direction.values()) {
                addFacePoints(hits, player, pos, face, false);
            }
        }
        return hits;
    }

    /** Points on {@code face} of {@code block}: the centre and a quarter off it along each in-plane axis. */
    private static void addFacePoints(List<Hit> hits, Player player, BlockPos block, Direction face, boolean sneak) {
        if (!player.isWithinBlockInteractionRange(block, 0.0)) {
            return;
        }
        Vec3 center = Vec3.atCenterOf(block).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        Direction.Axis[] plane = switch (face.getAxis()) {
            case X -> new Direction.Axis[]{Direction.Axis.Y, Direction.Axis.Z};
            case Y -> new Direction.Axis[]{Direction.Axis.X, Direction.Axis.Z};
            case Z -> new Direction.Axis[]{Direction.Axis.Y, Direction.Axis.X};
        };
        hits.add(new Hit(new BlockHitResult(center, face, block, false), sneak));
        for (Direction.Axis axis : plane) {
            for (int i = 1; i < OFFSETS.length; i++) {
                double offset = OFFSETS[i];
                Vec3 point = center.add(axis == Direction.Axis.X ? offset : 0.0, axis == Direction.Axis.Y ? offset : 0.0, axis == Direction.Axis.Z ? offset : 0.0);
                hits.add(new Hit(new BlockHitResult(point, face, block, false), sneak));
            }
        }
    }

    /** Blocks that do something when right-clicked (chests, doors, levers ...): clicking them would not place. */
    public static boolean isInteractive(Block block) {
        return INTERACTIVE.computeIfAbsent(block.getClass(), PlacementSolver::overridesUse);
    }

    private static boolean overridesUse(Class<?> type) {
        for (Class<?> c = type; c != null && c != BlockBehaviour.class && c != Block.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                String name = method.getName();
                if ((name.equals("useWithoutItem") && method.getParameterCount() == 5) || (name.equals("useItemOn") && method.getParameterCount() == 7)) {
                    return true;
                }
            }
        }
        return false;
    }
}
