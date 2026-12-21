package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.cosmetics.Cosmetic;
import com.mentalfrostbyte.jello.cosmetics.CosmeticCategory;
import com.mentalfrostbyte.jello.cosmetics.CosmeticStore;
import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendProfile;
import com.mentalfrostbyte.jello.network.NetModels.FriendRequest;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetModels.Loadout;
import com.mentalfrostbyte.jello.network.NetModels.Message;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.SharedWaypoint;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetModels.UserRef;
import com.mentalfrostbyte.jello.network.NetModels.WaypointFolder;
import com.mentalfrostbyte.jello.network.ping.PingBook;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingWire;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * The game's side of Jello Network. Everything a screen reads lives here and changes only on the client thread; all I/O runs
 * on one background thread. Nothing is sent until the shared config says the player joined, and every failure is quiet: the
 * game then behaves as it did without the Network.
 */
public final class NetworkClient {
    /** The server a waypoint from a singleplayer or LAN world is filed under. */
    static final String LOCAL_WORLD = "local";

    public enum Status {
        /** Not joined, nothing to sign in with, or no usable server ({@link #orbitServer()} says which). */
        OFF,
        CONNECTING,
        ONLINE,
        /** Joined but the service cannot be reached. */
        OFFLINE
    }

    /** An emote another player is playing, as heard from the service. */
    public record RemoteEmote(Emote emote, long startedAt) {
    }

    private static final NetworkClient INSTANCE = new NetworkClient();
    private static final long PRESENCE_GAP = 5_000;
    private static final long REMOTE_EMOTE_MILLIS = 30_000;
    /** A looping emote lasts until its stop arrives; this only clears one whose stop was lost. */
    private static final long REMOTE_LOOP_MILLIS = 10 * 60_000;

    public static NetworkClient get() {
        return INSTANCE;
    }

    // ------------------------------------------------------------------------------------------------ state (client thread)

    Status status = Status.OFF;
    @Nullable UserRef me;
    NetworkConfig.Account choices = NetworkConfig.Account.NOT_JOINED;
    /** The Orbit server in use, as the shared config names it. */
    NetworkConfig.Server orbitServer = NetworkConfig.Server.NONE;
    final Map<UUID, Friend> friends = new LinkedHashMap<>();
    List<FriendRequest> incoming = new ArrayList<>();
    List<FriendRequest> outgoing = new ArrayList<>();
    List<UserRef> blocked = new ArrayList<>();
    @Nullable Party party;
    final List<Invite> invites = new ArrayList<>();
    final Map<UUID, List<Message>> threads = new HashMap<>();
    final Map<UUID, Position> positions = new HashMap<>();
    /** When each member's shared position last moved, for "Away". */
    private final Map<UUID, Long> movedAt = new HashMap<>();
    final Map<UUID, FriendProfile> profiles = new HashMap<>();
    final Map<UUID, Loadout> loadouts = new HashMap<>();
    final Map<UUID, RemoteEmote> emotes = new HashMap<>();
    /** The party's live pings and the player's own; see {@link #pings()} for the ones to show here. */
    final PingBook pings = new PingBook();
    /** Every shared folder this player is in; {@link #partyFolders} are the party's. */
    final List<WaypointFolder> folders = new ArrayList<>();
    /** The local id of each waypoint shared from this game, by the service's id, so it is not drawn twice. */
    private final Map<String, UUID> sharedFromHere = new HashMap<>();
    /** When new pings and light ones (updates, On my way, take-backs) went out, for the service's limits. */
    private final ArrayDeque<Long> pingsNew = new ArrayDeque<>();
    private final ArrayDeque<Long> pingsLight = new ArrayDeque<>();
    /** The service's {@code pings} and {@code positions} switches are both on. */
    private boolean pingsOn = true;
    int latency = -1;
    boolean mock;
    /** Mock only: what the friends list says about this player, in place of the world. */
    @Nullable String selfPlace;
    private @Nullable UUID openThread;
    private int ticks;
    private int uploadedRevision = -1;
    private long presenceSentAt;
    private long emoteSentAt;
    private boolean emoteLooping;
    private @Nullable String presenceSent;
    private @Nullable Position positionSent;
    private List<UUID> watched = List.of();

    // ------------------------------------------------------------------------------------------------ shared with the worker

    private final NetworkConfig config = new NetworkConfig();
    private volatile @Nullable UUID selfUuid;
    private volatile String selfName = "";
    private volatile boolean signInPossible;
    private volatile boolean enabled;
    private volatile @Nullable NetworkSocket socket;
    private volatile @Nullable NetworkApi api;

    // ------------------------------------------------------------------------------------------------ worker thread only

    private @Nullable ScheduledExecutorService worker;
    private @Nullable HttpClient http;
    private @Nullable NetworkIdentity identity;
    private @Nullable UUID account;
    /** The origin the worker last saw in use, to notice when it changes. */
    private @Nullable String origin;
    private NetworkConfig.@Nullable Account serverChoices;
    private long accessExpiresAt;
    private long retryAt;
    private long backoff = 1_000;

    private NetworkClient() {
    }

    /** Starts the background thread. It does nothing until the client has joined. */
    void start() {
        if (this.worker != null || this.mock) {
            return;
        }

        readOrbitServer();
        this.worker = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "Jello Network");
            thread.setDaemon(true);
            return thread;
        });
        this.identity = new NetworkIdentity();
        this.worker.scheduleWithFixedDelay(this::step, 1, 1, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------------------------------------ the worker's step

    private void step() {
        try {
            UUID uuid = this.selfUuid;
            if (uuid == null) {
                return;
            }

            this.config.refresh();
            NetworkConfig.Server inUse = this.config.current();
            NetworkConfig.Account wanted = this.config.account(uuid);
            String server = inUse.usable() ? inUse.origin() : null;
            onClient(() -> this.orbitServer = inUse);
            if (this.origin != null && !this.origin.equals(inUse.origin())) {
                // Another server: drop this one's session and lists, then connect to the new one if joined there.
                disconnect();
                onClient(() -> reset(Status.OFF));
            }

            this.origin = inUse.origin();
            if (!this.enabled || !this.signInPossible || !wanted.joined() || server == null) {
                disconnect();
                onClient(() -> {
                    this.choices = wanted;
                    if (this.status != Status.OFF) {
                        reset(Status.OFF);
                    }
                });
                return;
            }

            if (!uuid.equals(this.account)) {
                disconnect();
                this.account = uuid;
            }

            onClient(() -> this.choices = wanted);
            NetworkSocket current = this.socket;
            if (current != null && !current.isClosed()) {
                current.tick();
                int ping = current.latency();
                onClient(() -> this.latency = ping);
                if (System.currentTimeMillis() > this.accessExpiresAt - 60_000) {
                    signIn(uuid);
                }

                syncPrivacy(wanted);
                return;
            }

            if (System.currentTimeMillis() >= this.retryAt) {
                connect(uuid, wanted, server);
            }
        } catch (NetworkApi.ApiException e) {
            failed(e);
        } catch (Exception e) {
            Client.logger.warn("Jello Network: {}", e.getClass().getSimpleName());
            failed(null);
        }
    }

    private void connect(UUID uuid, NetworkConfig.Account wanted, String server) throws Exception {
        onClient(() -> this.status = Status.CONNECTING);
        if (this.http == null) {
            // Made at the first connect, not at start: an HttpClient keeps a selector thread for as long as it lives.
            this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
        }
        NetworkApi fresh = new NetworkApi(server, this.http);
        this.api = fresh;
        signIn(uuid);
        JsonObject user = fresh.get("/me");
        this.serverChoices = readChoices(user, wanted);
        syncPrivacy(wanted);
        JsonObject lists = fresh.get("/friends");
        onClient(() -> {
            this.me = new UserRef(uuid, this.selfName);
            readFriends(lists);
        });
        this.socket = NetworkSocket.connect(this.http, server, Objects.requireNonNull(fresh.accessToken()),
                frame -> onClient(() -> onFrame(frame)), this::onSocketClosed);
        this.socket.heartbeat();
        this.backoff = 1_000;
        onClient(() -> {
            this.status = Status.ONLINE;
            this.presenceSent = null;
            this.positionSent = null;
            this.watched = List.of();
            this.uploadedRevision = -1;
        });
    }

    private void signIn(UUID uuid) throws NetworkApi.ApiException {
        NetworkApi current = Objects.requireNonNull(this.api);
        long seconds = Objects.requireNonNull(this.identity)
                .signIn(current, uuid, this.selfName, this.config.account(uuid));
        this.accessExpiresAt = System.currentTimeMillis() + seconds * 1_000;
    }

    private void failed(NetworkApi.@Nullable ApiException e) {
        NetworkSocket current = this.socket;
        if (current != null) {
            current.close();
        }

        // A refused sign-in does not fix itself by hammering it.
        long wait = e != null && !e.offline() ? 60_000 : this.backoff;
        this.retryAt = System.currentTimeMillis() + wait + ThreadLocalRandom.current().nextLong(500);
        this.backoff = Math.min(60_000, this.backoff * 2);
        onClient(() -> {
            this.status = Status.OFFLINE;
            this.latency = -1;
        });
    }

    private void onSocketClosed(NetworkSocket closed) {
        ScheduledExecutorService executor = this.worker;
        if (executor != null) {
            executor.execute(() -> {
                if (this.socket == closed) {
                    this.socket = null;
                    failed(null);
                }
            });
        }
    }

    private void disconnect() {
        NetworkSocket current = this.socket;
        this.socket = null;
        if (current != null) {
            current.close();
        }

        this.api = null;
        this.serverChoices = null;
        this.account = null;
        this.retryAt = 0;
        this.backoff = 1_000;
    }

    /** Tells the service when the shared config's privacy switches differ from what it has. */
    private void syncPrivacy(NetworkConfig.Account wanted) throws NetworkApi.ApiException {
        NetworkConfig.Account known = this.serverChoices;
        NetworkApi current = this.api;
        if (known == null || current == null) {
            return;
        }

        if (known.appearOffline() == wanted.appearOffline() && known.showServer() == wanted.showServer()
                && known.sharePosition() == wanted.sharePosition() && known.showCosmetics() == wanted.showCosmetics()) {
            return;
        }

        current.patch("/me/privacy", NetJson.of("appear_offline", wanted.appearOffline(),
                "show_server", wanted.showServer(), "share_position", wanted.sharePosition(),
                "show_cosmetics", wanted.showCosmetics()));
        this.serverChoices = wanted;
        onClient(() -> {
            this.presenceSent = null;
            this.uploadedRevision = -1;
        });
    }

    private static NetworkConfig.Account readChoices(JsonObject user, NetworkConfig.Account fallback) {
        JsonObject privacy = NetJson.obj(user, "privacy");
        return new NetworkConfig.Account(true,
                NetJson.bool(privacy, "appear_offline", fallback.appearOffline()),
                NetJson.bool(privacy, "show_server", fallback.showServer()),
                NetJson.bool(privacy, "share_position", fallback.sharePosition()),
                NetJson.bool(privacy, "show_cosmetics", fallback.showCosmetics()), fallback.cloudSync());
    }

    private static void onClient(Runnable task) {
        Minecraft.getInstance().execute(task);
    }

    /** A call with the session, signing in again once when the access token has expired. */
    private JsonObject authed(Request request) throws NetworkApi.ApiException {
        NetworkApi current = this.api;
        UUID uuid = this.account;
        if (current == null || uuid == null) {
            throw new NetworkApi.ApiException("offline", "Orbit is offline.", 0);
        }

        try {
            return request.send(current);
        } catch (NetworkApi.ApiException e) {
            if (e.status() != 401) {
                throw e;
            }

            signIn(uuid);
            return request.send(current);
        }
    }

    @FunctionalInterface
    private interface Request {
        JsonObject send(NetworkApi api) throws NetworkApi.ApiException;
    }

    /** Runs a call in the background; {@code then} gets the answer on the client thread, failures become a notice. */
    private void call(Request request, Consumer<JsonObject> then) {
        ScheduledExecutorService executor = this.worker;
        if (executor == null) {
            Toasts.notice(JelloText.t("orbit.toast.offline", "Orbit is offline."));
            return;
        }

        executor.execute(() -> {
            try {
                JsonObject answer = authed(request);
                onClient(() -> then.accept(answer));
            } catch (NetworkApi.ApiException e) {
                String text = e.offline() ? JelloText.t("orbit.toast.offline", "Orbit is offline.") : e.getMessage();
                onClient(() -> Toasts.notice(text));
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ the client's tick

    /** Called every client tick; {@code active} is false outside Jello mode. */
    void tick(Minecraft mc, boolean active) {
        this.enabled = active;
        if (this.ticks++ % 20 == 0) {
            UUID uuid = mc.getUser().getProfileId();
            this.selfName = mc.getUser().getName();
            this.selfUuid = uuid;
            this.signInPossible = NetworkIdentity.canSignIn();
        }

        long now = System.currentTimeMillis();
        this.emotes.values().removeIf(emote -> now - emote.startedAt()
                > (emote.emote().loops() ? REMOTE_LOOP_MILLIS : REMOTE_EMOTE_MILLIS));
        this.invites.removeIf(invite -> invite.expiresAt() > 0 && now > invite.expiresAt());
        NetworkSocket current = this.socket;
        if (this.status != Status.ONLINE || current == null) {
            return;
        }

        if (this.ticks % 20 == 1) {
            sendPresence(mc, current, now);
            sendPosition(mc, current);
            uploadLoadout();
        }

        if (this.ticks % 100 == 2) {
            watchPlayers(mc, current);
        }
    }

    private void sendPresence(Minecraft mc, NetworkSocket current, long now) {
        if (this.choices.appearOffline()) {
            this.presenceSent = null;
            return;
        }

        JsonObject presence = presence(mc);
        String text = presence.toString();
        if (!text.equals(this.presenceSent) && now - this.presenceSentAt >= PRESENCE_GAP) {
            this.presenceSent = text;
            this.presenceSentAt = now;
            current.send(presence);
        }
    }

    private JsonObject presence(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            return NetJson.of("type", "presence.set", "state", "online", "activity", "menu");
        }

        boolean single = mc.hasSingleplayerServer();
        JsonObject out = NetJson.of("type", "presence.set", "state", "in_game",
                "activity", single ? "singleplayer" : "multiplayer");
        if (this.choices.showServer()) {
            ServerRef server = currentServer();
            // A LAN world has no address, and the service takes no server without one.
            if (server != null && !server.address().isEmpty()) {
                out.add("server", server.json());
            }

            out.addProperty("dimension", mc.level.dimension().identifier().toString());
            if (mc.getConnection() != null) {
                out.addProperty("players", mc.getConnection().getOnlinePlayers().size());
            }
        }

        return out;
    }

    /** The multiplayer server the player is on, or null in the menus and singleplayer. A LAN world has no address. */
    public static @Nullable ServerRef currentServer() {
        ServerData data = Minecraft.getInstance().getCurrentServer();
        if (data == null) {
            // For test runs: a singleplayer world that says it is this server.
            String pretend = System.getProperty("jello.network.world");
            return pretend == null || Minecraft.getInstance().level == null ? null : new ServerRef(pretend, pretend);
        }

        return data.isLan() ? new ServerRef("", JelloText.t("orbit.server.lan", "LAN world")) : new ServerRef(data.ip, data.name);
    }

    private void sendPosition(Minecraft mc, NetworkSocket current) {
        if (this.party == null || this.party.members().size() < 2 || mc.player == null || mc.level == null
                || !sharingPosition()) {
            this.positionSent = null;
            return;
        }

        String dimension = mc.level.dimension().identifier().toString();
        ServerRef server = currentServer();
        Position now = new Position(dimension, mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                server == null ? "" : server.address(), System.currentTimeMillis());
        Position last = this.positionSent;
        if (last != null && last.dimension().equals(dimension) && last.server().equals(now.server())) {
            double dx = now.x() - last.x();
            double dy = now.y() - last.y();
            double dz = now.z() - last.z();
            if (dx * dx + dy * dy + dz * dz < 4.0) {
                return;
            }
        }

        this.positionSent = now;
        current.send(NetJson.of("type", "party.pos", "dim", dimension, "x", round(now.x()), "y", round(now.y()),
                "z", round(now.z()), "yaw", round(mc.player.getYRot()),
                "server", now.server().isEmpty() ? null : now.server()));
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private void uploadLoadout() {
        int revision = CosmeticStore.revision();
        if (revision == this.uploadedRevision || !this.choices.showCosmetics()) {
            return;
        }

        this.uploadedRevision = revision;
        JsonObject loadout = new JsonObject();
        for (CosmeticCategory category : CosmeticCategory.values()) {
            if (category != CosmeticCategory.EMOTES) {
                Cosmetic worn = CosmeticStore.equipped(category);
                if (worn != null) {
                    loadout.addProperty(slot(category), worn.id());
                }
            }
        }

        JsonArray wheel = new JsonArray();
        CosmeticStore.wheel().forEach(emote -> wheel.add(emote.key()));
        loadout.add("emotes", wheel);
        call(api -> api.put("/cosmetics/me", NetJson.of("loadout", loadout)), answer -> {
        });
    }

    private static String slot(CosmeticCategory category) {
        return switch (category) {
            case CAPES -> "cape";
            case WINGS -> "wings";
            case HATS -> "hat";
            case HALOS -> "halo";
            case PETS -> "pet";
            case EMOTES -> "emotes";
        };
    }

    private void watchPlayers(Minecraft mc, NetworkSocket current) {
        List<UUID> players = List.of();
        if (mc.level != null && mc.player != null) {
            players = mc.level.players().stream()
                    .filter(player -> player != mc.player)
                    .sorted(Comparator.<AbstractClientPlayer>comparingDouble(player -> player.distanceToSqr(mc.player)))
                    .limit(64)
                    .map(AbstractClientPlayer::getUUID)
                    .sorted()
                    .toList();
        }

        if (!players.equals(this.watched)) {
            this.watched = players;
            JsonArray uuids = new JsonArray();
            players.forEach(uuid -> uuids.add(uuid.toString()));
            current.send(NetJson.of("type", "watch.cosmetics", "uuids", uuids));
        }
    }

    // ------------------------------------------------------------------------------------------------ what arrives

    private void readFriends(JsonObject lists) {
        this.friends.clear();
        for (Friend friend : NetJson.list(lists, "friends", Friend::read)) {
            this.friends.put(friend.uuid(), friend);
        }

        this.incoming = NetJson.list(lists, "incoming", FriendRequest::read);
        this.outgoing = NetJson.list(lists, "outgoing", FriendRequest::read);
        this.blocked = NetJson.list(lists, "blocked", UserRef::read);
        publishFriendNames();
    }

    private void onFrame(JsonObject frame) {
        if (this.status == Status.OFF) {
            return;
        }

        String event = NetJson.str(frame, "event", "");
        switch (NetJson.str(frame, "type", "")) {
            case "ready" -> onReady(frame);
            case "presence.update" -> onPresence(NetJson.uuid(frame, "uuid"), Presence.read(NetJson.obj(frame, "presence")));
            case "friend.event" -> onFriendEvent(event, frame);
            case "message.new" -> onMessage(Message.read(NetJson.obj(frame, "message")));
            case "party.event" -> onPartyEvent(event, frame);
            case "party.pos" -> {
                UUID from = NetJson.uuid(frame, "from");
                if (from != null && !isMe(from)) {
                    putPosition(from, Position.read(frame));
                }
            }
            case "party.pos_clear" -> {
                UUID from = NetJson.uuid(frame, "from");
                if (from != null) {
                    this.positions.remove(from);
                }
            }
            case "emote.play" -> {
                UUID from = NetJson.uuid(frame, "from");
                Emote emote = Emote.byKey(NetJson.str(frame, "emote", ""));
                if (from != null) {
                    if (emote == null) {
                        this.emotes.remove(from);
                    } else {
                        this.emotes.put(from, new RemoteEmote(emote, System.currentTimeMillis()));
                    }
                }
            }
            case "cosmetics.update" -> onCosmetics(NetJson.obj(frame, "players"));
            case "waypoint.event" -> onWaypointEvent(event, frame);
            case "ping" -> {
                long now = System.currentTimeMillis();
                PartyPing ping = PingWire.read(frame, now);
                if (ping != null && !isMe(ping.from())) {
                    boolean update = this.pings.get(ping.id()) != null;
                    this.pings.put(ping, now);
                    Pings.received(ping, update);
                }
            }
            case "ping.clear" -> {
                PingWire.Cleared cleared = PingWire.readClear(frame);
                PartyPing ping = cleared == null ? null : this.pings.get(cleared.id());
                if (ping != null && ping.from().equals(cleared.from()) && !ping.local()) {
                    this.pings.clear(cleared.id());
                }
            }
            case "features" -> readFeatures(NetJson.obj(frame, "features"));
            case "error" -> {
                if ("ping".equals(NetJson.str(frame, "for")) || "ping.clear".equals(NetJson.str(frame, "for"))) {
                    Pings.refused(NetJson.str(frame, "code", ""));
                }
            }
            case "me.updated" -> {
                JsonObject user = NetJson.obj(frame, "user");
                if (user != null) {
                    // The launcher or another device changed a switch; it writes the shared config itself.
                    this.presenceSent = null;
                }
            }
            default -> {
            }
        }
    }

    private void onReady(JsonObject frame) {
        if (frame.get("presence") instanceof JsonArray list) {
            list.forEach(entry -> {
                if (entry.isJsonObject()) {
                    UUID uuid = NetJson.uuid(entry.getAsJsonObject(), "uuid");
                    Friend friend = uuid == null ? null : this.friends.get(uuid);
                    if (friend != null) {
                        this.friends.put(uuid, friend.with(Presence.read(NetJson.obj(entry.getAsJsonObject(), "presence"))));
                    }
                }
            });
        }

        this.party = Party.read(NetJson.obj(frame, "party"));
        loadFolders();
        this.invites.clear();
        this.invites.addAll(NetJson.list(frame, "invites", Invite::read));
        this.positions.clear();
        if (frame.get("positions") instanceof JsonArray list) {
            list.forEach(entry -> {
                if (entry.isJsonObject()) {
                    UUID from = NetJson.uuid(entry.getAsJsonObject(), "from");
                    if (from != null && !isMe(from)) {
                        putPosition(from, Position.read(entry.getAsJsonObject()));
                    }
                }
            });
        }

        // The party's live pings, the player's own included, for the time they have left.
        this.pings.clearIf(ping -> !ping.local());
        long now = System.currentTimeMillis();
        long serverTime = NetJson.num(frame, "server_time", 0);
        if (frame.get("pings") instanceof JsonArray list) {
            list.forEach(entry -> {
                PartyPing ping = entry.isJsonObject() ? PingWire.readLive(entry.getAsJsonObject(), now, serverTime) : null;
                if (ping != null) {
                    this.pings.restore(ping, now);
                }
            });
        }
        readFeatures(NetJson.obj(frame, "features"));
    }

    private void readFeatures(@Nullable JsonObject features) {
        boolean on = features == null
                || NetJson.bool(features, "pings", true) && NetJson.bool(features, "positions", true);
        if (!on && this.pingsOn) {
            this.pings.clearIf(ping -> !ping.local());
        }
        this.pingsOn = on;
    }

    private void onPresence(@Nullable UUID uuid, Presence presence) {
        Friend friend = uuid == null ? null : this.friends.get(uuid);
        if (friend == null) {
            return;
        }

        Friend updated = friend.with(presence);
        this.friends.put(uuid, updated);
        if (friend.presence().state() == State.OFFLINE && presence.state() != State.OFFLINE) {
            Toasts.friendOnline(updated);
        }
    }

    private void onFriendEvent(String event, JsonObject frame) {
        switch (event) {
            case "request" -> {
                FriendRequest request = FriendRequest.read(NetJson.obj(frame, "request"));
                if (request != null && !isMe(request.from().uuid())) {
                    this.incoming.removeIf(old -> old.id().equals(request.id()));
                    this.incoming.add(request);
                    Toasts.friendRequest(request);
                }
            }
            case "accepted" -> {
                Friend friend = Friend.read(NetJson.obj(frame, "friend"));
                if (friend != null) {
                    this.friends.put(friend.uuid(), friend);
                    this.incoming.removeIf(request -> request.from().uuid().equals(friend.uuid()));
                    this.outgoing.removeIf(request -> request.to().uuid().equals(friend.uuid()));
                    publishFriendNames();
                }
            }
            case "removed" -> {
                UUID uuid = NetJson.uuid(frame, "uuid");
                if (uuid != null) {
                    this.friends.remove(uuid);
                    publishFriendNames();
                }
            }
            case "request_cancelled" -> {
                String id = NetJson.str(frame, "request_id");
                this.incoming.removeIf(request -> request.id().equals(id));
                this.outgoing.removeIf(request -> request.id().equals(id));
            }
            default -> {
            }
        }
    }

    private void onMessage(@Nullable Message message) {
        if (message == null) {
            return;
        }

        boolean mine = isMe(message.from());
        UUID other = mine ? message.to() : message.from();
        if (!addToThread(other, message) || mine) {
            return;
        }

        if (other.equals(this.openThread)) {
            markRead(other);
            return;
        }

        Friend friend = this.friends.get(other);
        if (friend != null) {
            this.friends.put(other, friend.withUnread(friend.unread() + 1));
            Toasts.message(new UserRef(other, friend.name()), message.text());
        }
    }

    private boolean addToThread(UUID other, Message message) {
        List<Message> thread = this.threads.computeIfAbsent(other, key -> new ArrayList<>());
        for (Message old : thread) {
            if (old.id() == message.id() && message.id() != 0) {
                return false;
            }
        }

        thread.add(message);
        thread.sort(Comparator.comparingLong(Message::createdAt));
        return true;
    }

    private void onPartyEvent(String event, JsonObject frame) {
        switch (event) {
            case "invite" -> {
                Invite invite = Invite.read(NetJson.obj(frame, "invite"));
                if (invite != null && !isMe(invite.from().uuid())) {
                    this.invites.removeIf(old -> old.partyId().equals(invite.partyId()));
                    this.invites.add(invite);
                    Toasts.partyInvite(invite);
                }
            }
            case "invite_cancelled" -> {
                UUID who = NetJson.uuid(frame, "uuid");
                if (who == null || isMe(who)) {
                    String id = NetJson.str(frame, "party_id");
                    this.invites.removeIf(invite -> invite.partyId().equals(id));
                }
            }
            case "removed" -> setParty(null);
            default -> {
                Party updated = Party.read(NetJson.obj(frame, "party"));
                if (updated != null && this.me != null && updated.member(this.me.uuid()) != null) {
                    setParty(updated);
                }
            }
        }
    }

    private void setParty(@Nullable Party updated) {
        Party old = this.party;
        this.party = updated;
        this.positionSent = null;
        if (updated == null) {
            this.positions.clear();
            // the service ends a party's pings with it; pings kept on this PC stay
            this.pings.clearIf(ping -> !ping.local());
        } else {
            this.positions.keySet().removeIf(uuid -> updated.member(uuid) == null);
            this.pings.clearIf(ping -> !ping.local() && updated.member(ping.from()) == null);
            if (old == null || !old.id().equals(updated.id())) {
                loadFolders();
            }
        }
    }

    private void onWaypointEvent(String event, JsonObject frame) {
        switch (event) {
            case "added" -> {
                SharedWaypoint waypoint = SharedWaypoint.read(NetJson.obj(frame, "waypoint"));
                if (waypoint != null) {
                    this.folders.replaceAll(folder -> folder.id().equals(waypoint.folder()) ? folder.with(waypoint) : folder);
                    if (!isMe(waypoint.owner().uuid()) && !legitPositionsOff()) {
                        Toasts.waypoint(waypoint);
                    }
                }
            }
            case "removed" -> {
                String id = NetJson.str(frame, "waypoint_id");
                if (id != null) {
                    this.folders.replaceAll(folder -> folder.without(id));
                }
            }
            case "folder" -> {
                WaypointFolder folder = WaypointFolder.read(NetJson.obj(frame, "folder"));
                if (folder != null) {
                    this.folders.removeIf(old -> old.id().equals(folder.id()));
                    this.folders.add(folder);
                }
            }
            case "folder_removed" -> {
                String id = NetJson.str(frame, "folder_id");
                this.folders.removeIf(old -> old.id().equals(id));
            }
            default -> {
            }
        }
    }

    private void loadFolders() {
        ScheduledExecutorService executor = this.worker;
        if (this.mock || executor == null) {
            return;
        }

        executor.execute(() -> {
            try {
                JsonObject answer = authed(api -> api.get("/waypoints"));
                onClient(() -> {
                    this.folders.clear();
                    this.folders.addAll(NetJson.list(answer, "folders", WaypointFolder::read));
                });
            } catch (NetworkApi.ApiException e) {
                // Shared waypoints can be paused on the service; the party works without them.
            }
        });
    }

    private void onCosmetics(@Nullable JsonObject players) {
        if (players == null) {
            return;
        }

        for (String key : players.keySet()) {
            UUID uuid = NetJson.uuid(key);
            if (uuid != null) {
                Loadout loadout = Loadout.read(NetJson.obj(players, key));
                if (loadout == null) {
                    this.loadouts.remove(uuid);
                } else {
                    this.loadouts.put(uuid, loadout);
                }
            }
        }
    }

    private void reset(Status next) {
        this.status = next;
        this.me = null;
        this.friends.clear();
        this.incoming.clear();
        this.outgoing.clear();
        this.blocked.clear();
        this.party = null;
        this.invites.clear();
        this.threads.clear();
        this.positions.clear();
        this.profiles.clear();
        this.loadouts.clear();
        this.emotes.clear();
        this.pings.clearAll();
        this.folders.clear();
        this.sharedFromHere.clear();
        this.latency = -1;
        this.openThread = null;
        Toasts.clear();
        publishFriendNames();
    }

    void publishFriendNames() {
        if (Client.getInstance().friendManager != null) {
            Client.getInstance().friendManager.setNetworkFriends(this.friends.values().stream()
                    .map(friend -> friend.name().toLowerCase(Locale.ROOT)).collect(Collectors.toSet()));
        }
    }

    // ------------------------------------------------------------------------------------------------ what screens read

    public Status status() {
        return this.status;
    }

    /** Mock only: the menu's "needs a Microsoft account" state. */
    boolean mockNoAccount;

    /** Whether this game can sign in to Orbit: it was started with a Microsoft account. */
    public boolean signInPossible() {
        return this.mock ? !this.mockNoAccount : this.signInPossible;
    }

    /** True once the player has joined the server in use, whether or not it can be reached. */
    public boolean joined() {
        return this.choices.joined();
    }

    /** The Orbit server in use: none, refused, or its address and name. */
    public NetworkConfig.Server orbitServer() {
        return this.orbitServer;
    }

    /** The server in use as the shared config names it now; the worker keeps it current after this. */
    void readOrbitServer() {
        this.config.refresh();
        this.orbitServer = this.config.current();
    }

    public @Nullable UserRef me() {
        return this.me;
    }

    public NetworkConfig.Account choices() {
        return this.choices;
    }

    public int latency() {
        return this.latency;
    }

    public @Nullable String selfPlace() {
        return this.selfPlace;
    }

    /** In the order the service sends them. */
    public List<Friend> friends() {
        return List.copyOf(this.friends.values());
    }

    public List<FriendRequest> outgoing() {
        return List.copyOf(this.outgoing);
    }

    /**
     * How far away another player is in blocks: from their entity when it is loaded, else from the position their party
     * shares on this server and dimension. Null when unknown, and in Jello Legit where positions are off.
     */
    public @Nullable Double distanceTo(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        // Jello Legit on a server not allowed yet: no distances at all, as with no positions
        if (mc.player == null || mc.level == null || isMe(uuid) || legitPositionsOff()) {
            return null;
        }

        Player entity = mc.level.getPlayerByUUID(uuid);
        if (entity != null) {
            return (double) entity.distanceTo(mc.player);
        }

        Position position = this.positions.get(uuid);
        if (position == null || !position.dimension().equals(mc.level.dimension().identifier().toString())
                || !sameWorld(position.server())) {
            return null;
        }

        double dx = position.x() - mc.player.getX();
        double dy = position.y() - mc.player.getY();
        double dz = position.z() - mc.player.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Whether a place shared with this server address is in the world the player is in. Singleplayer and LAN worlds have no
     * address, so nothing from another game matches them.
     */
    public boolean sameWorld(String server) {
        ServerRef here = currentServer();
        if (here == null || here.address().isEmpty()) {
            return this.mock && server.isEmpty();
        }

        return !server.isEmpty() && hostAndPort(here.address()).equals(hostAndPort(server));
    }

    private static String hostAndPort(String address) {
        ServerAddress parsed = ServerAddress.parseString(address);
        String host = parsed.getHost().toLowerCase(Locale.ROOT);
        return (host.endsWith(".") ? host.substring(0, host.length() - 1) : host) + ":" + parsed.getPort();
    }

    // ------------------------------------------------------------------------------------------------ pings and waypoints

    /**
     * The pings to show: the player's own (sent or kept here), and the party's from this world while party positions are
     * allowed here.
     */
    public List<PartyPing> pings() {
        List<PartyPing> live = this.pings.live(System.currentTimeMillis());
        if (live.isEmpty()) {
            return List.of();
        }

        boolean allowed = positionAllowedHere();
        return live.stream().filter(ping -> ping.local() || isMe(ping.from()) || allowed && sameWorld(ping.server())).toList();
    }

    /** Every ping this client knows, the feed's included. */
    public PingBook pingBook() {
        return this.pings;
    }

    /** Run by {@code NetworkMock}: nothing goes out, everything is taken as sent. */
    public boolean isMock() {
        return this.mock;
    }

    /** The service takes pings: both its {@code pings} and {@code positions} switches are on. */
    public boolean pingsOn() {
        return this.pingsOn;
    }

    /** What became of a ping the player sent. */
    public enum Sent {
        PARTY,
        /** Orbit went away: it stays on this PC. */
        LOCAL,
        /** Over the service's limit: not sent, not shown. */
        SLOW_DOWN
    }

    /**
     * Sends one of the player's pings to the party, or updates it (the same id), within the service's limits: new pings 3
     * in 3 s and 20 a minute; updates and On my way 10 in 10 s. The player's own marker shows unless it is too soon.
     */
    public Sent sendPing(PartyPing ping) {
        long now = System.currentTimeMillis();
        boolean light = ping.kind() == PingKind.OMW || this.pings.get(ping.id()) != null;
        if (!this.pingRoom(light, now)) {
            return Sent.SLOW_DOWN;
        }

        NetworkSocket current = this.socket;
        if (!this.mock && (this.status != Status.ONLINE || current == null)) {
            this.pings.put(new PartyPing(ping.id(), ping.from(), ping.kind(), ping.dimension(), ping.x(), ping.y(), ping.z(),
                    ping.server(), ping.target(), ping.far(), ping.at(), ping.showMillis(), true), now);
            return Sent.LOCAL;
        }

        if (!this.mock) {
            current.send(PingWire.send(ping));
        }

        (light ? this.pingsLight : this.pingsNew).add(now);
        this.pings.put(ping, now);
        return Sent.PARTY;
    }

    private boolean pingRoom(boolean light, long now) {
        this.pingsNew.removeIf(at -> now - at >= 60_000L);
        this.pingsLight.removeIf(at -> now - at >= 10_000L);
        if (light) {
            return this.pingsLight.size() < 10;
        }

        long recent = this.pingsNew.stream().filter(at -> now - at < 3_000L).count();
        return this.pingsNew.size() < 20 && recent < 3;
    }

    /** Keeps one of the player's pings on this PC only. */
    public void keepPing(PartyPing ping) {
        this.pings.put(ping, System.currentTimeMillis());
    }

    /** Pings a place for the party (Go here), as the Atlas and Spotlight do. Null when nothing could be pinged. */
    public @Nullable PartyPing ping(BlockPos pos, String dimension) {
        return Pings.placeAt(pos, dimension, PingKind.GO);
    }

    /** Takes back one of the player's pings, for everyone. */
    public void removePing(UUID id) {
        PartyPing ping = this.pings.get(id);
        if (ping == null || !isMe(ping.from()) && !ping.local()) {
            return;
        }

        this.pings.clear(id);
        NetworkSocket current = this.socket;
        long now = System.currentTimeMillis();
        if (!ping.local() && !this.mock && this.status == Status.ONLINE && current != null && this.pingRoom(true, now)) {
            current.send(PingWire.clear(id));
            this.pingsLight.add(now);
        }
    }

    public List<WaypointFolder> partyFolders() {
        Party current = this.party;
        return current == null ? List.of()
                : this.folders.stream().filter(folder -> current.id().equals(folder.partyId())).toList();
    }

    /** The local waypoint a shared one was made from in this game, or null. */
    public @Nullable UUID sharedFrom(String sharedId) {
        return this.sharedFromHere.get(sharedId);
    }

    /** Puts a waypoint in the party's folder, making the folder on first use. */
    public void shareWaypoint(Waypoint waypoint) {
        Party current = this.party;
        if (current != null && legitPositionsOff()) {
            Toasts.notice(JelloText.t("orbit.toast.partyOff", "Party positions are off on this server. Allow them with {0}.", NetworkEntry.friendsKeyLabel()));
            return;
        }

        List<WaypointFolder> own = partyFolders();
        if (current == null || own.stream().flatMap(folder -> folder.waypoints().stream())
                .anyMatch(shared -> waypoint.id().equals(this.sharedFromHere.get(shared.id())))) {
            return;
        }

        ServerRef server = currentServer();
        String name = waypoint.name().length() > 48 ? waypoint.name().substring(0, 48) : waypoint.name();
        // No address would mean "show everywhere"; a world without one gets a name nothing else has.
        JsonObject body = NetJson.of("name", name, "dim", waypoint.dim().identifier().toString(),
                "x", waypoint.pos().getX(), "y", waypoint.pos().getY(), "z", waypoint.pos().getZ(),
                "color", waypoint.color() & 0xFFFFFF, "icon", waypoint.icon(),
                "server", server == null || server.address().isEmpty() ? LOCAL_WORLD : server.address());
        String folder = own.isEmpty() ? null : own.getFirst().id();
        call(api -> {
            String into = folder != null ? folder : NetJson.str(api.post("/waypoints/folders",
                    NetJson.of("name", "Party waypoints", "party_id", current.id())), "id");
            body.addProperty("folder_id", into);
            return api.post("/waypoints", body);
        }, answer -> {
            SharedWaypoint saved = SharedWaypoint.read(answer);
            if (saved != null) {
                this.sharedFromHere.put(saved.id(), waypoint.id());
                loadFolders();
            }
        });
    }

    public @Nullable Position positionOf(UUID uuid) {
        return this.positions.get(uuid);
    }

    public @Nullable Loadout loadoutOf(UUID uuid) {
        return this.loadouts.get(uuid);
    }

    public @Nullable Friend friend(UUID uuid) {
        return this.friends.get(uuid);
    }

    public List<FriendRequest> incoming() {
        return List.copyOf(this.incoming);
    }

    public @Nullable Party party() {
        return this.party;
    }

    public List<Invite> invites() {
        return List.copyOf(this.invites);
    }

    public List<Message> thread(UUID uuid) {
        return this.threads.getOrDefault(uuid, List.of());
    }

    public @Nullable FriendProfile profile(UUID uuid) {
        return this.profiles.get(uuid);
    }

    public @Nullable RemoteEmote emote(UUID uuid) {
        return this.emotes.get(uuid);
    }

    public boolean isJelloUser(UUID uuid) {
        return this.loadouts.containsKey(uuid) || this.friends.containsKey(uuid)
                || this.party != null && this.party.member(uuid) != null;
    }

    public boolean isMe(UUID uuid) {
        return uuid.equals(this.me == null ? this.selfUuid : this.me.uuid());
    }

    /**
     * Whether the party gets this player's position: the launcher's switch, not while appearing offline, and only where
     * {@link #positionAllowedHere()}.
     */
    public boolean sharingPosition() {
        return this.choices.sharePosition() && !this.choices.appearOffline() && positionAllowedHere();
    }

    public static boolean legit() {
        return Client.getInstance().clientMode == ClientMode.LEGIT;
    }

    /**
     * Whether party positions, shared pins and pings go both ways here. Jello: on, except a server in {@link ServerRules}'
     * list that the player did not turn on. Jello Legit: only on a server the player allowed ({@link LegitServers}), never
     * on one in that list. Singleplayer and LAN worlds have no address and are always on.
     */
    public boolean positionAllowedHere() {
        ServerRef server = currentServer();
        if (server == null || server.address().isEmpty()) {
            return true;
        }

        return legit() ? LegitServers.allowed(server.address()) : ServerRules.allowsPosition(server.address());
    }

    /** In Jello Legit on a server not allowed yet: the party list shows names and online or away only. */
    public boolean legitPositionsOff() {
        return legit() && !positionAllowedHere();
    }

    private void putPosition(UUID uuid, Position position) {
        Position old = this.positions.put(uuid, position);
        boolean still = old != null && old.dimension().equals(position.dimension()) && old.server().equals(position.server())
                && Math.abs(old.x() - position.x()) < 2.0 && Math.abs(old.z() - position.z()) < 2.0;
        if (!still) {
            this.movedAt.put(uuid, position.at());
        }
    }

    /**
     * Whole minutes a member's shared position has not moved, once that is 5 or more ("Away · n min"); -1 otherwise, and
     * when they share no position. Worked out here: the service has no idle time.
     */
    public int awayMinutes(UUID uuid) {
        Position position = this.positions.get(uuid);
        if (position == null) {
            return -1;
        }

        long since = this.movedAt.getOrDefault(uuid, position.at());
        long minutes = (System.currentTimeMillis() - since) / 60_000L;
        return minutes >= 5 ? (int) Math.min(minutes, 999) : -1;
    }

    // ------------------------------------------------------------------------------------------------ what screens do

    public void addFriend(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.requestSent", "Friend request sent to {0}.", trimmed));
            return;
        }

        call(api -> api.post("/friends/requests", NetJson.of("name", trimmed)), answer -> {
            Friend friend = Friend.read(NetJson.obj(answer, "friend"));
            if (friend != null) {
                this.friends.put(friend.uuid(), friend);
                this.incoming.removeIf(request -> request.from().uuid().equals(friend.uuid()));
                publishFriendNames();
                Toasts.notice(JelloText.t("orbit.toast.nowFriends", "You and {0} are now friends.", friend.name()));
            } else {
                FriendRequest request = FriendRequest.read(NetJson.obj(answer, "request"));
                if (request != null) {
                    this.outgoing.add(request);
                }

                Toasts.notice(JelloText.t("orbit.toast.requestSent", "Friend request sent to {0}.", trimmed));
            }
        });
    }

    public void acceptRequest(FriendRequest request) {
        this.incoming.removeIf(old -> old.id().equals(request.id()));
        if (this.mock) {
            return;
        }

        call(api -> api.post("/friends/requests/" + request.id() + "/accept", null), answer -> {
            Friend friend = Friend.read(answer);
            if (friend != null) {
                this.friends.put(friend.uuid(), friend);
                publishFriendNames();
            }
        });
    }

    public void declineRequest(FriendRequest request) {
        this.incoming.removeIf(old -> old.id().equals(request.id()));
        if (!this.mock) {
            call(api -> api.delete("/friends/requests/" + request.id()), answer -> {
            });
        }
    }

    public void removeFriend(UUID uuid) {
        if (this.mock) {
            this.friends.remove(uuid);
            publishFriendNames();
            return;
        }

        call(api -> api.delete("/friends/" + uuid), answer -> {
            this.friends.remove(uuid);
            publishFriendNames();
        });
    }

    public void block(UUID uuid) {
        Consumer<JsonObject> done = answer -> {
            this.friends.remove(uuid);
            this.threads.remove(uuid);
            this.incoming.removeIf(request -> request.from().uuid().equals(uuid));
            this.invites.removeIf(invite -> invite.from().uuid().equals(uuid));
            this.loadouts.remove(uuid);
            publishFriendNames();
            Toasts.notice(JelloText.t("orbit.toast.blocked", "Player blocked."));
        };
        if (this.mock) {
            done.accept(new JsonObject());
            return;
        }

        call(api -> api.post("/blocks/" + uuid, null), done);
    }

    /** The service attaches the recent messages with that player itself. */
    public void report(UUID uuid, String reason) {
        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.reportSent", "Report sent. Thank you."));
            return;
        }

        call(api -> api.post("/reports", NetJson.of("uuid", uuid.toString(), "reason", reason)),
                answer -> Toasts.notice(JelloText.t("orbit.toast.reportSent", "Report sent. Thank you.")));
    }

    public void loadProfile(UUID uuid) {
        if (this.mock) {
            return;
        }

        call(api -> api.get("/friends/" + uuid), answer -> {
            FriendProfile profile = FriendProfile.read(answer);
            if (profile != null) {
                this.profiles.put(uuid, profile);
            }
        });
    }

    public void openThread(UUID uuid) {
        this.openThread = uuid;
        if (this.mock) {
            markRead(uuid);
            return;
        }

        call(api -> api.get("/messages/" + uuid + "?limit=50"), answer -> {
            for (Message message : NetJson.list(answer, "messages", Message::read)) {
                addToThread(uuid, message);
            }

            markRead(uuid);
        });
    }

    public void closeThread() {
        this.openThread = null;
    }

    private void markRead(UUID uuid) {
        Friend friend = this.friends.get(uuid);
        if (friend != null) {
            this.friends.put(uuid, friend.withUnread(0));
        }

        List<Message> thread = this.threads.get(uuid);
        if (!this.mock && thread != null && !thread.isEmpty()) {
            long last = thread.get(thread.size() - 1).id();
            call(api -> api.post("/messages/" + uuid + "/read", NetJson.of("up_to", last)), answer -> {
            });
        }
    }

    public void sendMessage(UUID uuid, String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty() || this.me == null) {
            return;
        }

        String body = trimmed.substring(0, Math.min(500, trimmed.length()));
        if (this.mock) {
            addToThread(uuid, new Message(System.nanoTime(), this.me.uuid(), uuid, body, System.currentTimeMillis()));
            return;
        }

        String clientId = UUID.randomUUID().toString();
        call(api -> api.post("/messages/" + uuid, NetJson.of("text", body, "client_id", clientId)), answer -> {
            Message message = Message.read(answer);
            if (message != null) {
                addToThread(uuid, message);
            }
        });
    }

    /** Invites a friend, making a party around the current server first when there is none. */
    public void invite(Friend friend) {
        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.invited", "Invited {0} to your party.", friend.name()));
            return;
        }

        Party current = this.party;
        String done = JelloText.t("orbit.toast.invited", "Invited {0} to your party.", friend.name());
        if (current != null) {
            call(api -> api.post("/parties/" + current.id() + "/invites", NetJson.of("uuid", friend.uuid().toString())),
                    answer -> Toasts.notice(done));
            return;
        }

        ServerRef server = currentServer();
        JsonArray invite = new JsonArray();
        invite.add(friend.uuid().toString());
        JsonObject body = NetJson.of("profile", launchProfile(), "invite", invite,
                "server", server == null || server.address().isEmpty() ? null : server.json());
        call(api -> api.post("/parties", body), answer -> {
            setParty(Party.read(answer));
            Toasts.notice(done);
        });
    }

    private static JsonObject launchProfile() {
        boolean legit = Client.getInstance().clientMode == ClientMode.LEGIT;
        return NetJson.of("name", "Default", "version", SharedConstants.getCurrentVersion().name(),
                "client", legit ? "jello_legit" : "jello");
    }

    /** Accepts an invite and connects to the party's server. */
    public void acceptInvite(Invite invite) {
        this.invites.removeIf(old -> old.partyId().equals(invite.partyId()));
        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.joinedParty", "You joined {0}'s party.", invite.from().name()));
            return;
        }

        call(api -> api.post("/parties/" + invite.partyId() + "/join", null), answer -> {
            Party joined = Party.read(answer);
            setParty(joined);
            ServerRef server = joined == null ? null : joined.server();
            if (server != null && (Minecraft.getInstance().level == null || !sameWorld(server.address()))) {
                connect(server);
            }
        });
    }

    public void declineInvite(Invite invite) {
        this.invites.removeIf(old -> old.partyId().equals(invite.partyId()));
        if (!this.mock) {
            call(api -> api.delete("/parties/" + invite.partyId() + "/invites/me"), answer -> {
            });
        }
    }

    public void leaveParty() {
        Party current = this.party;
        if (current == null) {
            return;
        }

        if (this.mock) {
            setParty(null);
            return;
        }

        call(api -> api.delete("/parties/" + current.id() + "/members/me"), answer -> setParty(null));
    }

    /** Leaves the current world and joins {@code server}. The address is another player's text, so it is checked first. */
    public void connect(ServerRef server) {
        Minecraft mc = Minecraft.getInstance();
        String address = server.address().trim();
        if (address.isEmpty() || !ServerAddress.isValidAddress(address)) {
            Toasts.notice(JelloText.t("orbit.toast.noAddress", "That server has no address to join."));
            return;
        }

        if (mc.level != null && sameWorld(address)) {
            Toasts.notice(JelloText.t("orbit.toast.alreadyOn", "You are already on {0}.", server.name()));
            return;
        }

        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.wouldJoin", "Would join {0}.", server.name()));
            return;
        }

        if (mc.level != null) {
            mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
        }

        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                new ServerData(server.name(), address, ServerData.Type.OTHER), false, null);
    }

    /** True when the player is signed in with a Microsoft account, which Jello Network needs. */
    public static boolean canSignIn() {
        return NetworkIdentity.canSignIn();
    }

    /**
     * The player pressed Join in the game (the welcome tour): saved to the shared config, which the worker reads on its
     * next step. Sign-in is the launcher's account, as always.
     */
    public void join(NetworkConfig.Account choices) {
        Minecraft mc = Minecraft.getInstance();
        if (!this.mock && !this.config.join(mc.getUser().getProfileId(), mc.getUser().getName(), choices)) {
            this.config.refresh();
            this.orbitServer = this.config.current();
            Toasts.notice(switch (this.orbitServer.kind()) {
                case NONE -> JelloText.t("orbit.toast.noServer", "No Orbit server. Add one in the launcher, Settings → Orbit.");
                case REFUSED -> JelloText.t("orbit.toast.serverRefused", "Orbit server address not allowed.");
                default -> JelloText.t("orbit.toast.joinFailed", "Could not join Orbit.");
            });
            return;
        }

        this.choices = choices;
        if (this.mock) {
            this.status = Status.ONLINE;
        }
    }

    public void setAppearOffline(boolean value) {
        setSwitch("appearOffline", value);
    }

    public void setShowServer(boolean value) {
        setSwitch("showServer", value);
    }

    public void setSharePosition(boolean value) {
        setSwitch("sharePosition", value);
    }

    public void setCloudSync(boolean value) {
        NetworkConfig.Account old = this.choices;
        this.choices = new NetworkConfig.Account(old.joined(), old.appearOffline(), old.showServer(), old.sharePosition(),
                old.showCosmetics(), value);
        UUID uuid = this.selfUuid;
        if (!this.mock && uuid != null && !this.config.setSync(uuid, value)) {
            this.choices = old;
            Toasts.notice(JelloText.t("orbit.toast.saveSwitch", "Could not save that switch."));
        }
    }

    /**
     * Signs out of Orbit: the service forgets this session, the shared config says not joined (the launcher reads that
     * too) and the stored session is dropped. Skins and Wardrobe keep working.
     */
    public void leave() {
        NetworkConfig.Account kept = this.choices;
        NetworkConfig.Account left = new NetworkConfig.Account(false, kept.appearOffline(), kept.showServer(),
                kept.sharePosition(), kept.showCosmetics(), kept.cloudSync());
        if (this.mock) {
            this.choices = left;
            this.status = Status.OFF;
            return;
        }

        UUID uuid = this.selfUuid != null ? this.selfUuid : Minecraft.getInstance().getUser().getProfileId();
        if (!this.config.leave(uuid)) {
            Toasts.notice(JelloText.t("orbit.toast.signOutFailed", "Could not sign out of Orbit."));
            return;
        }

        ScheduledExecutorService executor = this.worker;
        NetworkApi current = this.api;
        NetworkIdentity keeper = this.identity;
        if (executor != null) {
            executor.execute(() -> {
                try {
                    if (current != null && current.accessToken() != null) {
                        current.post("/auth/logout", null);
                    }
                } catch (NetworkApi.ApiException e) {
                    // Signed out here all the same; that session runs out on its own.
                }

                if (current != null && keeper != null) {
                    keeper.forget(current.origin(), uuid);
                }

                disconnect();
            });
        }

        reset(Status.OFF);
        this.choices = left;
    }

    /** Saves everything Orbit keeps about this account to {@code <game dir>/jello/orbit-export-<date>.zip}. */
    public void exportData() {
        java.nio.file.Path into = Client.getInstance().file.toPath()
                .resolve("orbit-export-" + java.time.LocalDate.now() + ".zip");
        if (this.mock) {
            Toasts.notice(JelloText.t("orbit.toast.exported", "Saved your Orbit data as {0} in the Jello folder.", into.getFileName()));
            return;
        }

        ScheduledExecutorService executor = this.worker;
        if (executor == null || this.status != Status.ONLINE) {
            Toasts.notice(JelloText.t("orbit.toast.offline", "Orbit is offline."));
            return;
        }

        Toasts.notice(JelloText.t("orbit.toast.gettingData", "Getting your Orbit data…"));
        executor.execute(() -> {
            try {
                authed(api -> {
                    api.download("/me/export", into);
                    return new JsonObject();
                });
                onClient(() -> Toasts.notice(JelloText.t("orbit.toast.exported", "Saved your Orbit data as {0} in the Jello folder.", into.getFileName())));
            } catch (NetworkApi.ApiException e) {
                String text = e.offline() ? JelloText.t("orbit.toast.offline", "Orbit is offline.") : e.getMessage();
                onClient(() -> Toasts.notice(text));
            }
        });
    }

    /** Deletes the Orbit account and everything in it, then signs out. Nothing on this computer is touched. */
    public void deleteAccount() {
        if (this.mock) {
            leave();
            Toasts.notice(JelloText.t("orbit.toast.deleted", "Your Orbit account was deleted."));
            return;
        }

        call(api -> api.delete("/me"), answer -> {
            leave();
            Toasts.notice(JelloText.t("orbit.toast.deleted", "Your Orbit account was deleted."));
        });
    }

    public void setShowCosmetics(boolean value) {
        setSwitch("showCosmetics", value);
    }

    /** Writes a switch to the shared config; the worker sees the change and tells the service. */
    private void setSwitch(String key, boolean value) {
        NetworkConfig.Account old = this.choices;
        boolean offline = "appearOffline".equals(key) ? value : old.appearOffline();
        boolean server = "showServer".equals(key) ? value : old.showServer();
        boolean position = "sharePosition".equals(key) ? value : old.sharePosition();
        boolean cosmetics = "showCosmetics".equals(key) ? value : old.showCosmetics();
        this.choices = new NetworkConfig.Account(old.joined(), offline, server, position, cosmetics, old.cloudSync());
        UUID uuid = this.selfUuid;
        if (!this.mock && uuid != null && !this.config.setPrivacy(uuid, key, value)) {
            this.choices = old;
            Toasts.notice(JelloText.t("orbit.toast.saveSwitch", "Could not save that switch."));
        }
    }

    /** Tells players who are watching that an emote started, or (null) that a looping one stopped. */
    public void emotePlayed(@Nullable Emote emote) {
        NetworkSocket current = this.socket;
        if (current == null) {
            return;
        }

        if (emote == null) {
            if (this.emoteLooping) {
                this.emoteLooping = false;
                current.send(NetJson.of("type", "emote.play"));
            }

            return;
        }

        long now = System.currentTimeMillis();
        if (this.choices.showCosmetics() && !this.choices.appearOffline() && now - this.emoteSentAt >= 3_000) {
            this.emoteSentAt = now;
            this.emoteLooping = emote.loops();
            current.send(NetJson.of("type", "emote.play", "emote", emote.key()));
        }
    }
}
