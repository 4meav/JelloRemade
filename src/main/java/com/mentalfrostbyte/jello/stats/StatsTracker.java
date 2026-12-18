package com.mentalfrostbyte.jello.stats;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.managers.util.notifs.Notice;
import com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Session stats, counted from what the client already sees: your movement each tick, your own block breaks and
 * placements, the entities you hit, and a few packets about you (totem pop, item pickup, your death message). Nothing
 * is sent and nothing runs per frame. Works the same in Jello and Jello Legit.
 * <p>
 * Three spans: this session (memory only, from joining), today and all time (per server or singleplayer world, saved
 * to {@code sigma5/stats/<key>.json} every minute and on leaving). The dashboard sums Today and All time over every
 * server. On the main thread only; packet hooks queue their work for the next tick.
 */
public final class StatsTracker {
    public enum Span {
        SESSION("Session"), TODAY("Today"), ALL("All time");

        public final String label;

        Span(String label) {
            this.label = label;
        }
    }

    /** No input for this long counts as AFK. */
    static final int AFK_TICKS = 60 * 20;
    /** A hit counts toward a kill when the target dies within 5 s. */
    private static final int KILL_WINDOW_TICKS = 100;
    /** A position jump above this is a teleport, not travel. */
    private static final double TELEPORT = 10.0;
    private static final int SAVE_EVERY_TICKS = 60 * 20;
    /** Minutes of per-minute activity kept for the session chart. */
    public static final int MINUTES = 120;

    private static final StatsTracker INSTANCE = new StatsTracker();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<String, ServerStats> servers = new LinkedHashMap<>();
    private final ConcurrentLinkedQueue<Runnable> fromNetwork = new ConcurrentLinkedQueue<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Sigma stats writer");
        thread.setDaemon(true);
        return thread;
    });
    private Path dir;
    private boolean initialized;
    private boolean loaded;
    private boolean summaryOnLeave;

    private StatCounters session = new StatCounters();
    private long sessionStart;
    /** Per session minute: {blocks mined, metres}. */
    private final List<float[]> minutes = new ArrayList<>();
    private ServerStats current;

    // per-tick state
    private long tick;
    private long lastInputTick;
    private Vec3 lastPos;
    private float lastYaw;
    private float lastPitch;
    private ClientLevel lastLevel;
    private float lastHealth = -1.0F;
    private int lastXp = -1;
    private boolean wasPathing;
    private boolean wasChain;
    private boolean dirty;
    /** Entity id to {tick of the last hit, health then}. */
    private final Map<Integer, double[]> hits = new HashMap<>();
    private final List<PendingPlace> places = new ArrayList<>();

    private record PendingPlace(BlockPos pos, Block block, int[] ticksLeft) {
    }

    private StatsTracker() {
    }

    public static StatsTracker get() {
        return INSTANCE;
    }

    /** Hooks the client events once. Never throws. */
    public static void init() {
        StatsTracker tracker = INSTANCE;
        if (tracker.initialized) {
            return;
        }
        tracker.initialized = true;
        try {
            tracker.dir = FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("stats");
            ClientTickEvents.END_CLIENT_TICK.register(tracker::onTick);
            ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> tracker.onJoin(mc));
            ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(tracker::onLeave));
            ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> tracker.saveAll(false));
            ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> tracker.onMined(state.getBlock()));
            AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
                if (level.isClientSide() && player instanceof LocalPlayer) {
                    tracker.onAttack(entity);
                }
                return InteractionResult.PASS;
            });
            UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
                if (level.isClientSide() && player instanceof LocalPlayer) {
                    tracker.onUseBlock(level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection()),
                            player.getItemInHand(hand));
                }
                return InteractionResult.PASS;
            });
            EventBus.register(tracker);
            StatsPalette.register();
        } catch (RuntimeException | LinkageError e) {
            Client.logger.error("Could not start the stats tracker", e);
        }
    }

    // ---- reading ----

    /** The span's counters: the session, or Today / All time summed over every server. A fresh object for Today and All. */
    public StatCounters span(Span span) {
        this.load();
        if (span == Span.SESSION) {
            return this.session;
        }
        String today = today();
        StatCounters sum = new StatCounters();
        for (ServerStats server : this.servers.values()) {
            if (span == Span.ALL) {
                sum.add(server.all);
            } else if (today.equals(server.day)) {
                sum.add(server.today);
            }
        }
        return sum;
    }

    /** Servers and worlds with their play time in the span, longest first. The session lists only the current one. */
    public List<Map.Entry<ServerStats, Long>> servers(Span span) {
        this.load();
        List<Map.Entry<ServerStats, Long>> list = new ArrayList<>();
        String today = today();
        for (ServerStats server : this.servers.values()) {
            long ms = switch (span) {
                case SESSION -> server == this.current ? this.session.playMs() : 0L;
                case TODAY -> today.equals(server.day) ? server.today.playMs() : 0L;
                case ALL -> server.all.playMs();
            };
            if (ms >= 1000L || server == this.current) {
                list.add(Map.entry(server, ms));
            }
        }
        list.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        return list;
    }

    /** The session's per-minute {blocks, metres}, oldest first. */
    public List<float[]> minutes() {
        return this.minutes;
    }

    /** The last {@code count} days (oldest first) as {play ms, blocks, metres}, summed over servers; zeros for days not played. */
    public double[][] days(int count) {
        this.load();
        double[][] out = new double[count][3];
        LocalDate date = LocalDate.now();
        for (ServerStats server : this.servers.values()) {
            server.summarize();
        }
        for (int i = 0; i < count; i++) {
            String key = date.minusDays(count - 1 - i).toString();
            for (ServerStats server : this.servers.values()) {
                double[] day = server.days.get(key);
                if (day != null) {
                    for (int j = 0; j < 3; j++) {
                        out[i][j] += day[j];
                    }
                }
            }
        }
        return out;
    }

    public ServerStats current() {
        return this.current;
    }

    public long sessionStart() {
        return this.sessionStart;
    }

    public boolean summaryOnLeave() {
        this.load();
        return this.summaryOnLeave;
    }

    public void setSummaryOnLeave(boolean on) {
        this.load();
        this.summaryOnLeave = on;
        this.saveSettings();
    }

    // ---- reset ----

    /** Clears one span. Session: this session's counters and chart. Today: every server's today. All time: totals and history. */
    public void reset(Span span) {
        this.load();
        switch (span) {
            case SESSION -> {
                this.session = new StatCounters();
                this.minutes.clear();
                this.sessionStart = System.currentTimeMillis();
            }
            case TODAY -> {
                String today = today();
                for (ServerStats server : this.servers.values()) {
                    server.today = new StatCounters();
                    server.days.remove(today);
                }
            }
            case ALL -> {
                for (ServerStats server : this.servers.values()) {
                    server.all = new StatCounters();
                    server.days.clear();
                }
            }
        }
        this.saveAll(true);
    }

    // ---- session ----

    private void onJoin(Minecraft mc) {
        this.load();
        String[] keyName = worldKey(mc);
        ServerStats server = this.servers.get(keyName[0]);
        if (server == null) {
            server = new ServerStats(keyName[0], keyName[1]);
            this.servers.put(keyName[0], server);
        }
        server.name = keyName[1];
        server.lastSeen = System.currentTimeMillis();
        this.current = server;
        this.session = new StatCounters();
        this.minutes.clear();
        this.sessionStart = System.currentTimeMillis();
        this.resetTickState();
        this.dirty = true;
    }

    private void onLeave() {
        ServerStats left = this.current;
        if (left == null) {
            return;
        }
        left.lastSeen = System.currentTimeMillis();
        this.save(left, true);
        this.current = null;
        this.resetTickState();
        StatCounters s = this.session;
        if (this.summaryOnLeave && s.playMs() >= 60_000L) {
            String blocks = s.minedTotal() == 1
                    ? JelloText.t("stats.summary.block.one", "1 block")
                    : JelloText.t("stats.summary.block.many", "{0} blocks", s.minedTotal());
            String line = String.join(" · ", formatTime(s.playMs()), blocks, formatDistance(s.distance()));
            Client.getInstance().notificationManager.post(Notice.of(NoticeKind.GENERAL, JelloText.t("stats.summary.title", "Session"), line)
                    .toastMs(9000)
                    .onClick(StatsPalette::openDashboard));
        }
    }

    private void resetTickState() {
        this.lastPos = null;
        this.lastLevel = null;
        this.lastHealth = -1.0F;
        this.lastXp = -1;
        this.hits.clear();
        this.places.clear();
        this.lastInputTick = this.tick;
    }

    // ---- counting ----

    /** The three counters one event adds to: session, today and all time on this server. */
    private void each(java.util.function.Consumer<StatCounters> change) {
        if (this.current == null) {
            return;
        }
        this.current.roll(today());
        change.accept(this.session);
        change.accept(this.current.today);
        change.accept(this.current.all);
        this.dirty = true;
    }

    private float[] minute() {
        int index = (int) Math.max(0L, (System.currentTimeMillis() - this.sessionStart) / 60_000L);
        while (this.minutes.size() <= index) {
            this.minutes.add(new float[2]);
        }
        while (this.minutes.size() > MINUTES) {
            this.minutes.remove(0);
            this.sessionStart += 60_000L;
        }
        return this.minutes.get(this.minutes.size() - 1);
    }

    private void onTick(Minecraft mc) {
        this.tick++;
        Runnable queued;
        while ((queued = this.fromNetwork.poll()) != null) {
            queued.run();
        }
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || this.current == null || mc.isPaused()) {
            return;
        }
        if (level != this.lastLevel) {
            // join, respawn or dimension change: start the deltas over
            this.lastLevel = level;
            this.lastPos = null;
            this.lastHealth = -1.0F;
        }

        // input: looking around or moving yourself (attacks, breaks and placements count in their hooks)
        Vec3 pos = player.position();
        if (player.getYRot() != this.lastYaw || player.getXRot() != this.lastPitch || player.input != null && (player.input.getMoveVector().x != 0.0F || player.input.getMoveVector().y != 0.0F)) {
            this.lastInputTick = this.tick;
        }
        this.lastYaw = player.getYRot();
        this.lastPitch = player.getXRot();
        boolean afk = this.tick - this.lastInputTick > AFK_TICKS;
        this.each(c -> {
            if (afk) {
                c.afkMs += 50L;
            } else {
                c.activeMs += 50L;
            }
        });

        // travel
        if (this.lastPos != null && player.isAlive()) {
            double dx = pos.x - this.lastPos.x;
            double dy = pos.y - this.lastPos.y;
            double dz = pos.z - this.lastPos.z;
            double d3 = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double dh = Math.sqrt(dx * dx + dz * dz);
            if (d3 > 1.0E-3 && d3 < TELEPORT) {
                Entity vehicle = player.getVehicle();
                boolean pathing = this.pathingActive();
                double moved = vehicle instanceof AbstractBoat ? d3 : vehicle != null ? 0.0
                        : player.isFallFlying() || player.getAbilities().flying ? d3 : dh;
                if (moved > 0.0) {
                    this.each(c -> {
                        if (vehicle instanceof AbstractBoat) {
                            c.boated += d3;
                        } else if (player.isFallFlying()) {
                            c.elytra += d3;
                        } else if (player.getAbilities().flying) {
                            c.flown += d3;
                        } else if (player.isSprinting()) {
                            c.sprinted += dh;
                        } else {
                            c.walked += dh;
                        }
                        if (pathing) {
                            c.pathed += moved;
                        }
                    });
                    this.minute()[1] += (float) moved;
                }
            }
        }
        this.lastPos = pos;

        // damage taken, XP
        float health = player.getHealth() + player.getAbsorptionAmount();
        if (this.lastHealth >= 0.0F && health < this.lastHealth && player.isAlive()) {
            double lost = this.lastHealth - health;
            this.each(c -> c.taken += lost);
        }
        this.lastHealth = health;
        int xp = player.totalExperience;
        if (this.lastXp >= 0 && xp > this.lastXp) {
            int gained = xp - this.lastXp;
            this.each(c -> c.xp += gained);
        }
        this.lastXp = xp;

        this.tickHits(level);
        this.tickPlaces(level);
        this.tickBaritone();

        if (this.dirty && this.tick % SAVE_EVERY_TICKS == 0) {
            this.save(this.current, true);
        }
    }

    private boolean pathingActive() {
        try {
            return PathingService.get().status().isActive();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private void tickBaritone() {
        boolean pathing = this.pathingActive();
        if (pathing && !this.wasPathing) {
            this.each(c -> c.jobs++);
        }
        this.wasPathing = pathing;
        boolean chain;
        try {
            chain = ChainRunner.get().isRunning();
        } catch (RuntimeException | LinkageError e) {
            chain = false;
        }
        if (chain && !this.wasChain) {
            this.each(c -> c.chains++);
        }
        this.wasChain = chain;
    }

    private void onAttack(Entity entity) {
        this.lastInputTick = this.tick;
        if (entity instanceof LivingEntity living) {
            this.hits.put(entity.getId(), new double[]{this.tick, living.getHealth()});
        }
    }

    /** Damage you dealt is the health your targets lose shortly after your hits; a target dying in that window is a kill. */
    private void tickHits(ClientLevel level) {
        Iterator<Map.Entry<Integer, double[]>> it = this.hits.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, double[]> entry = it.next();
            double[] hit = entry.getValue();
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity living) || this.tick - (long) hit[0] > KILL_WINDOW_TICKS) {
                it.remove();
                continue;
            }
            double health = Math.max(0.0F, living.getHealth());
            if (health < hit[1]) {
                double lost = hit[1] - health;
                this.each(c -> c.dealt += lost);
                hit[1] = health;
            }
            if (living.isDeadOrDying()) {
                boolean player = living instanceof Player;
                this.each(c -> {
                    if (player) {
                        c.playerKills++;
                    } else {
                        c.mobKills++;
                    }
                });
                it.remove();
            }
        }
    }

    private void onUseBlock(BlockPos target, ItemStack held) {
        this.lastInputTick = this.tick;
        if (held.getItem() instanceof BlockItem item && this.current != null && this.places.size() < 16) {
            this.places.add(new PendingPlace(target.immutable(), item.getBlock(), new int[]{6}));
        }
    }

    /** A placement counts once the block shows up where you clicked. */
    private void tickPlaces(ClientLevel level) {
        Iterator<PendingPlace> it = this.places.iterator();
        while (it.hasNext()) {
            PendingPlace place = it.next();
            if (level.getBlockState(place.pos()).is(place.block())) {
                this.each(c -> c.placed++);
                it.remove();
            } else if (--place.ticksLeft()[0] <= 0) {
                it.remove();
            }
        }
    }

    private void onMined(Block block) {
        if (this.current == null) {
            return;
        }
        this.lastInputTick = this.tick;
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        this.each(c -> c.mined.merge(id, 1, Integer::sum));
        this.minute()[0] += 1.0F;
    }

    /** Totem pops, pickups and your death message arrive on the network thread; they are counted on the next tick. */
    @EventTarget
    public void onPacket(EventReceivePacket event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Object raw = event.getPacket();
        if (player == null || !(raw instanceof ClientboundEntityEventPacket || raw instanceof ClientboundTakeItemEntityPacket
                || raw instanceof ClientboundPlayerCombatKillPacket)) {
            return;
        }
        int self;
        try {
            self = player.getId();
        } catch (IllegalStateException e) {
            // logging in: the player has no id yet
            return;
        }
        if (event.getPacket() instanceof ClientboundEntityEventPacket packet && packet.getEventId() == 35) {
            ClientLevel level = mc.level;
            Entity entity = level == null ? null : packet.getEntity(level);
            if (entity == player) {
                this.fromNetwork.add(() -> this.each(c -> c.totems++));
            }
        } else if (event.getPacket() instanceof ClientboundTakeItemEntityPacket packet && packet.playerId() == self) {
            ClientLevel level = mc.level;
            Entity entity = level == null ? null : level.getEntity(packet.itemId());
            if (entity instanceof ItemEntity) {
                int amount = Math.max(1, packet.amount());
                this.fromNetwork.add(() -> this.each(c -> c.pickedUp += amount));
            }
        } else if (event.getPacket() instanceof ClientboundPlayerCombatKillPacket packet && packet.playerId() == self) {
            String message = packet.message() == null ? "" : packet.message().getString();
            this.fromNetwork.add(() -> this.onDeath(message));
        }
    }

    private void onDeath(String message) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || this.current == null) {
            return;
        }
        BlockPos pos = player.blockPosition();
        String dim = player.level().dimension().identifier().toString();
        StatCounters.Death death = new StatCounters.Death(cause(message, player.getName().getString()), pos.getX(), pos.getY(), pos.getZ(), dim,
                System.currentTimeMillis(), this.current.key);
        this.each(c -> {
            c.deaths++;
            c.addDeath(death);
        });
        this.save(this.current, true);
    }

    /** "Steve was slain by Zombie" → "Slain by Zombie"; "Died" when the server sends nothing. */
    static String cause(String message, String name) {
        String text = message == null ? "" : message.trim();
        if (!name.isEmpty() && text.startsWith(name + " ")) {
            text = text.substring(name.length() + 1);
        }
        if (text.startsWith("was ")) {
            text = text.substring(4);
        }
        if (text.isEmpty()) {
            return JelloText.t("stats.death.died", "Died");
        }
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    // ---- format ----

    /** "1 h 12 m", "12 m", "45 s". */
    public static String formatTime(long ms) {
        long seconds = Math.max(0L, ms / 1000L);
        long hours = seconds / 3600L;
        long minutes = seconds / 60L % 60L;
        if (hours > 0) {
            return minutes > 0 ? JelloText.t("stats.time.hoursMinutes", "{0} h {1} m", hours, minutes) : JelloText.t("stats.time.hours", "{0} h", hours);
        }
        return minutes > 0 ? JelloText.t("stats.time.minutes", "{0} m", minutes) : JelloText.t("stats.time.seconds", "{0} s", seconds);
    }

    /** "2.1 km", "340 m". */
    public static String formatDistance(double metres) {
        if (metres >= 1000.0) {
            return JelloText.t("stats.distance.km", "{0} km", String.format(Locale.ROOT, metres >= 100_000.0 ? "%.0f" : "%.1f", metres / 1000.0));
        }
        return JelloText.t("stats.distance.m", "{0} m", Math.round(metres));
    }

    // ---- storage ----

    /** "server/<address>" or "local/<world>", and the name to show. */
    static String[] worldKey(Minecraft mc) {
        IntegratedServer integrated = mc.getSingleplayerServer();
        if (integrated != null) {
            String name = integrated.getWorldData().getLevelName();
            return new String[]{"local/" + name, name};
        }
        ServerData server = mc.getCurrentServer();
        if (server != null && server.ip != null && !server.ip.isEmpty()) {
            String ip = server.ip.toLowerCase(Locale.ROOT);
            return new String[]{"server/" + ip, ip};
        }
        return new String[]{"local/local", "Unknown world"};
    }

    private static String fileName(String key) {
        return key.replaceAll("[^A-Za-z0-9._-]", "_") + ".json";
    }

    private static String today() {
        return LocalDate.now().toString();
    }

    private synchronized void load() {
        if (this.loaded || this.dir == null) {
            return;
        }
        this.loaded = true;
        try {
            if (!Files.isDirectory(this.dir)) {
                return;
            }
            try (var files = Files.list(this.dir)) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    String fileName = file.getFileName().toString();
                    if (!fileName.endsWith(".json")) {
                        continue;
                    }
                    try {
                        String json = Files.readString(file, StandardCharsets.UTF_8);
                        if (fileName.equals("_settings.json")) {
                            JsonObject settings = GSON.fromJson(json, JsonObject.class);
                            this.summaryOnLeave = settings != null && settings.has("summaryOnLeave") && settings.get("summaryOnLeave").getAsBoolean();
                            continue;
                        }
                        ServerStats server = GSON.fromJson(json, ServerStats.class);
                        if (server != null && server.key != null) {
                            server.repair();
                            this.servers.put(server.key, server);
                        }
                    } catch (IOException | RuntimeException e) {
                        Client.logger.warn("Skipping unreadable stats file {}", file, e);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            Client.logger.warn("Could not read {}", this.dir, e);
        }
    }

    private void saveAll(boolean async) {
        for (ServerStats server : new ArrayList<>(this.servers.values())) {
            this.save(server, async);
        }
    }

    /** Serialises on the calling (main) thread, writes on the writer thread unless {@code async} is false. */
    private void save(ServerStats server, boolean async) {
        if (server == null || this.dir == null) {
            return;
        }
        this.dirty = false;
        server.summarize();
        String json = GSON.toJson(server);
        Path file = this.dir.resolve(fileName(server.key));
        this.write(file, json, async);
    }

    private void saveSettings() {
        if (this.dir == null) {
            return;
        }
        JsonObject settings = new JsonObject();
        settings.addProperty("summaryOnLeave", this.summaryOnLeave);
        this.write(this.dir.resolve("_settings.json"), GSON.toJson(settings), true);
    }

    private void write(Path file, String json, boolean async) {
        Runnable task = () -> {
            try {
                Files.createDirectories(file.getParent());
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Could not save {}", file, e);
            }
        };
        if (async) {
            this.writer.execute(task);
        } else {
            task.run();
        }
    }

    // ---- dev harness ----

    /** HudCapture only: adds made-up history so the All time view has something in a fresh dev world. */
    public void seedForCapture() {
        this.load();
        ServerStats a = this.servers.computeIfAbsent("server/play.example.net", k -> new ServerStats(k, "play.example.net"));
        StatCounters c = a.all;
        c.activeMs += 26L * 3600_000L;
        c.afkMs += 4L * 3600_000L;
        c.walked += 41_200;
        c.sprinted += 63_900;
        c.flown += 2_100;
        c.boated += 5_400;
        c.elytra += 88_000;
        c.mined.merge("minecraft:stone", 9_120, Integer::sum);
        c.mined.merge("minecraft:deepslate", 4_310, Integer::sum);
        c.mined.merge("minecraft:diamond_ore", 64, Integer::sum);
        c.mined.merge("minecraft:deepslate_iron_ore", 312, Integer::sum);
        c.mined.merge("minecraft:oak_log", 1_140, Integer::sum);
        c.placed += 7_880;
        c.mobKills += 1_204;
        c.playerKills += 37;
        c.deaths += 19;
        c.totems += 11;
        c.dealt += 38_400;
        c.taken += 21_700;
        c.xp += 48_000;
        c.pickedUp += 33_100;
        c.pathed += 22_400;
        c.jobs += 140;
        c.chains += 12;
        c.addDeath(new StatCounters.Death("Slain by Zombie", 212, 64, -98, "minecraft:overworld", System.currentTimeMillis() - 3L * 86_400_000L, a.key));
        c.addDeath(new StatCounters.Death("Burned to death while fighting Blaze", -40, 71, 15, "minecraft:the_nether", System.currentTimeMillis() - 86_400_000L, a.key));
        LocalDate date = LocalDate.now();
        for (int i = 1; i < 14; i++) {
            double wave = 0.5 + 0.5 * Math.sin(i * 0.9);
            a.days.put(date.minusDays(i).toString(), new double[]{(1.0 + 2.5 * wave) * 3600_000.0, 200 + 900 * wave, 2_000 + 9_000 * wave});
        }
        a.lastSeen = System.currentTimeMillis() - 86_400_000L;
        ServerStats b = this.servers.computeIfAbsent("local/Creative build", k -> new ServerStats(k, "Creative build"));
        b.all.activeMs += 7L * 3600_000L;
        b.all.flown += 31_000;
        b.all.placed += 22_000;
    }
}
