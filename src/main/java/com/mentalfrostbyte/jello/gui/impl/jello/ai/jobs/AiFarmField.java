package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.world.McNavWorld;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BeetrootBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a farm box holds, for the farm's screens (boards f02 and f06): {@link FarmScan}'s counts, the outline of each
 * field and how many crops were just planted. It looks again now and then, not every frame.
 */
public final class AiFarmField {
    /** A farm job takes at most this much ({@code ai.farm.tooBig}); bigger boxes aren't looked at. */
    public static final int MAX_ACROSS = 129;
    public static final int MAX_HEIGHT = 32;
    private static final long AGAIN_MS = 2_000L;
    /** A box being dragged: how long between looks, small and big. */
    private static final long MOVED_MS = 60L;
    private static final long MOVED_BIG_MS = 250L;
    private static final long BIG = 60_000L;
    /** Rows this far apart (a water channel, a path) are the same field. */
    private static final int GAP = 2;

    /** One field's outline, both ends included. */
    public record Field(int minX, int minZ, int maxX, int maxZ) {
        public int sizeX() {
            return this.maxX - this.minX + 1;
        }

        public int sizeZ() {
            return this.maxZ - this.minZ + 1;
        }
    }

    /**
     * One look.
     *
     * @param fields      the fields, biggest first
     * @param justPlanted growing crops still at their first stage
     */
    public record Look(FarmScan scan, List<Field> fields, int justPlanted) {
        static final Look EMPTY = new Look(FarmScan.EMPTY, List.of(), 0);
    }

    private @Nullable BlockPos corner1;
    private @Nullable BlockPos corner2;
    private Look look = Look.EMPTY;
    private long at;

    /** The box between two corners, as last looked at. */
    public Look look(BlockPos a, BlockPos b) {
        long w = Math.abs(a.getX() - b.getX()) + 1L;
        long h = Math.abs(a.getY() - b.getY()) + 1L;
        long d = Math.abs(a.getZ() - b.getZ()) + 1L;
        if (w > MAX_ACROSS || d > MAX_ACROSS || h > MAX_HEIGHT) {
            this.corner1 = null;
            return this.look = Look.EMPTY;
        }

        long now = System.currentTimeMillis();
        boolean same = a.equals(this.corner1) && b.equals(this.corner2);
        long wait = same ? AGAIN_MS : w * h * d > BIG ? MOVED_BIG_MS : MOVED_MS;
        if (now - this.at >= wait) {
            this.corner1 = a;
            this.corner2 = b;
            this.look = read(a, b);
            this.at = System.currentTimeMillis();
        }

        return this.look;
    }

    private static Look read(BlockPos a, BlockPos b) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return Look.EMPTY;
        }

        FarmScan scan = FarmScan.of(a, b);
        if (scan.farmland() == 0 && scan.counts().isEmpty()) {
            return new Look(scan, List.of(), 0);
        }

        // in Jello Legit only crops the player has seen, as the scan and the job
        SeenMap seen = JelloAi.get().legit() ? McNavWorld.get().seen() : null;
        int x0 = Math.min(a.getX(), b.getX());
        int z0 = Math.min(a.getZ(), b.getZ());
        int y0 = Math.min(a.getY(), b.getY());
        int y1 = Math.max(a.getY(), b.getY());
        int w = Math.abs(a.getX() - b.getX()) + 1;
        int d = Math.abs(a.getZ() - b.getZ()) + 1;
        byte[] cells = new byte[w * d];
        int planted = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = 0; z < d; z++) {
            for (int x = 0; x < w; x++) {
                for (int y = y0; y <= y1; y++) {
                    BlockState state = level.getBlockState(p.set(x0 + x, y, z0 + z));
                    if (state.isAir()) {
                        continue;
                    }

                    if (FarmCrops.soft(state)) {
                        cells[x + z * w] = SOIL;
                    } else if (FarmCrops.plantOf(state) != null && (seen == null || seen.seen(x0 + x, y, z0 + z))) {
                        if (cells[x + z * w] == 0) {
                            cells[x + z * w] = CROP;
                        }

                        if (justPlanted(state)) {
                            planted++;
                        }
                    }
                }
            }
        }

        return new Look(scan, fields(cells, w, d, x0, z0), planted);
    }

    private static boolean justPlanted(BlockState state) {
        if (state.getBlock() instanceof CropBlock) {
            return state.hasProperty(CropBlock.AGE) ? state.getValue(CropBlock.AGE) == 0
                    : state.hasProperty(BeetrootBlock.AGE) && state.getValue(BeetrootBlock.AGE) == 0;
        }

        return state.getBlock() instanceof NetherWartBlock && state.getValue(NetherWartBlock.AGE) == 0;
    }

    static final byte SOIL = 1;
    static final byte CROP = 2;

    /**
     * The fields on a grid of {@code w × d} columns ({@link #SOIL} farmland, {@link #CROP} a crop on something else, 0
     * neither): columns at most {@value #GAP} apart belong together. Crops with no farmland (nether wart, cane) make a
     * field from four up, so a lone pumpkin isn't one.
     */
    static List<Field> fields(byte[] cells, int w, int d, int x0, int z0) {
        boolean[] done = new boolean[cells.length];
        record Found(Field field, int size) {
        }
        List<Found> out = new ArrayList<>();
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start = 0; start < cells.length; start++) {
            if (cells[start] == 0 || done[start]) {
                continue;
            }

            int minX = w;
            int minZ = d;
            int maxX = -1;
            int maxZ = -1;
            int size = 0;
            boolean soil = false;
            done[start] = true;
            open.add(start);
            while (!open.isEmpty()) {
                int i = open.poll();
                int x = i % w;
                int z = i / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
                size++;
                soil |= cells[i] == SOIL;
                for (int nz = Math.max(0, z - GAP); nz <= Math.min(d - 1, z + GAP); nz++) {
                    for (int nx = Math.max(0, x - GAP); nx <= Math.min(w - 1, x + GAP); nx++) {
                        int n = nx + nz * w;
                        if (cells[n] != 0 && !done[n]) {
                            done[n] = true;
                            open.add(n);
                        }
                    }
                }
            }

            if (soil || size >= 4) {
                out.add(new Found(new Field(x0 + minX, z0 + minZ, x0 + maxX, z0 + maxZ), size));
            }
        }

        out.sort(Comparator.comparingInt((Found f) -> f.size()).reversed());
        return out.stream().map(Found::field).toList();
    }
}
