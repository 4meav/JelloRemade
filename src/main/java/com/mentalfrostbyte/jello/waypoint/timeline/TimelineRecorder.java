package com.mentalfrostbyte.jello.waypoint.timeline;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The timeline: where you were (a point every 2 s, sparser while you stand still) and pinned events, per world and
 * dimension, for the last few hours (1–72, default 24). Kept in memory for the current world and dimension and
 * appended to {@code sigma5/timeline/<world>/<dimension>.jsonl} on the I/O thread every 10 s; older lines are
 * compacted away on load and every 10 minutes. Client thread only; nothing runs per frame.
 * <p>Other players are never tracked: meeting one pins "Met X" at <em>your</em> position, once per 10 minutes.
 * The Timeline module turns it on; a world can be switched off ({@link #setWorldOff}).
 */
public final class TimelineRecorder {
    public record Point(long t, float x, float y, float z) {
    }

    private static final long POINT_EVERY_MS = 2_000;
    private static final long STILL_EVERY_MS = 60_000;
    private static final double MOVED = 1.0;
    private static final long FLUSH_EVERY_MS = 10_000;
    private static final long COMPACT_EVERY_MS = 10 * 60_000;
    private static final long MET_AGAIN_MS = 10 * 60_000;
    private static final double MET_RANGE = 64.0;
    private static final Pattern COORDS = Pattern.compile("(?<![\\w.])-?\\d{2,7}[ ,/]+(?:-?\\d{1,3}[ ,/]+)?-?\\d{2,7}(?![\\w.])");

    private static boolean enabled;
    private static int hours = 24;
    private static boolean registered;

    // the loaded world and dimension
    private static @Nullable String world;
    private static @Nullable ResourceKey<Level> dimension;
    private static @Nullable Path file;
    private static int generation;
    private static final List<Point> POINTS = new ArrayList<>();
    private static final List<TimelineEvent> EVENTS = new ArrayList<>();
    private static final List<String> PENDING = new ArrayList<>();
    private static int revision;

    private static long lastPointAt;
    private static long lastFlushAt;
    private static long lastCompactAt;
    private static long lastSecondAt;
    private static boolean joinPending;
    private static @Nullable Set<UUID> knownWaypoints;
    private static final Map<String, Long> MET = new HashMap<>();
    private static boolean chainWasRunning;
    private static @Nullable String chainName;
    private static boolean listening;
    private static @Nullable BlockPos containerPos;
    private static @Nullable Set<String> offWorlds;
    private static long diedAt;

    private TimelineRecorder() {
    }

    // ---- settings ----

    public static void setEnabled(boolean on) {
        register();
        if (enabled == on) {
            return;
        }
        enabled = on;
        if (!on) {
            flush();
            unload();
        }
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setHours(int value) {
        hours = Math.max(1, Math.min(72, value));
    }

    public static int hours() {
        return hours;
    }

    /** The oldest time kept. */
    public static long since() {
        return System.currentTimeMillis() - hours * 3_600_000L;
    }

    /** Recording now: on, in a world that isn't switched off. */
    public static boolean recording() {
        return enabled && world != null && !isWorldOff(world);
    }

    public static @Nullable String world() {
        return world;
    }

    public static boolean isWorldOff(@Nullable String key) {
        return key != null && offWorlds().contains(key);
    }

    /** "Off on this server": nothing is recorded in {@code key} until it is switched back on. */
    public static void setWorldOff(String key, boolean off) {
        Set<String> set = offWorlds();
        if (off ? set.add(key) : set.remove(key)) {
            List<String> lines = new ArrayList<>(set);
            TimelineFile.run(() -> TimelineFile.writeLines(TimelineFile.root().resolve("off.txt"), lines));
        }
    }

    private static Set<String> offWorlds() {
        if (offWorlds == null) {
            offWorlds = new HashSet<>(TimelineFile.readLines(TimelineFile.root().resolve("off.txt")));
            offWorlds.removeIf(String::isBlank);
        }
        return offWorlds;
    }

    /** Clears this world's timeline, in memory and on disk. */
    public static void clearWorld() {
        String key = world != null ? world : currentWorldKey();
        POINTS.clear();
        EVENTS.clear();
        PENDING.clear();
        revision++;
        generation++; // a load still running for it is dropped
        if (key != null) {
            TimelineFile.run(() -> TimelineFile.deleteWorld(key));
        }
    }

    /** Maps offers the timeline once; true after the offer was answered. */
    public static boolean offered() {
        return Files.exists(TimelineFile.root().resolve("offered"));
    }

    public static void markOffered() {
        TimelineFile.run(() -> TimelineFile.writeLines(TimelineFile.root().resolve("offered"), List.of("1")));
    }

    // ---- reading (client thread) ----

    /** Positions of the current dimension, oldest first. Live: read, don't keep. */
    public static List<Point> points() {
        return Collections.unmodifiableList(POINTS);
    }

    /** Events of the current dimension, oldest first. Live: read, don't keep. */
    public static List<TimelineEvent> events() {
        return Collections.unmodifiableList(EVENTS);
    }

    /** Changes whenever points or events change. */
    public static int revision() {
        return revision;
    }

    /** Your position at {@code t} (between the two nearest points), or null outside the recorded span. */
    public static double @Nullable [] positionAt(long t) {
        int n = POINTS.size();
        if (n == 0 || t < POINTS.get(0).t()) {
            return null;
        }
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (POINTS.get(mid).t() <= t) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        Point a = POINTS.get(lo);
        if (lo == n - 1) {
            return new double[]{a.x(), a.y(), a.z()};
        }
        Point b = POINTS.get(lo + 1);
        float f = b.t() == a.t() ? 0 : (float) (t - a.t()) / (b.t() - a.t());
        if (gap(a, b)) {
            f = f < 0.5F ? 0 : 1;
        }
        return new double[]{a.x() + (b.x() - a.x()) * f, a.y() + (b.y() - a.y()) * f, a.z() + (b.z() - a.z()) * f};
    }

    /** True between two points that are a teleport, a respawn or a long absence apart: no line joins them. */
    public static boolean gap(Point a, Point b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double blocks = Math.sqrt(dx * dx + dz * dz);
        long ms = b.t() - a.t();
        return blocks > 40 || (ms > 5 * 60_000 && blocks > 8);
    }

    // ---- recording ----

    private static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> joinPending = true);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            LocalPlayer player = client.player;
            if (recording() && player != null) {
                event(TimelineEvent.Kind.LEAVE, player.getX(), player.getY(), player.getZ(), JelloText.t("waypoints.timeline.left", "Left the game"), null);
            }
            flush();
            unload();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> flush());
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, timestamp) -> {
            Minecraft mc = Minecraft.getInstance();
            if (sender != null && mc.player != null && sender.id().equals(mc.player.getUUID())) {
                return;
            }
            onChat(message);
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) {
                onChat(message);
            }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> onScreenInit(screen));
    }

    /** Once a tick from the module; real work at most once a second. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!enabled || player == null || mc.level == null) {
            return;
        }
        String key = currentWorldKey();
        if (key == null) {
            return;
        }
        if (!key.equals(world) || !mc.level.dimension().equals(dimension)) {
            ResourceKey<Level> from = dimension;
            boolean sameWorld = key.equals(world);
            load(key, mc.level.dimension());
            if (sameWorld && from != null && recording()) {
                event(TimelineEvent.Kind.DIMENSION, player.getX(), player.getY(), player.getZ(),
                        JelloText.t("waypoints.timeline.entered", "Entered {0}", dimensionName(mc.level.dimension())), JelloText.t("waypoints.timeline.from", "From {0}", dimensionName(from)));
            }
        }
        if (!recording()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (joinPending) {
            joinPending = false;
            event(TimelineEvent.Kind.JOIN, player.getX(), player.getY(), player.getZ(), JelloText.t("waypoints.timeline.joined", "Joined the game"), null);
        }
        if (now - lastPointAt >= POINT_EVERY_MS && player.isAlive()) {
            recordPoint(player, now);
        }
        if (now - lastSecondAt >= 1_000) {
            lastSecondAt = now;
            pollWaypoints();
            pollChain(player);
            pollPlayers(mc, player, now);
            listenToPathing();
        }
        if (now - lastFlushAt >= FLUSH_EVERY_MS) {
            flush();
        }
        if (now - lastCompactAt >= COMPACT_EVERY_MS) {
            lastCompactAt = now;
            compact();
        }
    }

    private static void recordPoint(LocalPlayer player, long now) {
        Point last = POINTS.isEmpty() ? null : POINTS.get(POINTS.size() - 1);
        if (last != null) {
            double dx = player.getX() - last.x(), dy = player.getY() - last.y(), dz = player.getZ() - last.z();
            boolean moved = dx * dx + dy * dy + dz * dz >= MOVED * MOVED;
            if (!moved && now - last.t() < STILL_EVERY_MS) {
                return;
            }
        }
        lastPointAt = now;
        Point point = new Point(now, (float) player.getX(), (float) player.getY(), (float) player.getZ());
        POINTS.add(point);
        PENDING.add(TimelineFile.line(point));
        revision++;
    }

    /** Pins an event at a position (yours). Ignored while not recording. */
    public static void event(TimelineEvent.Kind kind, double x, double y, double z, String label, @Nullable String detail) {
        if (!recording()) {
            return;
        }
        TimelineEvent event = new TimelineEvent(System.currentTimeMillis(), kind, x, y, z, label,
                detail == null ? null : detail.length() > 240 ? detail.substring(0, 239) + "…" : detail);
        EVENTS.add(event);
        PENDING.add(TimelineFile.line(event));
        revision++;
    }

    /** Your death, with the death message the server sent (packet hook from the module). */
    public static void onCombatKill(ClientboundPlayerCombatKillPacket packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && packet.playerId() == player.getId()) {
            diedAt = System.currentTimeMillis();
            event(TimelineEvent.Kind.DEATH, player.getX(), player.getY(), player.getZ(), JelloText.t("waypoints.timeline.died", "Died"), packet.message().getString());
        }
    }

    private static void onChat(Component message) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!recording() || player == null) {
            return;
        }
        if (System.currentTimeMillis() - diedAt < 3_000) {
            return; // your death message and its echoes are the death pin already
        }
        String text = message.getString().replaceAll("§.", "");
        String name = player.getGameProfile().name().toLowerCase(Locale.ROOT);
        boolean mentions = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(name) + "(?![A-Za-z0-9_])")
                .matcher(text.toLowerCase(Locale.ROOT)).find();
        // your own "<you> ..." line as the server echoes it is not a mention
        if (mentions && text.toLowerCase(Locale.ROOT).startsWith("<" + name + ">")) {
            mentions = false;
        }
        boolean coords = COORDS.matcher(text).find();
        if (mentions || coords) {
            event(TimelineEvent.Kind.CHAT, player.getX(), player.getY(), player.getZ(), mentions ? JelloText.t("waypoints.timeline.mentioned", "Mentioned in chat") : JelloText.t("waypoints.timeline.coordsChat", "Coordinates in chat"), text);
        }
    }

    private static void onScreenInit(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (!recording() || !(screen instanceof AbstractContainerScreen<?> container) || screen instanceof InventoryScreen
                || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = hit.getBlockPos();
        if (pos.equals(containerPos)) {
            return; // a resize re-inits the same screen
        }
        containerPos = pos;
        String title = screen.getTitle().getString();
        ScreenEvents.remove(screen).register(removed -> {
            containerPos = null;
            event(TimelineEvent.Kind.CONTAINER, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, JelloText.t("waypoints.timeline.opened", "Opened {0}", title), contents(container));
        });
    }

    /** "12 Iron Ingot, 3 Bread, 1 Map" — the container's own slots (not yours), biggest first; null when empty. */
    private static @Nullable String contents(AbstractContainerScreen<?> screen) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Slot slot : screen.getMenu().slots) {
            Container container = slot.container;
            if (container instanceof Inventory) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty()) {
                counts.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
            }
        }
        if (counts.isEmpty()) {
            return JelloText.t("waypoints.timeline.empty", "Empty");
        }
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(6, sorted.size()); i++) {
            if (i > 0) {
                text.append(", ");
            }
            text.append(sorted.get(i).getValue()).append(' ').append(sorted.get(i).getKey());
        }
        if (sorted.size() > 6) {
            text.append(", ").append(JelloText.t("waypoints.timeline.more", "+{0} more", sorted.size() - 6));
        }
        return text.toString();
    }

    private static void pollWaypoints() {
        List<Waypoint> all = WaypointStore.current().all();
        Set<UUID> ids = new HashSet<>();
        for (Waypoint waypoint : all) {
            ids.add(waypoint.id());
        }
        if (knownWaypoints != null) {
            for (Waypoint waypoint : all) {
                if (!knownWaypoints.contains(waypoint.id()) && waypoint.type() != Waypoint.Type.DEATH && waypoint.dim().equals(dimension)) {
                    BlockPos pos = waypoint.pos();
                    event(TimelineEvent.Kind.WAYPOINT, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, JelloText.t("waypoints.timeline.added", "Added {0}", waypoint.name()), null);
                }
            }
        }
        knownWaypoints = ids;
    }

    private static void pollChain(LocalPlayer player) {
        ChainRunner runner = ChainRunner.get();
        boolean running = runner.isRunning();
        if (running != chainWasRunning) {
            String name = running ? runner.name() : chainName;
            String label = name == null || name.isBlank() ? JelloText.t("waypoints.timeline.chainWord", "chain") : name;
            event(TimelineEvent.Kind.CHAIN, player.getX(), player.getY(), player.getZ(), running ? JelloText.t("waypoints.timeline.chainStarted", "Started {0}", label) : JelloText.t("waypoints.timeline.chainFinished", "Finished {0}", label), null);
            chainName = runner.name();
        }
        chainWasRunning = running;
    }

    private static void pollPlayers(Minecraft mc, LocalPlayer player, long now) {
        for (Player other : mc.level.players()) {
            if (other == player || other.distanceTo(player) > MET_RANGE) {
                continue;
            }
            String name = other.getGameProfile().name();
            Long seen = MET.put(name, now);
            if (seen == null || now - seen > MET_AGAIN_MS) {
                event(TimelineEvent.Kind.MET, player.getX(), player.getY(), player.getZ(), JelloText.t("waypoints.timeline.metName", "Met {0}", name), null);
            }
        }
    }

    private static void listenToPathing() {
        if (listening) {
            return;
        }
        listening = true;
        PathingService.get().addListener(TimelineRecorder::onPathStatus);
    }

    private static void onPathStatus(PathStatus previous, PathStatus current) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        String goal = current.goal() != null ? current.goal() : previous.goal() != null ? previous.goal() : current.process();
        if (!previous.isActive() && current.isActive()) {
            event(TimelineEvent.Kind.JOB, player.getX(), player.getY(), player.getZ(), JelloText.t("waypoints.timeline.jobStarted", "Started {0}", label(goal)), null);
            return;
        }
        String end = switch (current.state()) {
            case ARRIVED -> JelloText.t("waypoints.timeline.arrivedAt", "Arrived at {0}", label(goal));
            case FAILED -> JelloText.t("waypoints.timeline.failed", "Failed: {0}", label(goal));
            case CANCELLED -> JelloText.t("waypoints.timeline.stopped", "Stopped {0}", label(goal));
            default -> null;
        };
        if (end != null && previous.state() != current.state()) {
            event(TimelineEvent.Kind.JOB, player.getX(), player.getY(), player.getZ(), end, current.message());
        }
    }

    private static String label(@Nullable String goal) {
        return goal == null || goal.isBlank() ? JelloText.t("waypoints.timeline.job", "a Baritone job") : goal;
    }

    // ---- loading and saving ----

    private static void load(String key, ResourceKey<Level> dim) {
        flush();
        world = key;
        dimension = dim;
        file = TimelineFile.file(key, dim.identifier().toString());
        POINTS.clear();
        EVENTS.clear();
        PENDING.clear();
        knownWaypoints = null;
        lastPointAt = 0;
        lastCompactAt = System.currentTimeMillis();
        revision++;
        int gen = ++generation;
        Path path = file;
        long since = since();
        TimelineFile.run(() -> {
            TimelineFile.Loaded loaded = TimelineFile.read(path, since);
            Minecraft.getInstance().execute(() -> {
                if (gen != generation) {
                    return;
                }
                // what was recorded while loading is newer than the file
                POINTS.addAll(0, loaded.points());
                EVENTS.addAll(0, loaded.events());
                revision++;
            });
            // drop what fell out of the window since the file was last written
            List<String> lines = TimelineFile.readLines(path);
            if (lines.size() > loaded.points().size() + loaded.events().size() + 200) {
                List<String> kept = new ArrayList<>();
                loaded.points().forEach(p -> kept.add(TimelineFile.line(p)));
                loaded.events().forEach(e -> kept.add(TimelineFile.line(e)));
                TimelineFile.rewrite(path, kept);
            }
        });
    }

    private static void unload() {
        world = null;
        dimension = null;
        file = null;
        POINTS.clear();
        EVENTS.clear();
        PENDING.clear();
        knownWaypoints = null;
        MET.clear();
        generation++;
        revision++;
    }

    private static void flush() {
        lastFlushAt = System.currentTimeMillis();
        if (PENDING.isEmpty() || file == null) {
            PENDING.clear();
            return;
        }
        Path path = file;
        List<String> lines = new ArrayList<>(PENDING);
        PENDING.clear();
        TimelineFile.run(() -> TimelineFile.append(path, lines));
    }

    /** Drops what is older than the window, in memory and (rewritten from memory) on disk. */
    private static void compact() {
        long since = since();
        int points = POINTS.size(), events = EVENTS.size();
        POINTS.removeIf(p -> p.t() < since);
        EVENTS.removeIf(e -> e.t() < since);
        if (POINTS.size() == points && EVENTS.size() == events || file == null) {
            return;
        }
        revision++;
        flush();
        Path path = file;
        List<String> kept = new ArrayList<>(POINTS.size() + EVENTS.size());
        POINTS.forEach(p -> kept.add(TimelineFile.line(p)));
        EVENTS.forEach(e -> kept.add(TimelineFile.line(e)));
        TimelineFile.run(() -> TimelineFile.rewrite(path, kept));
    }

    private static @Nullable String currentWorldKey() {
        return Client.getInstance().waypointsManager == null ? null : Client.getInstance().waypointsManager.getWorldKey();
    }

    public static String dimensionName(ResourceKey<Level> dim) {
        String path = dim.identifier().getPath();
        return switch (path) {
            case "overworld" -> JelloText.t("waypoints.timeline.theOverworld", "the Overworld");
            case "the_nether" -> JelloText.t("waypoints.timeline.theNether", "the Nether");
            case "the_end" -> JelloText.t("waypoints.timeline.theEnd", "the End");
            default -> path;
        };
    }
}
