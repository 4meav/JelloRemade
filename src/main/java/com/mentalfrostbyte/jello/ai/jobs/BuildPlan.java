package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** What a {@link BuildJob} builds. {@link #desiredAt} is asked on the planner's thread too, so it never looks at the world. */
interface BuildPlan {
    BlockPos min();

    BlockPos max();

    /** What is built one after the other, each from the ground up: the copies of a repeated schematic. */
    default List<BoundingBox> parts() {
        return List.of(BoundingBox.fromCorners(this.min(), this.max()));
    }

    /** What should be there: null for "leave it as it is", air for "nothing". */
    @Nullable BlockState desiredAt(int x, int y, int z);

    default @Nullable BlockState desiredAt(BlockPos pos) {
        return this.desiredAt(pos.getX(), pos.getY(), pos.getZ());
    }

    /** False once it was moved or changed since the job began. */
    default boolean isCurrent() {
        return true;
    }

    /** Also takes away what stands where it wants nothing. */
    boolean clearsAir();

    /** A block in the way of another comes out just before that one goes in, not all of them first. */
    default boolean oneByOne() {
        return false;
    }

    /** Feet at (x, y, z) are shut in by what it builds: walls go up from the other side of them. */
    default boolean inside(int x, int y, int z) {
        return false;
    }

    /** {@code pos} is part of what shuts {@link #inside} in. */
    default boolean encloses(BlockPos pos) {
        return false;
    }

    /** Blocks may come from chests Jello knows. */
    default boolean chests() {
        return true;
    }

    /** How many blocks it has, and how many are right. */
    long total();

    long correct(ClientLevel level);

    /** How many of an item are still to place. */
    long need(ClientLevel level, Item item);

    /** The loaded schematic where it is placed. */
    record OfSchematic(PlacementView view, boolean clearsAir) implements BuildPlan {
        @Override
        public BlockPos min() {
            return this.view.min();
        }

        @Override
        public BlockPos max() {
            return this.view.max();
        }

        @Override
        public List<BoundingBox> parts() {
            return this.view.boxes();
        }

        @Override
        public @Nullable BlockState desiredAt(int x, int y, int z) {
            return this.view.desiredAt(x, y, z);
        }

        @Override
        public boolean isCurrent() {
            return this.view.isCurrent();
        }

        @Override
        public long total() {
            return progress().total();
        }

        @Override
        public long correct(ClientLevel level) {
            return progress().correct();
        }

        @Override
        public long need(ClientLevel level, Item item) {
            for (Materials.Entry e : SchematicManager.get().materials()) {
                if (e.item() == item) {
                    return e.need();
                }
            }
            return 0;
        }

        private static BuildProgress progress() {
            return SchematicManager.get().progress();
        }
    }
}
