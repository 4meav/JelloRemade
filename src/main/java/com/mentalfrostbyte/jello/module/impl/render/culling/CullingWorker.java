package com.mentalfrostbyte.jello.module.impl.render.culling;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * EntityCulling's occlusion tests, off the render thread. The render thread collects what it is about to draw (entity
 * ids and block entity positions with their boxes) during a frame; at the start of the next frame, if the worker is
 * idle (and at most 50 times a second), that list goes to the worker, which casts lines from the camera to points of
 * each box ({@link #visible}, {@link OcclusionRay}) and lists those where every line meets an opaque block. The render
 * thread keeps using the last finished list until a newer one is done, so one pass serves a few frames.
 * <p>The worker reads block states from loaded chunk sections without locks. A read that goes wrong counts as clear:
 * a mistake can only draw something, never hide it.
 */
public final class CullingWorker {
    /** What one frame asked about. Filled on the render thread, read by the worker once handed over. */
    public static final class Request {
        long[] keys = new long[256];
        boolean[] blockEntity = new boolean[256];
        double[] boxes = new double[256 * 6];
        private int size;

        public void add(long key, boolean isBlockEntity, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            if (this.size == this.keys.length) {
                int grown = this.size * 2;
                this.keys = java.util.Arrays.copyOf(this.keys, grown);
                this.blockEntity = java.util.Arrays.copyOf(this.blockEntity, grown);
                this.boxes = java.util.Arrays.copyOf(this.boxes, grown * 6);
            }
            this.keys[this.size] = key;
            this.blockEntity[this.size] = isBlockEntity;
            int at = this.size * 6;
            this.boxes[at] = minX;
            this.boxes[at + 1] = minY;
            this.boxes[at + 2] = minZ;
            this.boxes[at + 3] = maxX;
            this.boxes[at + 4] = maxY;
            this.boxes[at + 5] = maxZ;
            this.size++;
        }

        public void clear() {
            this.size = 0;
        }

        public int size() {
            return this.size;
        }
    }

    /** A finished pass: what was hidden from (camX, camY, camZ) in {@code level}. */
    public record Result(ClientLevel level, double camX, double camY, double camZ, LongOpenHashSet hiddenEntities,
                         LongOpenHashSet hiddenBlockEntities, int tested, long nanos) {
        public boolean hides(boolean isBlockEntity, long key) {
            return isBlockEntity ? this.hiddenBlockEntities.contains(key) : this.hiddenEntities.contains(key);
        }
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Jello entity culling");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    private CullingWorker() {
    }

    /** Starts a pass over {@code request}, which the caller must not touch until the returned pass is done. */
    public static Future<Result> submit(ClientLevel level, double camX, double camY, double camZ, Request request) {
        return EXECUTOR.submit(() -> run(level, camX, camY, camZ, request));
    }

    static Result run(ClientLevel level, double camX, double camY, double camZ, Request request) {
        long start = System.nanoTime();
        Sections sections = new Sections(level);
        LongOpenHashSet hiddenEntities = new LongOpenHashSet();
        LongOpenHashSet hiddenBlockEntities = new LongOpenHashSet();
        OcclusionRay.Opacity opacity = sections::opaque;
        for (int i = 0; i < request.size; i++) {
            int at = i * 6;
            boolean visible;
            try {
                visible = visible(camX, camY, camZ, request.boxes, at, opacity);
            } catch (Throwable ignored) {
                visible = true;
            }
            if (!visible) {
                (request.blockEntity[i] ? hiddenBlockEntities : hiddenEntities).add(request.keys[i]);
            }
        }
        return new Result(level, camX, camY, camZ, hiddenEntities, hiddenBlockEntities, request.size, System.nanoTime() - start);
    }

    /**
     * Points on a face the camera sees are at most this far apart (blocks), so a window a block wide seen face-on has a
     * line through it.
     */
    static final double GRID = 1.0;

    /**
     * True when a line from the camera reaches some point of the box without meeting an opaque block. Tried in turn: the
     * centre; the 8 corners (enough for anything showing round the edge of a wall); then a grid of points at most
     * {@link #GRID} apart on each face turned to the camera (for a mob seen only through a window or a gap).
     */
    public static boolean visible(double camX, double camY, double camZ, double[] boxes, int at, OcclusionRay.Opacity opacity) {
        double minX = boxes[at], minY = boxes[at + 1], minZ = boxes[at + 2];
        double maxX = boxes[at + 3], maxY = boxes[at + 4], maxZ = boxes[at + 5];
        if (camX >= minX && camX <= maxX && camY >= minY && camY <= maxY && camZ >= minZ && camZ <= maxZ) {
            return true;
        }
        if (OcclusionRay.clear(camX, camY, camZ, (minX + maxX) / 2.0, (minY + maxY) / 2.0, (minZ + maxZ) / 2.0, opacity)) {
            return true;
        }
        for (int corner = 0; corner < 8; corner++) {
            double x = (corner & 1) == 0 ? minX : maxX;
            double y = (corner & 2) == 0 ? minY : maxY;
            double z = (corner & 4) == 0 ? minZ : maxZ;
            if (OcclusionRay.clear(camX, camY, camZ, x, y, z, opacity)) {
                return true;
            }
        }
        return (camX < minX && face(camX, camY, camZ, 0, minX, minY, maxY, minZ, maxZ, opacity))
                || (camX > maxX && face(camX, camY, camZ, 0, maxX, minY, maxY, minZ, maxZ, opacity))
                || (camY < minY && face(camX, camY, camZ, 1, minY, minX, maxX, minZ, maxZ, opacity))
                || (camY > maxY && face(camX, camY, camZ, 1, maxY, minX, maxX, minZ, maxZ, opacity))
                || (camZ < minZ && face(camX, camY, camZ, 2, minZ, minX, maxX, minY, maxY, opacity))
                || (camZ > maxZ && face(camX, camY, camZ, 2, maxZ, minX, maxX, minY, maxY, opacity));
    }

    /**
     * The grid on one face, its corners left out (already tried). {@code axis} 0, 1 or 2 is the face's normal (x, y or z)
     * and {@code plane} its position on that axis; {@code a} and {@code b} span the face along the other two axes in
     * order (x before y before z).
     */
    private static boolean face(double camX, double camY, double camZ, int axis, double plane, double aMin, double aMax,
                                double bMin, double bMax, OcclusionRay.Opacity opacity) {
        int stepsA = Math.max(1, (int) Math.ceil((aMax - aMin) / GRID - 1.0E-9));
        int stepsB = Math.max(1, (int) Math.ceil((bMax - bMin) / GRID - 1.0E-9));
        for (int i = 0; i <= stepsA; i++) {
            double a = aMin + (aMax - aMin) * i / stepsA;
            for (int j = 0; j <= stepsB; j++) {
                if ((i == 0 || i == stepsA) && (j == 0 || j == stepsB)) {
                    continue;
                }
                double b = bMin + (bMax - bMin) * j / stepsB;
                boolean clear = switch (axis) {
                    case 0 -> OcclusionRay.clear(camX, camY, camZ, plane, a, b, opacity);
                    case 1 -> OcclusionRay.clear(camX, camY, camZ, a, plane, b, opacity);
                    default -> OcclusionRay.clear(camX, camY, camZ, a, b, plane, opacity);
                };
                if (clear) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Block opacity from the level's loaded sections, each looked up once per pass. Missing sections are clear. */
    private static final class Sections {
        private static final LevelChunkSection NONE = null;
        private final ClientLevel level;
        private final Long2ObjectOpenHashMap<LevelChunkSection> cache = new Long2ObjectOpenHashMap<>();
        private final LongOpenHashSet empty = new LongOpenHashSet();
        private long lastKey = Long.MIN_VALUE;
        private @Nullable LevelChunkSection last;

        Sections(ClientLevel level) {
            this.level = level;
        }

        boolean opaque(int x, int y, int z) {
            int sectionY = y >> 4;
            if (sectionY < this.level.getMinSectionY() || sectionY > this.level.getMaxSectionY()) {
                return false;
            }
            long key = SectionPos.asLong(x >> 4, sectionY, z >> 4);
            if (key != this.lastKey) {
                this.lastKey = key;
                this.last = this.section(key, x >> 4, sectionY, z >> 4);
            }
            LevelChunkSection section = this.last;
            return section != null && section.getBlockState(x & 15, y & 15, z & 15).isSolidRender();
        }

        private @Nullable LevelChunkSection section(long key, int sectionX, int sectionY, int sectionZ) {
            LevelChunkSection cached = this.cache.get(key);
            if (cached != null || this.empty.contains(key)) {
                return cached;
            }
            LevelChunkSection section = NONE;
            LevelChunk chunk = this.level.getChunkSource().getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
            if (chunk != null) {
                LevelChunkSection[] all = chunk.getSections();
                int index = this.level.getSectionIndexFromSectionY(sectionY);
                if (index >= 0 && index < all.length && !all[index].hasOnlyAir()) {
                    section = all[index];
                }
            }
            if (section == null) {
                this.empty.add(key);
            } else {
                this.cache.put(key, section);
            }
            return section;
        }
    }
}
