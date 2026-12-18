package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.hud.party.DemoParty;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.hud.party.PartySource;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.hud.party.PartyHud;
import com.mentalfrostbyte.jello.hud.party.PartyListOptions;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.ping.PingAim;
import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingOptions;
import com.mentalfrostbyte.jello.network.ping.PingText;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetModels.SharedWaypoint;
import com.mentalfrostbyte.jello.network.NetModels.WaypointFolder;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The real party for the Atlas, MiniMap 2, the compass and the in-world markers. A member is placed where their entity is,
 * or where they last said they were on this server; on a server whose rules ban maps, only while in plain sight. Client
 * thread.
 */
public final class NetworkPartyFeed implements AtlasPartyFeed {
    private static final double PLAIN_SIGHT = 64.0;

    private NetworkPartyFeed() {
    }

    /** Takes the Atlas's and the HUD's party, except where a dev shot asked for their demo ones. */
    static void install() {
        if (!Boolean.getBoolean("jello.atlas.demo")) {
            AtlasParty.install(new NetworkPartyFeed());
        }

        if (!DemoParty.requested()) {
            PartySource.install(new Hud());
        }
    }

    /** True when the party member is drawn in the world by the Atlas HUD's marker. */
    public static boolean marks(UUID uuid) {
        Party party = party();
        NetModels.Member member = party == null ? null : party.member(uuid);
        return member != null && !NetworkClient.get().isMe(uuid) && place(member) != null;
    }

    private static @Nullable Party party() {
        NetworkClient client = NetworkClient.get();
        return NetworkEntry.active() && client.me() != null ? client.party() : null;
    }

    private static List<NetModels.Member> others() {
        Party party = party();
        return party == null ? List.of()
                : party.members().stream().filter(member -> !NetworkClient.get().isMe(member.uuid())).toList();
    }

    /** Where a member is, as far as this player may know. */
    private record Place(ResourceKey<Level> dimension, Vec3 feet) {
    }

    private static @Nullable Place place(NetModels.Member member) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return null;
        }

        NetworkClient client = NetworkClient.get();
        boolean allowed = client.positionAllowedHere();
        Player here = mc.level.getPlayerByUUID(member.uuid());
        if (here != null) {
            // No looking through walls for anyone where maps are banned; in Jello Legit nothing at all until the player
            // allows the server.
            boolean seen = !NetworkClient.legit() && !here.isInvisible() && !here.isDiscrete() && !here.isSpectator()
                    && mc.player.distanceToSqr(here) <= PLAIN_SIGHT * PLAIN_SIGHT && mc.player.hasLineOfSight(here);
            return allowed || seen ? new Place(mc.level.dimension(), here.position()) : null;
        }

        Position position = client.positionOf(member.uuid());
        if (!member.online() || !allowed || position == null || !client.sameWorld(position.server())) {
            return null;
        }

        ResourceKey<Level> dimension = dimension(position.dimension());
        return dimension == null ? null : new Place(dimension, new Vec3(position.x(), position.y(), position.z()));
    }

    private static String whyUnplaced(NetModels.Member member) {
        NetworkClient client = NetworkClient.get();
        Position position = client.positionOf(member.uuid());
        if (!client.positionAllowedHere()) {
            return JelloText.t("orbit.party.hiddenHere", "Hidden on this server");
        }

        return position == null || client.sameWorld(position.server()) ? JelloText.t("orbit.party.positionHidden", "Position hidden") : JelloText.t("orbit.party.otherServer", "On another server");
    }

    private static @Nullable ResourceKey<Level> dimension(String id) {
        Identifier parsed = id.isEmpty() ? null : Identifier.tryParse(id);
        return parsed == null ? null : ResourceKey.create(Registries.DIMENSION, parsed);
    }

    private static String nameOf(UUID uuid) {
        Party party = party();
        NetModels.Member member = party == null ? null : party.member(uuid);
        return member == null ? JelloText.t("orbit.party.someone", "Someone") : member.name();
    }

    // ------------------------------------------------------------------------------------------------ the Atlas

    @Override
    public boolean connected() {
        return party() != null;
    }

    @Override
    public String providerName() {
        return "Orbit";
    }

    @Override
    public List<Member> members() {
        List<Member> out = new ArrayList<>();
        for (NetModels.Member member : others()) {
            Place place = place(member);
            out.add(new Member(member.uuid(), member.name(), member.online(),
                    place == null ? Member.NOWHERE : place.dimension(),
                    place == null ? BlockPos.ZERO : BlockPos.containing(place.feet()),
                    place == null ? whyUnplaced(member) : "", PingColors.of(member.uuid()),
                    Avatars.image(member.uuid())));
        }

        return out;
    }

    @Override
    public List<Folder> folders() {
        if (party() == null || NetworkClient.get().legitPositionsOff()) {
            return List.of();
        }

        List<Folder> out = new ArrayList<>();
        for (WaypointFolder folder : NetworkClient.get().partyFolders()) {
            List<Shared> shared = new ArrayList<>();
            for (SharedWaypoint entry : folder.waypoints()) {
                Waypoint waypoint = waypoint(entry);
                if (waypoint != null) {
                    shared.add(new Shared(waypoint, entry.owner().uuid(), entry.owner().name()));
                }
            }

            out.add(new Folder(folder.id(), folder.name(), shared));
        }

        return out;
    }

    /** A shared waypoint as the Atlas draws one, or null when it belongs to another server. */
    private static @Nullable Waypoint waypoint(SharedWaypoint shared) {
        NetworkClient client = NetworkClient.get();
        String server = shared.server();
        boolean here = server.isEmpty() || (server.equals(NetworkClient.LOCAL_WORLD)
                ? NetworkClient.currentServer() == null || NetworkClient.currentServer().address().isEmpty()
                : client.sameWorld(server));
        ResourceKey<Level> dimension = dimension(shared.dimension());
        if (!here || dimension == null) {
            return null;
        }

        // The one it was shared from keeps its id, so the map draws it once.
        UUID id = client.sharedFrom(shared.id());
        if (id == null) {
            id = UUID.nameUUIDFromBytes(shared.id().getBytes(StandardCharsets.UTF_8));
        }

        return new Waypoint(id, shared.name(), new BlockPos(shared.x(), shared.y(), shared.z()), true, dimension,
                0xFF000000 | shared.color(), shared.icon(), Waypoint.Type.MANUAL, true);
    }

    @Override
    public List<Ping> pings() {
        // the player's own pings show without a party too: they stay on this PC
        return Pings.visible().stream().filter(ping -> dimension(ping.dimension()) != null).map(NetworkPartyFeed::ping).toList();
    }

    private static Ping ping(PartyPing ping) {
        boolean mine = ping.local() || NetworkClient.get().isMe(ping.from());
        return new Ping(ping.id(), mine ? null : ping.from(), mine ? Pings.nameOf(ping.from()) : nameOf(ping.from()),
                dimension(ping.dimension()), BlockPos.containing(ping.x(), ping.y(), ping.z()), ping.at(), ping.expiresAt());
    }

    @Override
    public @Nullable Ping ping(BlockPos pos, ResourceKey<Level> dimension) {
        PartyPing sent = NetworkClient.get().ping(pos, dimension.identifier().toString());
        return sent == null ? null : ping(sent);
    }

    @Override
    public @Nullable Ping ping(BlockPos pos, ResourceKey<Level> dimension, String kind) {
        PartyPing sent = Pings.placeAt(pos, dimension.identifier().toString(), PingKind.byWire(kind));
        return sent == null ? null : ping(sent);
    }

    @Override
    public List<LivePing> livePings() {
        NetworkClient client = NetworkClient.get();
        long now = System.currentTimeMillis();
        List<PartyPing> visible = Pings.visible();
        List<LivePing> out = new ArrayList<>();
        for (PartyPing ping : visible) {
            if (dimension(ping.dimension()) == null) {
                continue;
            }
            List<UUID> going = new ArrayList<>();
            boolean me = false;
            for (PartyPing omw : client.pingBook().onTheWay(ping.id(), now)) {
                if (client.isMe(omw.from()) || omw.local()) {
                    me = true;
                } else if (!going.contains(omw.from())) {
                    going.add(omw.from());
                }
            }
            out.add(new LivePing(ping(ping), ping.kind().wire(), ping.kind().label(), PingText.title(ping),
                    PingColors.of(ping.from()), going, me, ping.joins(), Avatars.image(ping.from())));
        }
        return out;
    }

    @Override
    public int pingColor() {
        NetModels.UserRef me = NetworkClient.get().me();
        Minecraft mc = Minecraft.getInstance();
        UUID id = me != null ? me.uuid() : mc.player != null ? mc.player.getUUID() : null;
        return id == null ? PingColors.of(List.of(), new UUID(0, 0), PingOptions.colourBlind()) : PingColors.of(id);
    }

    @Override
    public @Nullable String pingKey() {
        return Pings.keyLabel();
    }

    @Override
    public void onMyWay(UUID id) {
        Pings.onMyWay(id);
    }

    @Override
    public void clearMine() {
        Pings.clearMine();
    }

    @Override
    public void undoPing(UUID id) {
        NetworkClient.get().removePing(id);
    }

    @Override
    public void share(Waypoint waypoint) {
        NetworkClient.get().shareWaypoint(waypoint);
    }

    @Override
    public void invite() {
        Minecraft.getInstance().gui.setScreen(new FriendsScreen());
    }

    // ------------------------------------------------------------------------------------------------ the HUD

    private static final class Hud implements PartySource {
        /** The face each player's markers were last given; it changes when the real skin arrives. */
        private final Map<UUID, BufferedImage> faces = new HashMap<>();

        @Override
        public List<PartySource.Member> members() {
            List<PartySource.Member> out = new ArrayList<>();
            for (NetModels.Member member : others()) {
                BufferedImage face = Avatars.image(member.uuid());
                if (this.faces.put(member.uuid(), face) != face) {
                    Heads.preset(member.uuid(), face);
                }

                Place place = place(member);
                if (place != null) {
                    out.add(new PartySource.Member(member.uuid(), member.name(), place.feet(), place.dimension()));
                }
            }

            return out;
        }

        /** While the party list is shown it says who and how far, unless "Party on the compass" keeps both. */
        @Override
        public boolean compassHeads() {
            return !PartyHud.shownNow() || PartyListOptions.compass();
        }

        /** Pings draw as {@link #marks()} (kind, sender colour, target) since beta 5; the old pulse is not used. */
        @Override
        public List<PartySource.Ping> pings() {
            return List.of();
        }

        @Override
        public List<PartySource.Mark> marks() {
            List<PartyPing> pings = Pings.visible();
            if (pings.isEmpty()) {
                return List.of();
            }

            Minecraft mc = Minecraft.getInstance();
            NetworkClient client = NetworkClient.get();
            float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            List<PartySource.Mark> out = new ArrayList<>(pings.size());
            for (PartyPing ping : pings) {
                ResourceKey<Level> dimension = dimension(ping.dimension());
                if (dimension == null) {
                    continue;
                }

                boolean mine = ping.local() || client.isMe(ping.from());
                Entity followed = PingAim.followed(mc, ping);
                Vec3 pos = followed != null ? followed.getPosition(partial) : new Vec3(ping.x(), ping.y(), ping.z());
                String who = Pings.nameOf(ping.from());
                String title = ping.kind() != PingKind.OMW ? PingText.title(ping)
                        : mine ? JelloText.t("orbit.ping.omw.you", "You are on the way")
                        : JelloText.t("orbit.ping.omw.them", "{0} is on the way", who);
                out.add(new PartySource.Mark(ping.id(), ping.from(), who, ping.kind(), title, pos, dimension,
                        PingColors.of(ping.from()), ping.at(), ping.expiresAt(), mine, ping.far(), followed != null));
            }

            return out;
        }
    }
}
