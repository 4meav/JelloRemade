package com.mentalfrostbyte.jello.ai.world;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * The live nav cache over the client world (plan 3.4). On the client thread, within {@link #TICK_BUDGET_NANOS} a tick,
 * it copies chunk sections (a cheap palette copy) around the player; one worker thread turns the copies into
 * {@link NavSection}s and casts Jello Legit's seen rays. Block update packets only queue positions (Netty thread);
 * the next tick reads the live blocks. Planners read {@link #world} from any thread and never wait.
 * <ul>
 *   <li>Sections: chunks within {@link #FINE_RADIUS} of the player. Leaving it drops them (summaries stay).</li>
 *   <li>Summaries and sky floors: every loaded chunk, kept out to {@link #SUMMARY_RADIUS}.</li>
 *   <li>Everything is dropped on world or dimension change. Memory only.</li>
 * </ul>
 */
public final class McNavWorld {
    public static final int FINE_RADIUS = 8;
    public static final int SUMMARY_RADIUS = 64;
    public static final long TICK_BUDGET_NANOS = 300_000L;
    public static final int SEEN_RAYS = 200;
    /** Changed blocks in one section in one tick past which the section is copied again whole. */
    private static final int RECOPY_AT = 48;
    private static final NavGrid EMPTY = new NavGrid(NavBlocks.TABLE, 0, 0);
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");
    private static McNavWorld instance;

    private final SeenMap seen = new SeenMap();
    private final SeenRays rays = new SeenRays(this.seen);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Jello AI world");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    /** Finished section conversions, put into the grid on the client thread so order stays simple. */
    private final ConcurrentLinkedQueue<Landed> landed = new ConcurrentLinkedQueue<>();
    /** Block positions from update packets (Netty thread). */
    private final ConcurrentLinkedQueue<Long> dirtyIn = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean looking = new AtomicBoolean();
    private volatile NavGrid grid = EMPTY;
    private volatile boolean trackSeen = true;
    private volatile long copied;
    private volatile long lastTickNanos;
    private volatile boolean workerFailed;

    // ---- client thread only ----
    private ClientLevel level;
    /** Columns to copy (inside the fine radius) or summarise. */
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    /** Columns whose sections are cached. */
    private final LongOpenHashSet fine = new LongOpenHashSet();
    /** Section key to the generation of its copy on the worker; a landing copy that is not the latest is dropped. */
    private final Long2IntOpenHashMap inFlight = new Long2IntOpenHashMap();
    /** Positions drained last tick: their packets have been handled by now. */
    private final LongArrayList dirty = new LongArrayList();
    /** Positions in sections still on the worker; re-read when the copy lands. */
    private final LongArrayList deferred = new LongArrayList();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private int generation;
    private int centerX = Integer.MIN_VALUE;
    private int centerZ = Integer.MIN_VALUE;

    private McNavWorld() {
    }

    /** The cache, started on first use. */
    public static synchronized McNavWorld get() {
        if (instance == null) {
            instance = new McNavWorld();
            EventBus.register(instance);
            ClientChunkEvents.CHUNK_LOAD.register(instance::chunkLoaded);
            ClientChunkEvents.CHUNK_UNLOAD.register(instance::chunkUnloaded);
        }
        return instance;
    }

    // ---- reading ----

    /** What a planner reads: the cache, or Jello Legit's view of it. */
    public NavWorld world(boolean legit) {
        NavGrid grid = this.grid;
        return legit ? new SeenView(grid, this.seen) : grid;
    }

    public NavGrid grid() {
        return this.grid;
    }

    public SeenMap seen() {
        return this.seen;
    }

    /** Feed the seen map (Jello Legit needs it; costs only worker time). On by default. */
    public void setTrackSeen(boolean on) {
        this.trackSeen = on;
    }

    /** Re-read a block next tick (the runner calls this after it breaks or places). Any thread. */
    public void markDirty(BlockPos pos) {
        this.dirtyIn.add(pos.asLong());
    }

    /** For the engine card and dev checks. */
    public Stats stats() {
        NavGrid grid = this.grid;
        return new Stats(grid.sectionCount(), grid.loadedColumns(), grid.columns().size(), grid.bytes() + this.seen.bytes(),
                this.copied, this.lastTickNanos / 1000, NavBlocks.TABLE.size(), NavBlocks.TABLE.full(), this.workerFailed);
    }

    /**
     * @param sections     sections cached
     * @param fineColumns  columns with sections
     * @param summaries    column summaries kept
     * @param bytes        rough memory held, seen map included
     * @param copied       sections converted since start
     * @param tickMicros   client-thread time of the last tick
     * @param navEntries   distinct nav entries (256 at most)
     * @param tableFull    a stand-in entry had to be used
     * @param workerFailed the worker threw (logged once)
     */
    public record Stats(int sections, int fineColumns, int summaries, long bytes, long copied, long tickMicros,
                        int navEntries, boolean tableFull, boolean workerFailed) {
    }

    // ---- events ----

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundBlockUpdatePacket packet) {
            this.dirtyIn.add(packet.getPos().asLong());
        } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates((pos, state) -> this.dirtyIn.add(pos.asLong()));
        }
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.level = null; // reset on the next tick, when the player is there
    }

    private void chunkLoaded(ClientLevel level, LevelChunk chunk) {
        if (level == this.level) {
            this.pending.add(NavWorld.columnKey(chunk.getPos().x(), chunk.getPos().z()));
        }
    }

    private void chunkUnloaded(ClientLevel level, LevelChunk chunk) {
        if (level == this.level) {
            int cx = chunk.getPos().x();
            int cz = chunk.getPos().z();
            long column = NavWorld.columnKey(cx, cz);
            this.pending.remove(column);
            this.fine.remove(column);
            this.dropSections(cx, cz);
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            onUpdateBody(event);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("ai.nav", probe);
        }
    }

    private void onUpdateBody(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }
        long start = System.nanoTime();
        if (level != this.level) {
            this.reset(level, player, mc.options.getEffectiveRenderDistance());
        }
        NavGrid grid = this.grid;
        this.land(grid);
        this.applyDirty(level, grid);
        int pcx = player.getBlockX() >> 4;
        int pcz = player.getBlockZ() >> 4;
        if (pcx != this.centerX || pcz != this.centerZ) {
            this.recenter(level, grid, pcx, pcz);
        }
        this.copy(level, grid, start + TICK_BUDGET_NANOS);
        if (this.trackSeen) {
            this.look(mc, player, grid);
        }
        this.lastTickNanos = System.nanoTime() - start;
    }

    // ---- client-thread work ----

    private void reset(ClientLevel level, LocalPlayer player, int renderDistance) {
        this.level = level;
        NavBlocks.reset();
        this.grid = new NavGrid(NavBlocks.TABLE, level.getMinY(), level.getMinY() + level.getHeight());
        this.seen.clear();
        this.pending.clear();
        this.fine.clear();
        this.inFlight.clear();
        this.dirty.clear();
        this.deferred.clear();
        this.dirtyIn.clear();
        this.landed.clear();
        this.centerX = Integer.MIN_VALUE;
        this.centerZ = Integer.MIN_VALUE;
        // Chunks that loaded before this tick: summaries for all, sections near the player (recenter adds those).
        int pcx = player.getBlockX() >> 4;
        int pcz = player.getBlockZ() >> 4;
        for (int dx = -renderDistance; dx <= renderDistance; dx++) {
            for (int dz = -renderDistance; dz <= renderDistance; dz++) {
                if (loaded(level, pcx + dx, pcz + dz)) {
                    this.pending.add(NavWorld.columnKey(pcx + dx, pcz + dz));
                }
            }
        }
    }

    private static boolean loaded(ClientLevel level, int cx, int cz) {
        return level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false) != null;
    }

    private void recenter(ClientLevel level, NavGrid grid, int pcx, int pcz) {
        this.centerX = pcx;
        this.centerZ = pcz;
        LongIterator it = this.fine.iterator();
        while (it.hasNext()) {
            long column = it.nextLong();
            int cx = (int) (column >> 32);
            int cz = (int) column;
            if (Math.max(Math.abs(cx - pcx), Math.abs(cz - pcz)) > FINE_RADIUS + 1) {
                it.remove();
                this.dropSections(cx, cz);
            }
        }
        for (int dx = -FINE_RADIUS; dx <= FINE_RADIUS; dx++) {
            for (int dz = -FINE_RADIUS; dz <= FINE_RADIUS; dz++) {
                long column = NavWorld.columnKey(pcx + dx, pcz + dz);
                if (!this.fine.contains(column) && loaded(level, pcx + dx, pcz + dz)) {
                    this.pending.add(column);
                }
            }
        }
        grid.trimColumns(pcx, pcz, SUMMARY_RADIUS);
        this.seen.trim(pcx, pcz, SUMMARY_RADIUS);
    }

    /** Drops a column's sections (the caller takes it out of {@link #fine}); its summary stays. */
    private void dropSections(int cx, int cz) {
        NavGrid grid = this.grid;
        grid.unloadColumn(cx, cz);
        for (int sy = grid.minY() >> 4; sy < grid.maxY() + 15 >> 4; sy++) {
            this.inFlight.remove(NavWorld.sectionKey(cx, sy, cz));
        }
    }

    /** Copies the nearest pending columns until the budget runs out. */
    private void copy(ClientLevel level, NavGrid grid, long deadline) {
        while (!this.pending.isEmpty() && System.nanoTime() < deadline) {
            long column = this.nearestPending();
            this.pending.remove(column);
            int cx = (int) (column >> 32);
            int cz = (int) column;
            LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) {
                continue;
            }
            // Inside the fine radius, or still cached in the ring just past it (a reloaded chunk is copied again).
            boolean inFine = Math.max(Math.abs(cx - this.centerX), Math.abs(cz - this.centerZ)) <= FINE_RADIUS
                    || this.fine.contains(column);
            if (inFine) {
                LevelChunkSection[] sections = chunk.getSections();
                int minSy = level.getMinSectionY();
                for (int i = 0; i < sections.length; i++) {
                    this.copySection(grid, sections[i], cx, minSy + i, cz);
                }
                this.fine.add(column);
            }
            short[] surface = this.summarise(grid, chunk, cx, cz, inFine);
            this.seen.setSky(cx, cz, surface);
        }
    }

    private long nearestPending() {
        long best = this.pending.firstLong();
        int bestDistance = Integer.MAX_VALUE;
        LongIterator it = this.pending.iterator();
        while (it.hasNext()) {
            long column = it.nextLong();
            int dx = (int) (column >> 32) - this.centerX;
            int dz = (int) column - this.centerZ;
            int distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = column;
            }
        }
        return best;
    }

    private void copySection(NavGrid grid, LevelChunkSection section, int cx, int sy, int cz) {
        long key = NavWorld.sectionKey(cx, sy, cz);
        if (section == null || section.hasOnlyAir()) {
            this.inFlight.remove(key);
            grid.put(cx, sy, cz, NavSection.AIR);
            return;
        }
        int gen = ++this.generation == 0 ? ++this.generation : this.generation;
        this.inFlight.put(key, gen);
        PalettedContainer<BlockState> copy = section.getStates().copy();
        this.worker.execute(() -> {
            try {
                this.landed.add(new Landed(grid, key, cx, sy, cz, gen, NavBlocks.section(copy)));
            } catch (RuntimeException e) {
                if (!this.workerFailed) {
                    this.workerFailed = true;
                    LOGGER.error("Jello AI world cache: section {} {} {} failed", cx, sy, cz, e);
                }
            }
        });
    }

    /** Surface heights, water and lava shares; returns the sky floor (same heights) for the seen map. */
    private short[] summarise(NavGrid grid, LevelChunk chunk, int cx, int cz, boolean loaded) {
        short[] surface = new short[256];
        int water = 0;
        int lava = 0;
        int minY = grid.minY();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz);
                if (y < minY) {
                    surface[lz << 4 | lx] = Short.MIN_VALUE;
                    continue;
                }
                surface[lz << 4 | lx] = (short) y;
                FluidState fluid = chunk.getFluidState(cx << 4 | lx, y, cz << 4 | lz);
                if (!fluid.isEmpty()) {
                    if (fluid.is(FluidTags.LAVA)) {
                        lava++;
                    } else {
                        water++;
                    }
                }
            }
        }
        grid.putColumn(cx, cz, new ColumnSummary(surface, Math.min(255, water), Math.min(255, lava), loaded));
        return surface;
    }

    /** Puts finished copies into the grid when they are still the latest for their section. */
    private void land(NavGrid grid) {
        Landed landed;
        while ((landed = this.landed.poll()) != null) {
            if (landed.grid != grid || !this.inFlight.containsKey(landed.key) || this.inFlight.get(landed.key) != landed.gen) {
                continue;
            }
            this.inFlight.remove(landed.key);
            grid.put(landed.sx, landed.sy, landed.sz, landed.section);
            this.copied++;
        }
    }

    /** Applies last tick's changed blocks, one section copy each; drains this tick's for next tick. */
    private void applyDirty(ClientLevel level, NavGrid grid) {
        LongArrayList work = this.dirty;
        if (!this.deferred.isEmpty()) {
            work.addAll(this.deferred);
            this.deferred.clear();
        }
        if (!work.isEmpty()) {
            Long2ObjectOpenHashMap<int[]> bySection = new Long2ObjectOpenHashMap<>();
            for (int i = 0; i < work.size(); i++) {
                long pos = work.getLong(i);
                int x = BlockPos.getX(pos);
                int y = BlockPos.getY(pos);
                int z = BlockPos.getZ(pos);
                long key = NavWorld.sectionKey(x >> 4, y >> 4, z >> 4);
                if (this.inFlight.containsKey(key)) {
                    this.deferred.add(pos);
                    continue;
                }
                this.raiseSky(level, x, z);
                if (!grid.hasSection(key)) {
                    continue; // not cached: copied whole when its column is
                }
                int[] batch = bySection.computeIfAbsent(key, k -> new int[1 + RECOPY_AT * 2 + 2]);
                int n = batch[0];
                if (n > RECOPY_AT) {
                    continue; // already going to be copied whole
                }
                batch[1 + n * 2] = NavSection.index(x & 15, y & 15, z & 15);
                batch[2 + n * 2] = NavBlocks.id(level.getBlockState(this.cursor.set(x, y, z)));
                batch[0] = n + 1;
            }
            for (var entry : bySection.long2ObjectEntrySet()) {
                long key = entry.getLongKey();
                int[] batch = entry.getValue();
                int n = batch[0];
                if (n > RECOPY_AT) {
                    this.recopy(level, grid, key);
                    continue;
                }
                int[] indexes = new int[n];
                int[] ids = new int[n];
                for (int i = 0; i < n; i++) {
                    indexes[i] = batch[1 + i * 2];
                    ids[i] = batch[2 + i * 2];
                }
                grid.setIds(key, n, indexes, ids);
            }
            work.clear();
        }
        Long pos;
        while ((pos = this.dirtyIn.poll()) != null) {
            work.add((long) pos);
        }
    }

    /** A block changed: the sky floor follows, so what is built over (a roof) no longer counts as seen from above. */
    private void raiseSky(ClientLevel level, int x, int z) {
        short[] floor = this.seen.sky(x >> 4, z >> 4);
        LevelChunk chunk = floor == null ? null : level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk != null) {
            int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
            floor[(z & 15) << 4 | x & 15] = y < level.getMinY() ? Short.MIN_VALUE : (short) y;
        }
    }

    private void recopy(ClientLevel level, NavGrid grid, long key) {
        int sx = (int) (key >> 42);
        int sz = (int) (key << 22 >> 42);
        int sy = (int) (key << 44 >> 44);
        LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
        if (chunk == null) {
            return;
        }
        int index = chunk.getSectionIndexFromSectionY(sy);
        if (index >= 0 && index < chunk.getSections().length) {
            this.copySection(grid, chunk.getSection(index), sx, sy, sz);
        }
    }

    /**
     * Hands this tick's view to the worker for the seen rays (skipped while the last one still runs, and while the
     * window is minimized: nothing is on screen to see; the rays start again the first tick after it comes back).
     */
    private void look(Minecraft mc, LocalPlayer player, NavGrid grid) {
        if (mc.getWindow().isIconified() || !this.looking.compareAndSet(false, true)) {
            return;
        }
        double ex = player.getX();
        double ey = player.getEyeY();
        double ez = player.getZ();
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        float fov = mc.options.fov().get();
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        int reach = Math.min(128, mc.options.getEffectiveRenderDistance() * 16);
        int bx = player.getBlockX();
        int by = player.getBlockY();
        int bz = player.getBlockZ();
        this.worker.execute(() -> {
            try {
                if (grid != this.grid) {
                    return; // the world changed meanwhile
                }
                this.rays.around(bx, by, bz, 1);
                this.rays.cast(grid, ex, ey, ez, yaw, pitch, fov, aspect, SEEN_RAYS, reach);
            } catch (RuntimeException e) {
                if (!this.workerFailed) {
                    this.workerFailed = true;
                    LOGGER.error("Jello AI world cache: seen rays failed", e);
                }
            } finally {
                this.looking.set(false);
            }
        });
    }

    private record Landed(NavGrid grid, long key, int sx, int sy, int sz, int gen, NavSection section) {
    }
}
