package com.mentalfrostbyte.jello.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Local schematic coordinates to world coordinates and back, with vanilla's structure semantics: mirror first, then
 * rotate around the origin ({@link StructureTemplate#transform}), and block states as
 * {@code state.mirror(mirror).rotate(rotation)} (what {@code StructureTemplate.placeInWorld} does). Litematica uses
 * the same order. Pure; safe on any thread.
 */
public record PlacementTransform(BlockPos origin, Rotation rotation, Mirror mirror) {

    public BlockPos toWorld(int x, int y, int z) {
        BlockPos relative = StructureTemplate.transform(new BlockPos(x, y, z), this.mirror, this.rotation, BlockPos.ZERO);
        return relative.offset(this.origin);
    }

    /** Inverse of {@link #toWorld}: undo the rotation, then the mirror (each mirror is its own inverse). */
    public BlockPos toLocal(BlockPos world) {
        BlockPos relative = world.subtract(this.origin);
        BlockPos unrotated = StructureTemplate.transform(relative, Mirror.NONE, inverse(this.rotation), BlockPos.ZERO);
        return StructureTemplate.transform(unrotated, this.mirror, Rotation.NONE, BlockPos.ZERO);
    }

    // Allocation-free forms for scans over whole volumes; equal to toWorld/toLocal (PlacementTransformTest checks it).

    /** World X of local (x, z). */
    public int worldX(int x, int z) {
        int mx = this.mirror == Mirror.FRONT_BACK ? -x : x;
        int mz = this.mirror == Mirror.LEFT_RIGHT ? -z : z;
        return this.origin.getX() + switch (this.rotation) {
            case CLOCKWISE_90 -> -mz;
            case COUNTERCLOCKWISE_90 -> mz;
            case CLOCKWISE_180 -> -mx;
            case NONE -> mx;
        };
    }

    /** World Z of local (x, z). */
    public int worldZ(int x, int z) {
        int mx = this.mirror == Mirror.FRONT_BACK ? -x : x;
        int mz = this.mirror == Mirror.LEFT_RIGHT ? -z : z;
        return this.origin.getZ() + switch (this.rotation) {
            case CLOCKWISE_90 -> mx;
            case COUNTERCLOCKWISE_90 -> -mx;
            case CLOCKWISE_180 -> -mz;
            case NONE -> mz;
        };
    }

    /** Local X of world (x, z). */
    public int localX(int worldX, int worldZ) {
        int rx = worldX - this.origin.getX();
        int rz = worldZ - this.origin.getZ();
        int ux = switch (this.rotation) {
            case CLOCKWISE_90 -> rz;
            case COUNTERCLOCKWISE_90 -> -rz;
            case CLOCKWISE_180 -> -rx;
            case NONE -> rx;
        };
        return this.mirror == Mirror.FRONT_BACK ? -ux : ux;
    }

    /** Local Z of world (x, z). */
    public int localZ(int worldX, int worldZ) {
        int rx = worldX - this.origin.getX();
        int rz = worldZ - this.origin.getZ();
        int uz = switch (this.rotation) {
            case CLOCKWISE_90 -> -rx;
            case COUNTERCLOCKWISE_90 -> rx;
            case CLOCKWISE_180 -> -rz;
            case NONE -> rz;
        };
        return this.mirror == Mirror.LEFT_RIGHT ? -uz : uz;
    }

    public BlockState apply(BlockState state) {
        return mirror(state, this.mirror).rotate(this.rotation);
    }

    /** The game's own mirroring, with the corners of stairs and the halves of a double chest on the right side too. */
    static BlockState mirror(BlockState state, Mirror mirror) {
        BlockState out = state.mirror(mirror);
        if (mirror == Mirror.NONE) {
            return out;
        }
        if (state.hasProperty(BlockStateProperties.STAIRS_SHAPE)) {
            out = out.setValue(BlockStateProperties.STAIRS_SHAPE, switch (state.getValue(BlockStateProperties.STAIRS_SHAPE)) {
                case STRAIGHT -> StairsShape.STRAIGHT;
                case INNER_LEFT -> StairsShape.INNER_RIGHT;
                case INNER_RIGHT -> StairsShape.INNER_LEFT;
                case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
                case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
            });
        }
        return !state.hasProperty(BlockStateProperties.CHEST_TYPE) ? out
                : out.setValue(BlockStateProperties.CHEST_TYPE, state.getValue(BlockStateProperties.CHEST_TYPE).getOpposite());
    }

    public static Rotation inverse(Rotation rotation) {
        return switch (rotation) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> rotation;
        };
    }

    /** World-space corners {min, max} (inclusive) of the local box from {@code (minX, minY, minZ)} with the given size. */
    public BlockPos[] worldBox(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        BlockPos a = this.toWorld(minX, minY, minZ);
        BlockPos b = this.toWorld(minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
        return new BlockPos[]{
                new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ())),
                new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()))
        };
    }
}
