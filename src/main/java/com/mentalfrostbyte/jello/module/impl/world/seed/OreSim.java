package com.mentalfrostbyte.jello.module.impl.world.seed;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.impl.world.seed.OreSimulator.Hit;
import com.mentalfrostbyte.jello.module.impl.world.seed.OreSimulator.Ore;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * OreSim: boxes on the ores the world seed puts in the chunks around you, one toggle per ore (new in the port).
 * Predictions come from {@link OreSimulator}, which runs 26.3's ore decoration for each chunk from the seed
 * ({@link SeedStore}: the integrated server's in singleplayer, {@code .seed} on a server). A few chunks are simulated
 * per tick, nearest first; chunks need their neighbours loaded, since vein placement reads the terrain.
 */
public class OreSim extends Module {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long BUDGET_NANOS = 4_000_000L;

    private final Map<Ore, BooleanSetting> toggles = new EnumMap<>(Ore.class);
    private final Long2ObjectOpenHashMap<List<Hit>> chunks = new Long2ObjectOpenHashMap<>();
    private long simulatedSeed;
    private @Nullable ResourceKey<Level> simulatedLevel;
    private EnumSet<Ore> simulatedOres = EnumSet.noneOf(Ore.class);
    private boolean warnedNoSeed;
    private boolean warnedError;

    public OreSim() {
        super(ModuleCategory.WORLD, "OreSim", "Shows ores predicted from the world seed");
        this.registerSetting(new NumberSetting<>("Range", "Chunks around you to predict", 5.0F, 1.0F, 10.0F, 1.0F));
        for (Ore ore : Ore.values()) {
            BooleanSetting toggle = new BooleanSetting(ore.displayName, "Show " + ore.displayName.toLowerCase() + " ore",
                    ore == Ore.DIAMOND || ore == Ore.ANCIENT_DEBRIS);
            this.toggles.put(ore, toggle);
            this.registerSetting(toggle);
        }
    }

    @Override
    public void onEnable() {
        this.warnedNoSeed = false;
        this.warnedError = false;
        this.chunks.clear();
        SeedWorld.preload();
    }

    @Override
    public void onDisable() {
        this.chunks.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.chunks.clear();
        this.warnedNoSeed = false;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        OptionalLong seed = SeedStore.current();
        if (seed.isEmpty()) {
            if (!this.warnedNoSeed) {
                this.warnedNoSeed = true;
                MinecraftUtil.addChatMessage("§f[§6Jello§f]§7 " + JelloText.t("modtext.oresim.needsSeed", "OreSim needs this server's seed: .seed <seed>"));
            }
            return;
        }
        Optional<SeedWorld.Dimension> dimension = SeedWorld.dimension(seed.getAsLong(), level.dimension());
        if (dimension.isEmpty()) {
            return;
        }

        EnumSet<Ore> wanted = this.enabledOres();
        if (seed.getAsLong() != this.simulatedSeed || level.dimension() != this.simulatedLevel || !wanted.equals(this.simulatedOres)) {
            this.chunks.clear();
            this.simulatedSeed = seed.getAsLong();
            this.simulatedLevel = level.dimension();
            this.simulatedOres = wanted;
        }

        int range = this.range();
        ChunkPos center = mc.player.chunkPosition();
        this.chunks.long2ObjectEntrySet().removeIf(entry -> distance(center, entry.getLongKey()) > range + 2);
        if (wanted.isEmpty()) {
            return;
        }

        long deadline = System.nanoTime() + BUDGET_NANOS;
        for (int ring = 0; ring <= range; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    int chunkX = center.x() + dx;
                    int chunkZ = center.z() + dz;
                    long key = ChunkPos.pack(chunkX, chunkZ);
                    if (this.chunks.containsKey(key) || !neighboursLoaded(level, chunkX, chunkZ)) {
                        continue;
                    }
                    this.chunks.put(key, this.simulate(dimension.get(), level, chunkX, chunkZ, wanted));
                    if (System.nanoTime() > deadline) {
                        return;
                    }
                }
            }
        }
    }

    private List<Hit> simulate(SeedWorld.Dimension dimension, ClientLevel level, int chunkX, int chunkZ, EnumSet<Ore> wanted) {
        List<Hit> hits = new ArrayList<>();
        try {
            OreSimulator.simulateChunk(dimension, level, chunkX, chunkZ, wanted, hits::add);
        } catch (RuntimeException e) {
            if (!this.warnedError) {
                this.warnedError = true;
                LOGGER.error("OreSim could not simulate chunk {} {}", chunkX, chunkZ, e);
            }
            return Collections.emptyList();
        }
        return hits;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.level == null || this.chunks.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(1.6F);
            for (List<Hit> hits : this.chunks.values()) {
                for (Hit hit : hits) {
                    if (!this.toggles.get(hit.ore()).getCurrentValue()) {
                        continue;
                    }
                    double x = hit.pos().getX() - cam.x;
                    double y = hit.pos().getY() - cam.y;
                    double z = hit.pos().getZ() - cam.z;
                    AABB box = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0);
                    int color = 0xFF000000 | hit.ore().color;
                    world.box(box, RenderUtil.applyAlpha(color, 0.18F));
                    world.wireBox(box, RenderUtil.applyAlpha(color, 0.75F));
                }
            }
        }
    }

    private EnumSet<Ore> enabledOres() {
        EnumSet<Ore> ores = EnumSet.noneOf(Ore.class);
        this.toggles.forEach((ore, toggle) -> {
            if (toggle.getCurrentValue()) {
                ores.add(ore);
            }
        });
        return ores;
    }

    private int range() {
        return Math.round(this.getNumberValueBySettingName("Range"));
    }

    /** The dimension the predictions are for. */
    public @Nullable ResourceKey<Level> simulatedLevel() {
        return this.simulatedLevel;
    }

    /** The predictions so far, per packed chunk position (for the in-game check). */
    public Long2ObjectMap<List<Hit>> predictions() {
        return this.chunks;
    }

    private static int distance(ChunkPos center, long packed) {
        return Math.max(Math.abs(ChunkPos.getX(packed) - center.x()), Math.abs(ChunkPos.getZ(packed) - center.z()));
    }

    private static boolean neighboursLoaded(ClientLevel level, int chunkX, int chunkZ) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                // ClientLevel.hasChunk is always true; the chunk cache knows what was received
                if (level.getChunkSource().getChunk(chunkX + dx, chunkZ + dz, ChunkStatus.FULL, false) == null) {
                    return false;
                }
            }
        }
        return true;
    }
}
