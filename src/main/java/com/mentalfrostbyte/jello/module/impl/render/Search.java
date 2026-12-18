package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.search.ChunkRegion;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Search, its 1.16 name ("BlockESP", the Meteor name it had for a while, is a legacy name, so configs saved under it
 * still load). Same settings, same look: a wire box at α .14 around every matching block, through walls.
 * <p>
 * Rewritten scan (research 03 §9: "changed chunks are never rescanned; world reads happen off-thread"):
 * <ul>
 *     <li>scanned on the client thread, a few chunks per tick, from the chunk sections (air-only sections and sections
 *     whose palette cannot hold a listed block are skipped), the full height of the level;</li>
 *     <li>chunk, block and section-update packets mark their chunk dirty, so it is rescanned;</li>
 *     <li>"Holes" works (1.16 only looked at non-air blocks for its air test, so it never found one): air with
 *     obsidian or bedrock on all sides but up marks the block under it, as 1.16 intended.</li>
 * </ul>
 * "Blocks" is a {@link BlockListSetting}; it reads the old string list of block ids. "Hidden blocks" (beta 5, off by
 * default) adds the blocks the game does not draw: barriers, light blocks and structure voids.
 */
public class Search extends Module {
    private static final int CHUNKS_PER_TICK = 4;

    private static final List<Block> HIDDEN = List.of(Blocks.BARRIER, Blocks.LIGHT, Blocks.STRUCTURE_VOID);

    private final BooleanSetting showHolesSetting;
    private final BooleanSetting hiddenSetting;
    private final NumberSetting<Integer> tickDelay;
    private final NumberSetting<Float> chunkRangeSetting;
    private final BlockListSetting blocksToRenderSetting;
    private final ColorSetting renderColorSetting;
    private final Map<Long, ChunkRegion> chunkRegions = new ConcurrentHashMap<>();
    private final Set<Long> dirtyChunks = ConcurrentHashMap.newKeySet();
    private int tickCounter = 0;

    public Search() {
        super(ModuleCategory.RENDER, "Search", "Searches blocks through the world");
        this.addLegacyName("BlockESP");
        this.registerSetting(this.chunkRangeSetting = new NumberSetting<>("Chunk Range", "Range at which search scans blocks", 5.0F, 1.0F, 12.0F, 1.0F));
        this.registerSetting(this.tickDelay = new NumberSetting<>("Tick Delay", "Delay between each refresh (greatly increases performance)", 50, 0, 500, 50));
        this.registerSetting(this.showHolesSetting = new BooleanSetting("Holes", "Shows 1x1 explosion protection holes", false));
        this.registerSetting(this.hiddenSetting = new BooleanSetting("Hidden blocks",
                JelloText.t("module.search.hidden", "Also shows barriers, light blocks and structure voids"), false));
        this.registerSetting(this.renderColorSetting = new ColorSetting("Color", "The rendered block color", ClientColors.MID_GREY.getColor(), true));
        this.registerSetting(this.blocksToRenderSetting = new BlockListSetting("Blocks", "Blocks to render"));

        this.blocksToRenderSetting.addObserver(setting -> this.chunkRegions.clear());
        this.chunkRangeSetting.addObserver(setting -> this.chunkRegions.clear());
        this.showHolesSetting.addObserver(setting -> this.chunkRegions.clear());
        this.hiddenSetting.addObserver(setting -> this.chunkRegions.clear());
    }

    @Override
    public void onEnable() {
        this.chunkRegions.clear();
        this.dirtyChunks.clear();
        this.tickCounter = 0;
    }

    @Override
    public void onDisable() {
        this.chunkRegions.clear();
        this.dirtyChunks.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.chunkRegions.clear();
        this.dirtyChunks.clear();
    }

    /** Netty thread: only marks chunks dirty. */
    @EventTarget
    public void onPacketReceive(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundBlockUpdatePacket packet) {
            this.dirtyChunks.add(ChunkPos.pack(packet.getPos()));
        } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates((pos, state) -> this.dirtyChunks.add(ChunkPos.pack(pos)));
        } else if (event.getPacket() instanceof ClientboundLevelChunkWithLightPacket packet) {
            this.dirtyChunks.add(ChunkPos.pack(packet.x(), packet.z()));
        }
    }

    @EventTarget
    public void onPlayerTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (mc.player.tickCount < 20) {
            this.chunkRegions.clear();
            return;
        }

        int delay = this.tickDelay.getCurrentValue().intValue();
        boolean refresh = delay <= 0 || this.tickCounter++ % delay == 0;

        int range = this.chunkRangeSetting.getCurrentValue().intValue();
        ChunkPos center = mc.player.chunkPosition();
        this.chunkRegions.keySet().removeIf(key -> {
            ChunkPos pos = ChunkPos.unpack(key);
            return Math.abs(pos.x() - center.x()) > range || Math.abs(pos.z() - center.z()) > range;
        });

        int budget = CHUNKS_PER_TICK;
        for (int dx = -range; dx <= range && budget > 0; dx++) {
            for (int dz = -range; dz <= range && budget > 0; dz++) {
                long key = ChunkPos.pack(center.x() + dx, center.z() + dz);
                boolean known = this.chunkRegions.containsKey(key);
                boolean dirty = this.dirtyChunks.contains(key);
                if (known && !(dirty && refresh)) {
                    continue;
                }
                LevelChunk chunk = mc.level.getChunkSource().getChunk(center.x() + dx, center.z() + dz, ChunkStatus.FULL, false);
                if (chunk == null) {
                    continue;
                }
                this.dirtyChunks.remove(key);
                this.chunkRegions.put(key, new ChunkRegion(chunk.getPos().x(), chunk.getPos().z(), this.getFilteredBlocksInChunk(chunk)));
                budget--;
            }
        }
    }

    /** Matching blocks (and, with "Holes", hole floors) in {@code chunk}. Client thread only. */
    public List<BlockPos> getFilteredBlocksInChunk(LevelChunk chunk) {
        List<BlockPos> found = new ArrayList<>();
        Set<Block> wanted = new HashSet<>(this.blocksToRenderSetting.getCurrentValue());
        if (this.hiddenSetting.getCurrentValue()) {
            wanted.addAll(HIDDEN);
        }
        boolean holes = this.showHolesSetting.getCurrentValue();
        if (wanted.isEmpty() && !holes) {
            return found;
        }
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        for (int index = 0; index < sections.length; index++) {
            LevelChunkSection section = sections[index];
            if (section.hasOnlyAir()) {
                continue;
            }
            boolean hasWanted = !wanted.isEmpty() && section.maybeHas(state -> wanted.contains(state.getBlock()));
            boolean hasHoleBlocks = holes && section.maybeHas(state -> state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK));
            if (!hasWanted && !hasHoleBlocks) {
                continue;
            }
            int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        BlockPos pos = new BlockPos(baseX + x, baseY + y, baseZ + z);
                        if (hasWanted && wanted.contains(state.getBlock())) {
                            found.add(pos);
                        } else if (hasHoleBlocks && state.isAir() && this.isHole(pos)) {
                            found.add(pos.below());
                        }
                    }
                }
            }
        }
        return found;
    }

    private boolean isHole(BlockPos pos) {
        for (Direction direction : Direction.values()) {
            if (direction != Direction.UP) {
                BlockState neighbor = mc.level.getBlockState(pos.relative(direction));
                if (!neighbor.is(Blocks.OBSIDIAN) && !neighbor.is(Blocks.BEDROCK)) {
                    return false;
                }
            }
        }
        return true;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.level == null) {
            return;
        }
        int color = RenderUtil.applyAlpha(this.renderColorSetting.getCurrentValue(), 0.14F);
        Vec3 cam = WorldRender.cameraPos();
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.8F);
            for (ChunkRegion region : this.chunkRegions.values()) {
                for (BlockPos pos : region.blockPositions) {
                    double x = (double) pos.getX() - cam.x;
                    double y = (double) pos.getY() - cam.y;
                    double z = (double) pos.getZ() - cam.z;
                    world.wireBox(new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0), color);
                }
            }
        }
    }
}
