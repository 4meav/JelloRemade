package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The land the world's seed makes, for the Atlas: which seed and version count, whether they fit what the player has
 * explored, and the squares and structures to draw. All of it is worked out on this computer and kept in memory only; it
 * never goes into the {@link TerrainStore}, so nothing that reads the map (files, posters, parties, sync, Jello AI) can meet
 * it. Render thread.
 */
public final class SeedMap {
    /** Why predicted land is or isn't on the map. */
    public enum State {
        /** This world's seed isn't known. */
        NO_SEED,
        /** Jello Legit, and the server bans minimaps. */
        BANNED,
        /** The version the world was made in can't be worked out. */
        TOO_OLD,
        /** The player has it switched off. */
        OFF,
        /** The seed's world is being set up, or its first chunks are compared with the map. */
        STARTING,
        /** This dimension has none: a flat world, or one the game doesn't make. */
        NONE,
        /** The seed or version doesn't fit the explored land. */
        WRONG,
        SHOWN
    }

    /** Squares, structures and the fit check. Low priority: the game comes first. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors() >= 6 ? 2 : 1, task -> {
        Thread thread = new Thread(task, "atlas-seed");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    private static final List<ResourceKey<Level>> LEVELS = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
    private static final long LEGIT_AGAIN_MS = 1000;
    private static final SeedMap INSTANCE = new SeedMap();

    private record World(String key, TerrainStore store, long seed, SeedVersion version, boolean structures) {
    }

    /** A server to stand in for, with the version it says and the seed given for it (screenshot scenarios). */
    public record Pretend(@Nullable String says, OptionalLong seed) {
    }

    /** One dimension of the seed's world. */
    private static final class Place {
        final ResourceKey<Level> level;
        final String id;
        boolean asked;
        volatile @Nullable LandPredictor land;
        /** The game makes no noise land here. */
        volatile boolean none;
        @Nullable SeedTiles tiles;
        @Nullable SeedStructures structures;
        @Nullable SeedFit fit;

        Place(ResourceKey<Level> level) {
            this.level = level;
            this.id = RouteSession.dimensionId(level);
        }

        void close() {
            if (this.fit != null) {
                this.fit.stop();
            }
            if (this.tiles != null) {
                this.tiles.close();
            }
            if (this.structures != null) {
                this.structures.close();
            }
        }
    }

    private @Nullable World world;
    private final Map<ResourceKey<Level>, Place> places = new HashMap<>();
    private boolean banned;
    private long legitAt;
    private @Nullable Pretend pretend;

    private SeedMap() {
    }

    public static SeedMap get() {
        return INSTANCE;
    }

    // ------------------------------------------------------------------------------------------------ what counts

    /** The player's choices for this world. */
    public AtlasSettings.Predicted choices() {
        return Atlas.get().settings().predicted(Atlas.get().worldKey());
    }

    public OptionalLong seed() {
        return this.pretend != null ? this.pretend.seed() : SeedStore.current();
    }

    /** Whether this is the player's own world, whose seed the game knows. */
    public boolean ownWorld() {
        return this.pretend == null && SeedStore.isSingleplayer();
    }

    /** Whether structures can be worked out: for the version's placement, and not in an own world made without them. */
    public boolean hasStructures() {
        IntegratedServer server = this.ownWorld() ? Minecraft.getInstance().getSingleplayerServer() : null;
        return this.version().structures() && (server == null || server.getWorldGenSettings().options().generateStructures());
    }

    /** Acts as if the world being played were a server (screenshot scenarios), or no longer with null. */
    public void pretend(@Nullable Pretend server) {
        this.pretend = server;
    }

    /** Whether predicted land is switched on, if there is a seed for it. */
    public boolean on() {
        return this.choices().land && this.seed().isPresent();
    }

    /** Takes a seed the player typed for this server, and shows its land. */
    public void use(long seed) {
        if (this.pretend != null) {
            this.pretend = new Pretend(this.pretend.says(), OptionalLong.of(seed));
        } else {
            SeedStore.set(seed);
        }
        this.choices().land = true;
        Atlas.get().saveSettings();
    }

    /** The version the world was made in: the player's pick, or else {@link #suggested}. */
    public SeedVersion version() {
        SeedVersion picked = SeedVersion.byName(this.choices().version);
        return picked == null ? this.suggested() : picked;
    }

    public void pick(SeedVersion version) {
        this.choices().version = version == this.suggested() ? null : version.name();
        Atlas.get().saveSettings();
    }

    /** The row of the version this world runs now. */
    public SeedVersion suggested() {
        String says = this.serverSays();
        SeedVersion row = SeedVersion.named(says == null ? this.gameVersion() : says);
        return row == null ? SeedVersion.V26_3 : row;
    }

    /** The version number in what the server says it runs, or null when it doesn't say (and in singleplayer). */
    public @Nullable String serverSays() {
        if (this.pretend != null) {
            return this.pretend.says();
        }
        if (this.ownWorld()) {
            return null;
        }
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server == null || server.version == null ? null : SeedVersion.number(server.version.getString());
    }

    /** The version this game plays as. */
    public String gameVersion() {
        return this.ownWorld() ? ViaCompat.nativeVersion().name() : ViaCompat.targetVersion().name();
    }

    /** Jello Legit keeps predicted land off where the server bans minimaps. */
    public boolean banned() {
        long now = System.currentTimeMillis();
        if (now - this.legitAt > LEGIT_AGAIN_MS) {
            this.legitAt = now;
            this.banned = Client.getInstance().clientMode == ClientMode.LEGIT && bans(ServerLocks.here(), LocalDate.now());
        }
        return this.banned;
    }

    /** Whether a server's rules ban minimaps: predicted land shows at least as much as one. */
    static boolean bans(ServerRules.@Nullable Server server, LocalDate today) {
        ServerRules.Verdict verdict = ServerRules.book().verdict(server, "MiniMap", today);
        return verdict != null && verdict.locks();
    }

    // ------------------------------------------------------------------------------------------------ every frame

    /** Whether predicted land shows in a dimension, and why not. Starts what it takes to find out. */
    public State state(ResourceKey<Level> level) {
        State ahead = this.settled();
        if (ahead != null) {
            return ahead;
        }
        Place place = this.place(level);
        if (place.none) {
            return State.NONE;
        }
        if (place.land == null) {
            return State.STARTING;
        }
        SeedFit.Verdict verdict = this.fit(level).verdict();
        return verdict == SeedFit.Verdict.CHECKING ? State.STARTING : verdict == SeedFit.Verdict.WRONG ? State.WRONG : State.SHOWN;
    }

    /** What decides before anything has to be worked out, or null. Forgets another world's land. */
    private @Nullable State settled() {
        Atlas atlas = Atlas.get();
        TerrainStore store = atlas.store();
        OptionalLong seed = this.seed();
        SeedVersion version = seed.isEmpty() || store == null ? null : this.version();
        World now = version == null ? null : new World(atlas.worldKey(), store, seed.getAsLong(), version, this.hasStructures());
        if (now == null || !now.equals(this.world)) {
            this.close();
            this.world = now;
        }
        if (now == null) {
            return State.NO_SEED;
        }
        boolean banned = this.banned();
        if (banned || !version.possible() || !this.choices().land) {
            this.closePlaces();
            return banned ? State.BANNED : !version.possible() ? State.TOO_OLD : State.OFF;
        }
        return null;
    }

    private Place place(ResourceKey<Level> level) {
        Place place = this.places.computeIfAbsent(level, Place::new);
        World world = this.world;
        if (!place.asked && world != null) {
            place.asked = true;
            SeedWorld.preload().whenComplete((data, error) -> {
                if (error != null) {
                    place.none = true;
                    return;
                }
                POOL.execute(() -> {
                    try {
                        place.land = SeedWorld.dimension(world.seed(), level).map(dimension -> LandPredictor.of(dimension, world.version())).orElse(null);
                    } catch (RuntimeException e) {
                        Client.logger.warn("Atlas: the seed's {} failed", place.id, e);
                    }
                    place.none = place.land == null;
                });
            });
        }
        LandPredictor land = place.land;
        if (land != null && place.tiles == null && world != null) {
            place.tiles = new SeedTiles(land, world.store(), place.id, POOL);
            if (world.structures()) {
                place.structures = new SeedStructures(land.dimension(), POOL);
            }
        }
        return place;
    }

    // ------------------------------------------------------------------------------------------------ the fit

    /**
     * How the seed and version fit the player's map: by this dimension, or where too little of it is explored, by the one
     * with the most explored land.
     */
    public SeedFit.Result fit(ResourceKey<Level> level) {
        if (this.settled() != null) {
            return SeedFit.UNKNOWN;
        }
        SeedFit.Result here = this.check(level);
        if (here.verdict() != SeedFit.Verdict.TOO_LITTLE) {
            return here;
        }
        ResourceKey<Level> best = null;
        int most = SeedFit.LEAST - 1;
        for (ResourceKey<Level> other : LEVELS) {
            int explored = other.equals(level) || this.world == null ? 0 : this.world.store().chunkCount(RouteSession.dimensionId(other));
            if (explored > most) {
                most = explored;
                best = other;
            }
        }
        return best == null ? here : this.check(best);
    }

    private SeedFit.Result check(ResourceKey<Level> level) {
        Place place = this.place(level);
        if (place.none) {
            return SeedFit.UNKNOWN;
        }
        if (place.tiles == null) {
            return SeedFit.BEGINNING;
        }
        place.tiles.look();
        ExploredLand explored = place.tiles.explored();
        if (explored == null) {
            return SeedFit.BEGINNING;
        }
        if (place.fit == null) {
            place.fit = SeedFit.start(place.land, this.world.store(), place.id, explored, POOL);
        } else if (place.fit.outdated(explored.count())) {
            SeedFit next = SeedFit.start(place.land, this.world.store(), place.id, explored, POOL);
            next.after(place.fit.result());
            place.fit = next;
        }
        return place.fit.result();
    }

    private boolean checking() {
        for (Place place : this.places.values()) {
            if (place.fit != null && !place.fit.done()) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /**
     * The squares of a dimension for the part of the map between two corners, while its {@link #state} is SHOWN: call once
     * a frame. Null otherwise.
     */
    public @Nullable SeedTiles tiles(ResourceKey<Level> level, double x0, double z0, double x1, double z1, double pixelsPerBlock) {
        Place place = this.places.get(level);
        if (place == null || place.tiles == null) {
            return null;
        }
        for (Place other : this.places.values()) {
            if (other != place && other.tiles != null) {
                other.tiles.rest(SeedTiles.IDLE_BYTES);
            }
        }
        place.tiles.update(x0, z0, x1, z1, pixelsPerBlock, this.checking() ? 1 : 2);
        return place.tiles;
    }

    /** The structures of a dimension, or null where they aren't worked out or are switched off. */
    public @Nullable SeedStructures structures(ResourceKey<Level> level) {
        Place place = this.places.get(level);
        return place == null || !this.choices().structures ? null : place.structures;
    }

    /** The map is closed: work stops and the pictures go, the land stays for next time. */
    public void rest() {
        for (Place place : this.places.values()) {
            if (place.tiles != null) {
                place.tiles.rest(SeedTiles.IDLE_BYTES * 2);
            }
        }
    }

    private void closePlaces() {
        this.places.values().forEach(Place::close);
        this.places.clear();
    }

    /** Forgets everything worked out (the world was left). */
    public void close() {
        this.closePlaces();
        this.world = null;
    }

    /** Bytes held: land, then pictures. */
    public long[] bytes() {
        long land = 0;
        long pictures = 0;
        for (Place place : this.places.values()) {
            if (place.tiles != null) {
                land += place.tiles.landBytes();
                pictures += place.tiles.textureBytes();
            }
        }
        return new long[] {land, pictures};
    }
}
