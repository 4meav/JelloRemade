package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.Snapshots;
import com.mentalfrostbyte.jello.atlas.data.TerrainSampler;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.WorldMaps;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.party.DemoPartyFeed;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.atlas.seed.SeedMap;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.WorldKeys;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The Atlas in the background: keeps the explored terrain of the current world, takes the timeline snapshots, walks the
 * route and ticks the party feed. The screen reads all of it from here.
 */
public final class Atlas {
    private static final int PER_TICK = 4;
    /** "Near my places": caves are kept within this many blocks of a waypoint. */
    private static final int NEAR_BLOCKS = 256;
    /** "Tell me when maps pass 1 GB". */
    private static final long SIZE_NOTICE = 1_000_000_000L;
    private static final Atlas INSTANCE = new Atlas();

    private final RouteSession route = new RouteSession();
    private @Nullable TerrainStore store;
    private @Nullable Snapshots snapshots;
    private @Nullable AtlasSettings settings;
    private String worldKey = "";
    private String sampledDimension = "";
    private final LongOpenHashSet sampled = new LongOpenHashSet();
    private int ticks;
    /** Screenshot scenarios take their own snapshots. */
    private boolean holdSnapshots;
    /** Screenshot scenarios stop sampling to compare the map before and after a move. */
    private volatile boolean holdSampling;
    /** True while "Clear this map" removes the folder; no store is opened meanwhile. */
    private volatile boolean clearing;
    private @Nullable List<BlockPos> places;
    private @Nullable Object placesDim;
    private int placesAt;

    private Atlas() {
    }

    public static Atlas get() {
        return INSTANCE;
    }

    /** Called once from the mod entry point. */
    public static void init() {
        EventBus.register(INSTANCE);
        TerrainStore.watchGameThread(() -> {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.isSameThread();
        }, FabricLoader.getInstance().isDevelopmentEnvironment());
        ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> {
            if (INSTANCE.store != null) {
                INSTANCE.store.saveAndWait();
            }
        });
    }

    public static Path directory() {
        return JelloFolder.dir().resolve("atlas");
    }

    public RouteSession route() {
        return this.route;
    }

    public AtlasSettings settings() {
        if (this.settings == null) {
            this.settings = AtlasSettings.load(directory().resolve("settings.json"));
        }
        return this.settings;
    }

    public void saveSettings() {
        this.settings().save(directory().resolve("settings.json"));
    }

    /** The store of the current world, opened on first use; null outside a world. */
    public @Nullable TerrainStore store() {
        this.open();
        return this.store;
    }

    public @Nullable Snapshots snapshots() {
        this.open();
        return this.snapshots;
    }

    public String worldKey() {
        return this.worldKey;
    }

    private void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || Client.getInstance().waypointsManager == null || this.clearing) {
            return;
        }
        String key = Client.getInstance().waypointsManager.getWorldKey();
        if (this.store != null && key.equals(this.worldKey)) {
            return;
        }
        if (this.store != null) {
            this.store.close();
        }
        this.route.clear();
        SeedMap.get().close();
        this.worldKey = key;
        Path world = directory().resolve(WorldKeys.safe(key));
        this.store = TerrainStore.open(world);
        this.store.name(worldName());
        this.snapshots = new Snapshots(world);
        this.sampled.clear();
        this.checkSize();
    }

    /** Opens this world's map again from its folder after saving it, running {@code whileClosed} between (development scenarios). */
    public void reopen(Runnable whileClosed) {
        if (this.store != null) {
            this.store.close();
            this.store.saveAndWait();
        }
        this.store = null;
        this.worldKey = "";
        whileClosed.run();
        this.open();
    }

    /** The world's name as the player knows it: the save's name, the server's name or address. */
    public static String worldName() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        if (mc.getCurrentServer() != null) {
            String name = mc.getCurrentServer().name;
            return name == null || name.isBlank() || name.equals("Minecraft Server") ? mc.getCurrentServer().ip : name;
        }
        return "World";
    }

    /** "Clear this map" for the world being played: removes its map and timeline, then starts an empty one. */
    public void clearMap(Runnable done) {
        TerrainStore old = this.store;
        if (old == null || this.clearing) {
            return;
        }
        Path world = old.dir();
        this.clearing = true;
        this.store = null;
        this.snapshots = null;
        old.clear(() -> Minecraft.getInstance().execute(() -> {
            this.clearing = false;
            this.store = TerrainStore.open(world);
            this.store.name(worldName());
            this.snapshots = new Snapshots(world);
            this.sampled.clear();
            done.run();
        }));
    }

    /** "Clear map" for another world's map folder (never the one being played). */
    public void clearWorld(Path dir, Runnable done) {
        Path root = directory().toAbsolutePath().normalize();
        Path target = dir.toAbsolutePath().normalize();
        TerrainStore current = this.store;
        if (!target.startsWith(root) || target.equals(root)
                || current != null && current.dir().toAbsolutePath().normalize().equals(target)) {
            return;
        }
        TerrainStore.deleteWorld(target, () -> Minecraft.getInstance().execute(done));
    }

    /** Looks at what every Atlas map takes and shows the 1 GB notice once when they pass it (Storage's switch). */
    private void checkSize() {
        IoScheduler.read(IoScheduler.Priority.PREFETCH, () -> {
            long total = WorldMaps.total(directory());
            Minecraft.getInstance().execute(() -> this.sizeChecked(total));
        });
    }

    private void sizeChecked(long total) {
        AtlasSettings settings = this.settings();
        if (total < SIZE_NOTICE) {
            if (settings.sizeNoticeShown) {
                settings.sizeNoticeShown = false;
                this.saveSettings();
            }
            return;
        }
        if (!settings.sizeNotice || settings.sizeNoticeShown || Client.getInstance().notificationManager == null) {
            return;
        }
        settings.sizeNoticeShown = true;
        this.saveSettings();
        Client.getInstance().notificationManager.send(JelloText.t("atlas.storage.notice.title", "Atlas maps pass 1 GB"),
                JelloText.t("atlas.storage.notice.body", "{0} on this computer. Storage in the Atlas shows each world.",
                        JelloNumbers.decimal(total / 1.0E9, 1) + " GB"));
    }

    /** Whether caves are kept at chunk ({@code x}, {@code z}): Storage's "Keep caves". */
    private boolean keepCaves(ClientLevel level, int x, int z) {
        return switch (this.settings().caves) {
            case EVERYWHERE -> true;
            case OFF -> false;
            case NEAR -> {
                if (this.places == null || this.placesDim != level.dimension() || this.ticks - this.placesAt >= 100) {
                    List<BlockPos> near = new ArrayList<>();
                    for (Waypoint waypoint : WaypointStore.current().all()) {
                        if (waypoint.dim().equals(level.dimension())) {
                            near.add(waypoint.pos());
                        }
                    }
                    this.places = near;
                    this.placesDim = level.dimension();
                    this.placesAt = this.ticks;
                }
                int bx = x * 16 + 8;
                int bz = z * 16 + 8;
                for (BlockPos place : this.places) {
                    long dx = place.getX() - bx;
                    long dz = place.getZ() - bz;
                    if (dx * dx + dz * dz <= NEAR_BLOCKS * NEAR_BLOCKS) {
                        yield true;
                    }
                }
                yield false;
            }
        };
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.sampled.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            onTickBody(event);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("atlas.tick", probe);
        }
    }

    private void onTickBody(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        this.open();
        if (this.store == null) {
            return;
        }
        this.ticks++;
        this.sample(mc, level);
        this.route.tick(mc);
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed != null) {
            feed.tick();
        } else if (Boolean.getBoolean("jello.atlas.demo")) {
            AtlasParty.install(new DemoPartyFeed(mc.player.blockPosition()));
        }
        if (this.ticks % 600 == 0) {
            this.store.save();
        }
        if (this.ticks % 200 == 100 && level.dimension().equals(Level.OVERWORLD) && !this.holdSnapshots) {
            this.maybeSnapshot(mc, day(level), false);
        }
    }

    public void holdSnapshots() {
        this.holdSnapshots = true;
    }

    public void holdSampling(boolean hold) {
        this.holdSampling = hold;
    }

    /** The in-game day, counting from 1. */
    public static int day(ClientLevel level) {
        return (int) (level.getDefaultClockTime() / 24000L) + 1;
    }

    /** Takes a timeline snapshot of the Overworld if one is due (or {@code force}d, for {@code day}). */
    public void maybeSnapshot(Minecraft mc, int day, boolean force) {
        if (this.store == null || this.snapshots == null || mc.player == null) {
            return;
        }
        String overworld = RouteSession.dimensionId(Level.OVERWORLD);
        if (!force && (!this.snapshots.due(day) || this.store.chunkCount(overworld) < 40)) {
            return;
        }
        BlockPos home = home(mc.player.blockPosition());
        this.store.save();
        this.snapshots.take(this.store, overworld, day, home.getX(), home.getZ(), System.currentTimeMillis(), null);
    }

    /** The Overworld home waypoint, or {@code fallback}. */
    public static BlockPos home(BlockPos fallback) {
        for (Waypoint waypoint : WaypointStore.current().all()) {
            if (waypoint.dim().equals(Level.OVERWORLD) && WaypointIcons.HOME.equals(waypoint.icon())) {
                return waypoint.pos();
            }
        }
        return fallback;
    }

    private void sample(Minecraft mc, ClientLevel level) {
        if (this.holdSampling) {
            return;
        }
        String dimension = RouteSession.dimensionId(level.dimension());
        if (!dimension.equals(this.sampledDimension)) {
            this.sampledDimension = dimension;
            this.sampled.clear();
        }
        ChunkPos centre = mc.player.chunkPosition();
        this.store.focus(dimension, mc.player.getBlockX(), mc.player.getBlockZ());
        if (this.ticks % 100 == 0) {
            // what is near may have been built on since
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    this.sampled.remove(ChunkPos.pack(centre.x() + dx, centre.z() + dz));
                }
            }
        }
        int radius = mc.options.getEffectiveRenderDistance() + 1;
        int done = 0;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                int step = dx == -ring || dx == ring || ring == 0 ? 1 : 2 * ring;
                for (int dz = -ring; dz <= ring; dz += step) {
                    int x = centre.x() + dx;
                    int z = centre.z() + dz;
                    long key = ChunkPos.pack(x, z);
                    if (this.sampled.contains(key)) {
                        continue;
                    }
                    LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                    if (chunk == null || chunk instanceof EmptyLevelChunk) {
                        continue;
                    }
                    this.sampled.add(key);
                    this.store.put(dimension, x, z, TerrainSampler.sample(level, chunk, this.store, this.keepCaves(level, x, z)));
                    if (++done >= PER_TICK) {
                        return;
                    }
                }
            }
        }
    }
}
