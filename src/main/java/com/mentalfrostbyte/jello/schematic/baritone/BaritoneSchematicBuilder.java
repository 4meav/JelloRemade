package com.mentalfrostbyte.jello.schematic.baritone;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.process.IBuilderProcess;
import baritone.api.schematic.ISchematic;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.build.BuilderBackend;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * {@link BuilderBackend} on Baritone's {@link IBuilderProcess} (API read from libs/baritone-api-fabric-1.20.0.jar with
 * javap): {@code build(name, ISchematic, origin)}, {@code pause/resume/isPaused}, and {@code cancelEverything} to stop.
 * The placement is handed over as an {@link ISchematic} over the world-aligned box of its visible layers, with
 * mirror and rotation already applied, so Baritone's own rotation support is not needed.
 */
final class BaritoneSchematicBuilder implements BuilderBackend {
    private final String version;
    private final IBaritone baritone;

    BaritoneSchematicBuilder(String version) {
        this.version = version;
        this.baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
    }

    private IBuilderProcess process() {
        return this.baritone.getBuilderProcess();
    }

    @Override
    public String name() {
        return "Baritone " + this.version;
    }

    @Override
    public void build(String name, PlacementView view, boolean clearAir) {
        this.process().build(name, new ViewSchematic(view, clearAir), view.min());
    }

    @Override
    public void pause() {
        this.process().pause();
    }

    @Override
    public void resume() {
        this.process().resume();
    }

    @Override
    public boolean isPaused() {
        return this.process().isPaused();
    }

    @Override
    public boolean isActive() {
        return this.process().isActive();
    }

    @Override
    public void stop() {
        this.baritone.getPathingBehavior().cancelEverything();
    }

    /**
     * The view as Baritone sees it: a box from {@code view.min()}; cells the view does not care about (outside the
     * layer range, structure void, and air unless {@code clearAir}) are outside the schematic, so Baritone leaves them
     * alone. Read from Baritone's pathing thread too; {@link PlacementView} is immutable.
     */
    static final class ViewSchematic implements ISchematic {
        private final PlacementView view;
        private final boolean clearAir;
        private final BlockPos min;
        private final int width;
        private final int height;
        private final int length;

        ViewSchematic(PlacementView view, boolean clearAir) {
            this.view = view;
            this.clearAir = clearAir;
            this.min = view.min();
            this.width = view.max().getX() - this.min.getX() + 1;
            this.height = view.max().getY() - this.min.getY() + 1;
            this.length = view.max().getZ() - this.min.getZ() + 1;
        }

        @Override
        public boolean inSchematic(int x, int y, int z, BlockState current) {
            if (x < 0 || y < 0 || z < 0 || x >= this.width || y >= this.height || z >= this.length) {
                return false;
            }
            BlockState desired = this.view.desiredAt(this.min.getX() + x, this.min.getY() + y, this.min.getZ() + z);
            return desired != null && (this.clearAir || !desired.isAir());
        }

        @Override
        public BlockState desiredState(int x, int y, int z, BlockState current, List<BlockState> approxPlaceable) {
            BlockState desired = this.view.desiredAt(this.min.getX() + x, this.min.getY() + y, this.min.getZ() + z);
            return desired == null ? current : desired;
        }

        @Override
        public int size(Direction.Axis axis) {
            return switch (axis) {
                case X -> this.width;
                case Y -> this.height;
                case Z -> this.length;
            };
        }

        @Override
        public int widthX() {
            return this.width;
        }

        @Override
        public int heightY() {
            return this.height;
        }

        @Override
        public int lengthZ() {
            return this.length;
        }
    }
}
