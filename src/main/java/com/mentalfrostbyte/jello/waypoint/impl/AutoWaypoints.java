package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;
import com.mentalfrostbyte.jello.pathing.impl.PathingNotifier;
import com.mentalfrostbyte.jello.pathing.impl.SigmaPathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Waypoints Sigma adds by itself (MIGRATION_PLAN §8.2):
 * <ul>
 *   <li>DEATH where the player died (one block up, so it shows above the item pile), keeping the newest
 *   {@link PathingConfig#maxDeathWaypoints()}; removed once the player is back within 4 blocks after 30 s.</li>
 *   <li>PORTAL pairs: on every Overworld↔Nether trip, the portal walked into and the one arrived at, linked, so
 *   cross-dimension Goto can pick a portal. An existing portal waypoint within 8 blocks is reused.</li>
 * </ul>
 */
public final class AutoWaypoints {
    static final int DEATH_COLOR = 0xFFE0524F;
    static final int PORTAL_COLOR = 0xFFA03CFF;
    private static final int DEATH_CLEAR_RADIUS = 4;
    private static final long DEATH_CLEAR_AFTER_MS = 30_000;
    private static final int PORTAL_REUSE_RADIUS = 8;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final PathingConfig config;
    private final SigmaPathingService pathing;
    private boolean wasDead;
    private long lastDeathMs;
    /** Where the player last stood inside a portal, and in which dimension. */
    private @Nullable BlockPos portalPos;
    private @Nullable ResourceKey<Level> portalDim;
    /** Set by a dimension change after a portal; resolved on the first tick in the new dimension. */
    private @Nullable ResourceKey<Level> pendingFromDim;
    private @Nullable BlockPos pendingFromPos;
    /** The death waypoint made by the last death, for "Go back". */
    private @Nullable UUID lastDeathId;
    /** "Go back" pressed on the death screen: started once the player has respawned. */
    private @Nullable UUID goBackAfterRespawn;
    private int aliveTicks;
    private static @Nullable AutoWaypoints instance;
    private static boolean screenHookRegistered;

    public AutoWaypoints(PathingConfig config, SigmaPathingService pathing) {
        this.config = config;
        this.pathing = pathing;
        instance = this;
        if (!screenHookRegistered) {
            screenHookRegistered = true;
            ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> onScreenInit(screen, width, height));
        }
    }

    // ---- Go back ----

    /** The waypoint of the last death in this world (or the newest death waypoint), or null. */
    public static @Nullable Waypoint latestDeath() {
        WaypointStore store = WaypointStore.current();
        if (instance != null && instance.lastDeathId != null) {
            Optional<Waypoint> last = store.byId(instance.lastDeathId);
            if (last.isPresent()) {
                return last.get();
            }
        }
        return store.all().stream().filter(waypoint -> waypoint.type() == Waypoint.Type.DEATH)
                .max(Comparator.comparingLong(waypoint -> createdAt(store, waypoint))).orElse(null);
    }

    /**
     * "Go back" (death toast, Maps card, Hub): paths to the death waypoint, through a portal if it is in the other
     * dimension. Arriving within 4 blocks clears the waypoint after 30 s, as any death waypoint.
     */
    public static GotoHandle goBack(Waypoint death) {
        return PathingService.get().goTo(death, GotoOptions.defaults(death.name()));
    }

    /** The death screen gets a "Go back" button: respawn, then path to where you died. */
    private static void onScreenInit(Screen screen, int width, int height) {
        AutoWaypoints self = instance;
        // The death screen opens before the tick that saves the death waypoint, so look it up on press.
        if (!(screen instanceof DeathScreen) || self == null || !PathingService.get().isAvailable() || !self.config.deathWaypoints()) {
            return;
        }
        Screens.getWidgets(screen).add(Button.builder(Component.literal(JelloText.t("waypoints.deathScreen.goBack", "Go back")), button -> {
            Minecraft mc = Minecraft.getInstance();
            Waypoint death = latestDeath();
            if (mc.player != null && death != null) {
                self.goBackAfterRespawn = death.id();
                self.aliveTicks = 0;
                button.active = false;
                mc.player.respawn();
            }
        }).bounds(width / 2 - 100, height / 4 + 120, 200, 20).build());
    }

    private void tickGoBack(LocalPlayer player) {
        if (this.goBackAfterRespawn == null) {
            return;
        }
        if (player.isDeadOrDying()) {
            this.aliveTicks = 0;
            return;
        }
        if (++this.aliveTicks < 10) {
            return; // let the respawn settle (new level, chunks) before Baritone plans
        }
        Optional<Waypoint> death = WaypointStore.current().byId(this.goBackAfterRespawn);
        this.goBackAfterRespawn = null;
        if (death.isPresent()) {
            GotoHandle handle = goBack(death.get());
            if (!handle.accepted()) {
                PathingNotifier.send(JelloText.t("waypoints.notice.goBack", "Go back"), Objects.requireNonNullElse(handle.failureReason(), JelloText.t("waypoints.notice.cantGoBack", "Can't go back")));
            }
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        this.trackDeath(player, dim);
        this.tickGoBack(player);
        if (this.pendingFromDim != null && !this.pendingFromDim.equals(dim)) {
            this.recordPortalPair(this.pendingFromDim, this.pendingFromPos, dim, player.blockPosition());
            this.pendingFromDim = null;
            this.pendingFromPos = null;
        }
        if (player.portalProcess != null && player.portalProcess.isInsidePortalThisTick()) {
            this.portalPos = player.portalProcess.getEntryPosition();
            this.portalDim = dim;
        }
    }

    /** Join or dimension change: a recent portal entry in another dimension becomes a pending pair. */
    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        Minecraft mc = Minecraft.getInstance();
        ResourceKey<Level> dim = mc.level != null ? mc.level.dimension() : null;
        if (this.portalDim != null && this.portalPos != null && (dim == null || !dim.equals(this.portalDim))) {
            this.pendingFromDim = this.portalDim;
            this.pendingFromPos = this.portalPos;
        }
        this.portalDim = null;
        this.portalPos = null;
        // Joining a world where you are already dead (you quit on the death screen) is not a new death.
        this.wasDead = true;
    }

    private void trackDeath(LocalPlayer player, ResourceKey<Level> dim) {
        boolean dead = player.isDeadOrDying();
        if (dead && !this.wasDead) {
            this.onDeath(player.blockPosition(), dim);
        }
        this.wasDead = dead;
        if (!dead && this.lastDeathMs != 0 && System.currentTimeMillis() - this.lastDeathMs > DEATH_CLEAR_AFTER_MS) {
            WaypointStore store = WaypointStore.current();
            for (Waypoint waypoint : store.inDimension(dim)) {
                if (waypoint.type() == Waypoint.Type.DEATH
                        && waypoint.pos().distSqr(player.blockPosition()) <= DEATH_CLEAR_RADIUS * DEATH_CLEAR_RADIUS) {
                    store.remove(waypoint.id());
                }
            }
        }
    }

    private void onDeath(BlockPos pos, ResourceKey<Level> dim) {
        this.pathing.onPlayerDeath();
        this.lastDeathMs = System.currentTimeMillis();
        if (!this.config.deathWaypoints()) {
            return;
        }
        WaypointStore store = WaypointStore.current();
        Waypoint death = Waypoint.create("Death " + LocalTime.now().format(TIME), pos.above(), dim, DEATH_COLOR, WaypointIcons.DEATH, Waypoint.Type.DEATH);
        store.add(death);
        this.lastDeathId = death.id();
        if (this.pathing.isAvailable()) {
            PathingNotifier.send(PathingNotifier.diedTitle(), JelloText.t("waypoints.notice.savedDeath", "Saved {0}. Go back from the death screen, Maps or the Hub.", death.name()));
        }
        List<Waypoint> deaths = store.all().stream().filter(waypoint -> waypoint.type() == Waypoint.Type.DEATH)
                .sorted(Comparator.comparingLong((Waypoint waypoint) -> createdAt(store, waypoint)).reversed()).toList();
        for (int i = Math.max(1, this.config.maxDeathWaypoints()); i < deaths.size(); i++) {
            store.remove(deaths.get(i).id());
        }
    }

    private static long createdAt(WaypointStore store, Waypoint waypoint) {
        if (store instanceof JsonWaypointStore json) {
            return json.createdAt(waypoint.id());
        }
        return store.all().indexOf(waypoint);
    }

    void recordPortalPair(ResourceKey<Level> fromDim, @Nullable BlockPos fromPos, ResourceKey<Level> toDim, BlockPos toPos) {
        if (!this.config.portalWaypoints() || fromPos == null || !DimensionMath.isPortalLinked(fromDim, toDim)) {
            return;
        }
        WaypointStore store = WaypointStore.current();
        Waypoint entry = portalAt(store, fromDim, fromPos, toDim);
        Waypoint exit = portalAt(store, toDim, toPos, fromDim);
        if (store instanceof JsonWaypointStore json
                && !json.linkedPortal(entry.id()).map(Waypoint::id).equals(Optional.of(exit.id()))) {
            json.link(entry.id(), exit.id());
        }
    }

    /** The PORTAL waypoint near {@code pos}, added if there is none. */
    private static Waypoint portalAt(WaypointStore store, ResourceKey<Level> dim, BlockPos pos, ResourceKey<Level> leadsTo) {
        for (Waypoint waypoint : store.inDimension(dim)) {
            if (waypoint.type() == Waypoint.Type.PORTAL && waypoint.pos().distSqr(pos) <= PORTAL_REUSE_RADIUS * PORTAL_REUSE_RADIUS) {
                return waypoint;
            }
        }
        Waypoint created = Waypoint.create("Portal to " + DimensionMath.englishName(leadsTo), pos, dim, PORTAL_COLOR,
                WaypointIcons.PORTAL, Waypoint.Type.PORTAL);
        store.add(created);
        return created;
    }
}
