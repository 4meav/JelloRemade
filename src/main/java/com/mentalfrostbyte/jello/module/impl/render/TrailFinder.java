package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * TrailFinder (new parity module, no upstream code). Finds the chunks other players travelled through, logs which way
 * the trail runs and can follow it with Baritone.
 * <p>
 * Signals, per chunk the client has:
 * <ul>
 *     <li><b>Player traces</b>: blocks terrain generation does not scatter on its own: torches, beds, signs, shulker
 *     boxes, crafting tables, furnaces, lit portals, and outside the Overworld cobblestone and planks. Rails are left
 *     out: mineshafts lay them in long lines that look exactly like a trail. A chunk
 *     with at least "Min Traces" of them is on the trail. Villages are full of them, so with "Ignore Villages" every
 *     chunk within 5 chunks of a bell (each village has one at its meeting point) is left out. Other structures with
 *     torches (strongholds, mineshaft crossings) still count.</li>
 *     <li><b>Old and new chunks</b> ("Use New Chunks", NewChunks' detection): a chunk is new when the server sends a
 *     flowing-fluid block update within 10 s of the chunk itself (fresh terrain settles its fluids), and old when
 *     those 10 s pass without one. An old chunk with at least 3 new chunks among its 8 neighbours is a corridor of
 *     visited terrain through fresh terrain, so it is on the trail.</li>
 * </ul>
 * Direction: the trail is the biggest group of trail chunks in range (chunks up to 2 apart are connected, so a
 * village elsewhere stays out of it); its long axis, when it forms a line and not a blob, points to the end farther
 * from you, or the way you face when you stand inside it. Chat logs it when it is first found and
 * when it turns by more than 20°, at most every 10 s; ActiveMods shows "12 NE". "Auto Follow" sends Baritone (XZ
 * goal) to the trail chunk farthest ahead every 5 s.
 * <p>
 * Trail chunks are drawn as flat squares at your feet' level, through walls.
 */
public class TrailFinder extends Module {
    private static final long NEW_WINDOW_MS = 10_000L;
    private static final long LOG_INTERVAL_MS = 10_000L;
    private static final int CHUNKS_PER_TICK = 4;
    private static final int EVALUATE_TICKS = 10;
    private static final int FOLLOW_TICKS = 100;
    private static final int VILLAGE_RADIUS = 5;
    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private final NumberSetting<Integer> chunkRange;
    private final NumberSetting<Integer> minTraces;
    private final BooleanSetting useNewChunks;
    private final BooleanSetting ignoreVillages;
    private final BooleanSetting log;
    private final BooleanSetting autoFollow;
    private final ColorSetting color;

    /** Network thread writes, client thread reads. */
    private final Map<Long, Long> receivedAt = new ConcurrentHashMap<>();
    private final Set<Long> newChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> dirtyChunks = ConcurrentHashMap.newKeySet();
    /** Client thread: trace blocks per scanned chunk, and the scanned chunks that hold a bell. */
    private final Map<Long, Integer> traces = new ConcurrentHashMap<>();
    private final Set<Long> bells = ConcurrentHashMap.newKeySet();

    private volatile List<ChunkPos> trail = List.of();
    private volatile List<ChunkPos> line = List.of();
    private volatile @Nullable Double bearing;
    private volatile int villageChunks;
    private @Nullable Double loggedBearing;
    private long loggedAt;
    private int ticks;
    private @Nullable GotoHandle follow;
    private long followTarget;
    private boolean warnedNoPathing;

    public TrailFinder() {
        super(ModuleCategory.RENDER, "TrailFinder", "Finds and follows the trails of other players");
        this.registerSetting(this.chunkRange = new NumberSetting<>("Chunk Range", "Chunks checked around you", 8, 2, 16, 1));
        this.registerSetting(this.minTraces = new NumberSetting<>("Min Traces", "Player blocks a chunk needs to count", 3, 1, 16, 1));
        this.registerSetting(this.useNewChunks = new BooleanSetting("Use New Chunks", "Old chunks between new ones count as trail", true));
        this.registerSetting(this.ignoreVillages = new BooleanSetting("Ignore Villages", "Skips chunks near a village bell", true));
        this.registerSetting(this.log = new BooleanSetting("Log", "Logs the trail's direction in chat", true));
        this.registerSetting(this.autoFollow = new BooleanSetting("Auto Follow", "Follows the trail with Baritone", false));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", 0xFFFFD23B));
    }

    @Override
    public void onEnable() {
        this.reset();
    }

    @Override
    public void onDisable() {
        this.reset();
    }

    private void reset() {
        this.receivedAt.clear();
        this.newChunks.clear();
        this.dirtyChunks.clear();
        this.traces.clear();
        this.bells.clear();
        this.villageChunks = 0;
        this.trail = List.of();
        this.line = List.of();
        this.bearing = null;
        this.loggedBearing = null;
        this.loggedAt = 0L;
        this.stopFollowing();
        this.warnedNoPathing = false;
    }

    /** Trail chunks in range, as of the last evaluation. */
    public List<ChunkPos> trail() {
        return this.trail;
    }

    /** The biggest connected group of {@link #trail()} chunks: the trail that heading and Auto Follow use. */
    public List<ChunkPos> line() {
        return this.line;
    }

    /** The trail's bearing in degrees (0 north, 90 east), or null when there is no clear line. */
    public @Nullable Double bearing() {
        return this.bearing;
    }

    /** Trace blocks counted in {@code chunk}, or -1 when it was not scanned. */
    public int traceCount(ChunkPos chunk) {
        return this.traces.getOrDefault(chunk.pack(), -1);
    }

    /** Chunks with enough traces that "Ignore Villages" left out at the last evaluation. */
    public int villageChunks() {
        return this.villageChunks;
    }

    /** The active Auto Follow goto, or null. */
    public @Nullable GotoHandle followHandle() {
        return this.follow;
    }

    @Override
    public String getSuffix() {
        Double heading = this.bearing;
        if (heading != null) {
            return this.line.size() + " " + compass(heading);
        }
        int chunks = this.trail.size();
        return chunks == 0 ? null : String.valueOf(chunks);
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.reset();
    }

    /** Network thread: reads the packets only, never the world. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundLevelChunkWithLightPacket packet) {
            long key = ChunkPos.pack(packet.x(), packet.z());
            this.receivedAt.putIfAbsent(key, System.currentTimeMillis());
            this.dirtyChunks.add(key);
        } else if (event.getPacket() instanceof ClientboundBlockUpdatePacket packet) {
            this.blockChanged(packet.getPos(), packet.getBlockState());
        } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates(this::blockChanged);
        }
    }

    private void blockChanged(BlockPos pos, BlockState state) {
        long key = ChunkPos.pack(pos);
        this.dirtyChunks.add(key);
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty() || fluid.isSource()) {
            return;
        }
        Long received = this.receivedAt.get(key);
        if (received != null && System.currentTimeMillis() - received <= NEW_WINDOW_MS) {
            this.newChunks.add(key);
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        int range = this.chunkRange.getCurrentValue().intValue();
        ChunkPos center = mc.player.chunkPosition();
        this.traces.keySet().removeIf(key -> outside(key, center, range));
        this.bells.removeIf(key -> outside(key, center, range));
        this.receivedAt.keySet().removeIf(key -> outside(key, center, range * 2));
        this.newChunks.removeIf(key -> outside(key, center, range * 2));

        Predicate<BlockState> traceBlock = traceBlocks(mc.level);
        int budget = CHUNKS_PER_TICK;
        for (int dx = -range; dx <= range && budget > 0; dx++) {
            for (int dz = -range; dz <= range && budget > 0; dz++) {
                long key = ChunkPos.pack(center.x() + dx, center.z() + dz);
                if (this.traces.containsKey(key) && !this.dirtyChunks.contains(key)) {
                    continue;
                }
                LevelChunk chunk = mc.level.getChunkSource().getChunk(center.x() + dx, center.z() + dz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                this.dirtyChunks.remove(key);
                this.traces.put(key, countTraces(chunk, traceBlock));
                if (hasBell(chunk)) {
                    this.bells.add(key);
                } else {
                    this.bells.remove(key);
                }
                budget--;
            }
        }

        this.ticks++;
        if (this.ticks % EVALUATE_TICKS == 0) {
            this.evaluate(center, range);
        }
        if (!this.autoFollow.getCurrentValue()) {
            this.stopFollowing();
        } else if (this.ticks % FOLLOW_TICKS == 0) {
            this.followTrail();
        }
    }

    private static boolean outside(long key, ChunkPos center, int range) {
        ChunkPos pos = ChunkPos.unpack(key);
        return Math.abs(pos.x() - center.x()) > range || Math.abs(pos.z() - center.z()) > range;
    }

    private static Predicate<BlockState> traceBlocks(Level level) {
        boolean overworld = level.dimension() == Level.OVERWORLD;
        return state -> state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_TORCH)
                || state.is(Blocks.SOUL_WALL_TORCH) || state.is(BlockTags.BEDS)
                || state.is(BlockTags.ALL_SIGNS) || state.is(BlockTags.SHULKER_BOXES) || state.is(Blocks.CRAFTING_TABLE)
                || state.is(Blocks.FURNACE) || state.is(Blocks.NETHER_PORTAL)
                || !overworld && (state.is(Blocks.COBBLESTONE) || state.is(BlockTags.PLANKS));
    }

    private static int countTraces(LevelChunk chunk, Predicate<BlockState> traceBlock) {
        int count = 0;
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.hasOnlyAir() || !section.maybeHas(traceBlock)) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (traceBlock.test(section.getBlockState(x, y, z))) {
                            count++;
                        }
                    }
                }
            }
        }
        return count;
    }

    private static boolean hasBell(LevelChunk chunk) {
        for (LevelChunkSection section : chunk.getSections()) {
            if (!section.hasOnlyAir() && section.maybeHas(state -> state.is(Blocks.BELL))) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (section.getBlockState(x, y, z).is(Blocks.BELL)) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private boolean nearVillage(int x, int z) {
        for (long bell : this.bells) {
            ChunkPos pos = ChunkPos.unpack(bell);
            if (Math.abs(pos.x() - x) <= VILLAGE_RADIUS && Math.abs(pos.z() - z) <= VILLAGE_RADIUS) {
                return true;
            }
        }
        return false;
    }

    private boolean isOld(long key, long now) {
        Long received = this.receivedAt.get(key);
        return received != null && now - received > NEW_WINDOW_MS && !this.newChunks.contains(key);
    }

    private void evaluate(ChunkPos center, int range) {
        long now = System.currentTimeMillis();
        int min = this.minTraces.getCurrentValue().intValue();
        boolean useNew = this.useNewChunks.getCurrentValue();
        boolean skipVillages = this.ignoreVillages.getCurrentValue() && !this.bells.isEmpty();
        int skipped = 0;
        List<ChunkPos> found = new ArrayList<>();
        for (int dx = -range; dx <= range; dx++) {
            for (int dz = -range; dz <= range; dz++) {
                int x = center.x() + dx;
                int z = center.z() + dz;
                long key = ChunkPos.pack(x, z);
                Integer count = this.traces.get(key);
                boolean onTrail = count != null && count >= min;
                if (skipVillages && this.nearVillage(x, z)) {
                    skipped += onTrail ? 1 : 0;
                    continue;
                }
                if (!onTrail && useNew && this.isOld(key, now)) {
                    int newNeighbours = 0;
                    for (int nx = -1; nx <= 1; nx++) {
                        for (int nz = -1; nz <= 1; nz++) {
                            if ((nx != 0 || nz != 0) && this.newChunks.contains(ChunkPos.pack(x + nx, z + nz))) {
                                newNeighbours++;
                            }
                        }
                    }
                    onTrail = newNeighbours >= 3;
                }
                if (onTrail) {
                    found.add(new ChunkPos(x, z));
                }
            }
        }
        List<ChunkPos> main = biggestGroup(found);
        Double heading = heading(main);
        this.trail = List.copyOf(found);
        this.line = main;
        this.villageChunks = skipped;
        this.bearing = heading;

        if (heading != null && this.log.getCurrentValue() && now - this.loggedAt > LOG_INTERVAL_MS
                && (this.loggedBearing == null || angleBetween(heading, this.loggedBearing) > 20.0)) {
            MinecraftUtil.addChatMessage("TrailFinder - trail of " + main.size() + " chunks heading " + compass(heading)
                    + " (" + Math.round(heading) + "°)");
            this.loggedBearing = heading;
            this.loggedAt = now;
        }
    }

    /** The biggest group of {@code chunks} in which each chunk is at most 2 chunks from another one. */
    private static List<ChunkPos> biggestGroup(List<ChunkPos> chunks) {
        Set<ChunkPos> left = new HashSet<>(chunks);
        List<ChunkPos> best = List.of();
        while (!left.isEmpty()) {
            ChunkPos seed = left.iterator().next();
            left.remove(seed);
            List<ChunkPos> group = new ArrayList<>();
            ArrayDeque<ChunkPos> queue = new ArrayDeque<>(List.of(seed));
            while (!queue.isEmpty()) {
                ChunkPos chunk = queue.poll();
                group.add(chunk);
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        ChunkPos next = new ChunkPos(chunk.x() + dx, chunk.z() + dz);
                        if (left.remove(next)) {
                            queue.add(next);
                        }
                    }
                }
            }
            if (group.size() > best.size()) {
                best = group;
            }
        }
        return List.copyOf(best);
    }

    /** The bearing of the trail's long axis, or null with fewer than 3 chunks or when they do not form a line. */
    private static @Nullable Double heading(List<ChunkPos> chunks) {
        if (chunks.size() < 3) {
            return null;
        }
        double meanX = 0.0;
        double meanZ = 0.0;
        for (ChunkPos chunk : chunks) {
            meanX += chunk.x() + 0.5;
            meanZ += chunk.z() + 0.5;
        }
        meanX /= chunks.size();
        meanZ /= chunks.size();
        double sxx = 0.0;
        double szz = 0.0;
        double sxz = 0.0;
        for (ChunkPos chunk : chunks) {
            double dx = chunk.x() + 0.5 - meanX;
            double dz = chunk.z() + 0.5 - meanZ;
            sxx += dx * dx;
            szz += dz * dz;
            sxz += dx * dz;
        }
        double half = (sxx + szz) / 2.0;
        double spread = Math.sqrt(Math.max(0.0, half * half - (sxx * szz - sxz * sxz)));
        if (half + spread < 4.0 * Math.max(half - spread, 0.25)) {
            return null; // a blob, not a line
        }
        double theta = 0.5 * Math.atan2(2.0 * sxz, sxx - szz);
        double ax = Math.cos(theta);
        double az = Math.sin(theta);

        double playerX = mc.player.getX() / 16.0;
        double playerZ = mc.player.getZ() / 16.0;
        double ahead = Double.NEGATIVE_INFINITY;
        double behind = Double.POSITIVE_INFINITY;
        for (ChunkPos chunk : chunks) {
            double along = (chunk.x() + 0.5 - playerX) * ax + (chunk.z() + 0.5 - playerZ) * az;
            ahead = Math.max(ahead, along);
            behind = Math.min(behind, along);
        }
        boolean flip;
        if (behind < -1.0 && ahead > 1.0) {
            Vec3 look = mc.player.getLookAngle();
            flip = look.x * ax + look.z * az < 0.0; // inside the trail: keep going the way you face
        } else {
            flip = ahead < -behind;
        }
        if (flip) {
            ax = -ax;
            az = -az;
        }
        return (Math.toDegrees(Math.atan2(ax, -az)) + 360.0) % 360.0;
    }

    private static double angleBetween(double a, double b) {
        double diff = Math.abs(a - b) % 360.0;
        return diff > 180.0 ? 360.0 - diff : diff;
    }

    private static String compass(double bearing) {
        return COMPASS[(int) Math.round(bearing / 45.0) % 8];
    }

    private void followTrail() {
        Double heading = this.bearing;
        List<ChunkPos> chunks = this.line;
        if (heading == null || chunks.isEmpty()) {
            return;
        }
        PathingService pathing = PathingService.get();
        if (!pathing.isAvailable()) {
            if (!this.warnedNoPathing) {
                MinecraftUtil.addChatMessage("TrailFinder - Auto Follow needs Baritone: " + pathing.unavailableReason());
                this.warnedNoPathing = true;
            }
            return;
        }
        double ax = Math.sin(Math.toRadians(heading));
        double az = -Math.cos(Math.toRadians(heading));
        ChunkPos target = null;
        double best = 16.0; // at least a chunk ahead
        for (ChunkPos chunk : chunks) {
            double along = (chunk.getMiddleBlockX() - mc.player.getX()) * ax + (chunk.getMiddleBlockZ() - mc.player.getZ()) * az;
            if (along > best) {
                best = along;
                target = chunk;
            }
        }
        if (target == null || this.follow != null && target.pack() == this.followTarget) {
            return;
        }
        this.followTarget = target.pack();
        BlockPos goal = new BlockPos(target.getMiddleBlockX(), mc.player.getBlockY(), target.getMiddleBlockZ());
        GotoHandle handle = pathing.goTo(goal, mc.level.dimension(),
                new GotoOptions(GotoOptions.Precision.XZ_ONLY, 0, false, false, "Trail " + compass(heading)));
        if (handle.accepted()) {
            this.follow = handle;
        } else {
            MinecraftUtil.addChatMessage("TrailFinder - could not follow the trail: " + handle.failureReason());
            this.follow = null;
        }
    }

    private void stopFollowing() {
        if (this.follow != null) {
            this.follow.cancel();
            this.follow = null;
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        List<ChunkPos> chunks = this.trail;
        if (chunks.isEmpty() || mc.player == null) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue();
        double y = Math.floor(mc.player.getY()) + 0.02 - cam.y;

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        for (ChunkPos chunk : chunks) {
            double x = chunk.getMinBlockX() - cam.x;
            double z = chunk.getMinBlockZ() - cam.z;
            BoundingBox box = new BoundingBox(x, y, z, x + 16.0, y + 0.05, z + 16.0);
            RenderUtil.render3DColoredBox(box, RenderUtil.applyAlpha(base, 0.12F));
            RenderUtil.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(base, 0.6F));
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }
}
