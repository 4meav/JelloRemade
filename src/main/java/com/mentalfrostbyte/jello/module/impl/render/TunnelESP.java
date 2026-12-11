package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TunnelESP (new parity module, no upstream code). Highlights straight player-dug tunnels: runs of at least "Min
 * Length" blocks whose cross-section is exactly 1 wide by 2 tall (walking tunnels) or 2 wide by 1 tall, open (no
 * collision, no fluid: air, torches, rails) and walled on every side by full solid blocks (stone, deepslate,
 * netherrack, ores). Natural caves are irregular, so they rarely keep those exact walls for several blocks.
 * <p>
 * Scanned on the client thread like BlockESP: a few chunks per tick, skipping sections with only air or with no open
 * block, cached per chunk and rescanned when a chunk or block packet touches it or a neighbour. A run belongs to the
 * chunk it starts in and may extend into the next one. Drawn through walls as "Box" (α .14 fill and .6 wire) or
 * "Outline" (wire only), one box per run.
 */
public class TunnelESP extends Module {
    private static final int CHUNKS_PER_TICK = 2;

    /** Cross-sections as (width across the run, height). */
    private static final int[][] SECTIONS = {{1, 2}, {2, 1}};

    private final NumberSetting<Integer> chunkRange;
    private final NumberSetting<Integer> minLength;
    private final ModeSetting mode;
    private final ColorSetting color;
    private final Map<Long, List<AABB>> tunnels = new ConcurrentHashMap<>();
    private final Set<Long> dirtyChunks = ConcurrentHashMap.newKeySet();

    public TunnelESP() {
        super(ModuleCategory.RENDER, "TunnelESP", "Shows tunnels dug by players");
        this.registerSetting(this.chunkRange = new NumberSetting<>("Chunk Range", "Chunks scanned around you", 4, 1, 8, 1));
        this.registerSetting(this.minLength = new NumberSetting<>("Min Length", "Shortest run counted as a tunnel", 4, 2, 16, 1));
        this.registerSetting(this.mode = new ModeSetting("Mode", "How tunnels are drawn", 0, "Box", "Outline"));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", 0xFF3BB7FF));
    }

    @Override
    public void onEnable() {
        this.tunnels.clear();
        this.dirtyChunks.clear();
    }

    @Override
    public void onDisable() {
        this.tunnels.clear();
        this.dirtyChunks.clear();
    }

    /** Every tunnel run found, as world-space boxes (client thread). */
    public List<AABB> allTunnels() {
        List<AABB> all = new ArrayList<>();
        this.tunnels.values().forEach(all::addAll);
        return all;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.tunnels.clear();
        this.dirtyChunks.clear();
    }

    /** Netty thread: only marks chunks dirty (and their neighbours, whose runs may reach into this chunk). */
    @EventTarget
    public void onPacketReceive(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundBlockUpdatePacket packet) {
            this.markDirty(packet.getPos().getX() >> 4, packet.getPos().getZ() >> 4);
        } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates((pos, state) -> this.markDirty(pos.getX() >> 4, pos.getZ() >> 4));
        } else if (event.getPacket() instanceof ClientboundLevelChunkWithLightPacket packet) {
            this.markDirty(packet.x(), packet.z());
        }
    }

    private void markDirty(int chunkX, int chunkZ) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                this.dirtyChunks.add(ChunkPos.pack(chunkX + dx, chunkZ + dz));
            }
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        int range = this.chunkRange.getCurrentValue().intValue();
        ChunkPos center = mc.player.chunkPosition();
        this.tunnels.keySet().removeIf(key -> {
            ChunkPos pos = ChunkPos.unpack(key);
            return Math.abs(pos.x() - center.x()) > range || Math.abs(pos.z() - center.z()) > range;
        });

        int budget = CHUNKS_PER_TICK;
        for (int dx = -range; dx <= range && budget > 0; dx++) {
            for (int dz = -range; dz <= range && budget > 0; dz++) {
                long key = ChunkPos.pack(center.x() + dx, center.z() + dz);
                if (this.tunnels.containsKey(key) && !this.dirtyChunks.contains(key)) {
                    continue;
                }
                LevelChunk chunk = mc.level.getChunkSource().getChunk(center.x() + dx, center.z() + dz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                this.dirtyChunks.remove(key);
                this.tunnels.put(key, this.scan(chunk));
                budget--;
            }
        }
    }

    /** The tunnel runs that start in {@code chunk}. Client thread only. */
    private List<AABB> scan(LevelChunk chunk) {
        List<AABB> found = new ArrayList<>();
        Level level = mc.level;
        int min = this.minLength.getCurrentValue().intValue();
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir() || !section.maybeHas(TunnelESP::isOpen)) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!isOpen(section.getBlockState(x, y, z))) {
                            continue;
                        }
                        pos.set(baseX + x, baseY + y, baseZ + z);
                        for (Direction along : new Direction[]{Direction.EAST, Direction.SOUTH}) {
                            for (int[] cross : SECTIONS) {
                                AABB run = runFrom(level, pos, along, cross[0], cross[1], min);
                                if (run != null) {
                                    found.add(run);
                                }
                            }
                        }
                    }
                }
            }
        }
        return found;
    }

    /**
     * The run starting at {@code start} (the low corner of its cross-section) going {@code along}, or null when no
     * run of at least {@code min} starts there.
     */
    private static AABB runFrom(Level level, BlockPos start, Direction along, int width, int height, int min) {
        if (!isSlice(level, start, along, width, height) || isSlice(level, start.relative(along.getOpposite()), along, width, height)) {
            return null;
        }
        int length = 1;
        while (length < 256 && isSlice(level, start.relative(along, length), along, width, height)) {
            length++;
        }
        if (length < min) {
            return null;
        }
        Direction across = along.getClockWise();
        BlockPos far = start.relative(along, length - 1).relative(across, width - 1).above(height - 1);
        return AABB.encapsulatingFullBlocks(start, far);
    }

    /** Whether the {@code width x height} cross-section at {@code origin} is open and walled on all four sides. */
    private static boolean isSlice(Level level, BlockPos origin, Direction along, int width, int height) {
        if (!isWall(level, origin.below())) {
            return false; // cheapest reject first: open air above ground has no floor
        }
        Direction across = along.getClockWise();
        for (int w = 0; w < width; w++) {
            for (int h = 0; h < height; h++) {
                if (!isOpen(level.getBlockState(origin.relative(across, w).above(h)))) {
                    return false;
                }
            }
        }
        for (int h = 0; h < height; h++) {
            if (!isWall(level, origin.relative(across, -1).above(h)) || !isWall(level, origin.relative(across, width).above(h))) {
                return false;
            }
        }
        for (int w = 0; w < width; w++) {
            if (!isWall(level, origin.relative(across, w).below()) || !isWall(level, origin.relative(across, w).above(height))) {
                return false;
            }
        }
        return true;
    }

    /** Walkable space: no collision and no fluid (air, torches, rails, signs). */
    private static boolean isOpen(BlockState state) {
        return state.getFluidState().isEmpty() && state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
    }

    private static boolean isWall(Level level, BlockPos pos) {
        return level.getBlockState(pos).isSolidRender();
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.tunnels.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue();
        boolean fill = this.mode.getCurrentValue().equals("Box");

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        for (List<AABB> runs : this.tunnels.values()) {
            for (AABB run : runs) {
                BoundingBox box = new BoundingBox(run.move(-cam.x, -cam.y, -cam.z));
                if (fill) {
                    RenderUtil.render3DColoredBox(box, RenderUtil.applyAlpha(base, 0.14F));
                }
                RenderUtil.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(base, 0.6F));
            }
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }
}
