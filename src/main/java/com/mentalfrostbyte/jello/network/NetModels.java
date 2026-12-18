package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingTarget;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.mentalfrostbyte.jello.network.NetJson.bool;
import static com.mentalfrostbyte.jello.network.NetJson.list;
import static com.mentalfrostbyte.jello.network.NetJson.num;
import static com.mentalfrostbyte.jello.network.NetJson.obj;
import static com.mentalfrostbyte.jello.network.NetJson.str;
import static com.mentalfrostbyte.jello.network.NetJson.uuid;

/** The service's objects, as {@code network/PROTOCOL.md} defines them. Times are Unix milliseconds. */
public final class NetModels {
    private NetModels() {
    }

    public record UserRef(UUID uuid, String name) {
        static @Nullable UserRef read(@Nullable JsonObject o) {
            UUID id = NetJson.uuid(o, "uuid");
            return id == null ? null : new UserRef(id, str(o, "name", "?"));
        }
    }

    public record ServerRef(String address, String name) {
        static @Nullable ServerRef read(@Nullable JsonObject o) {
            String address = str(o, "address");
            String name = str(o, "name", "");
            if (address == null && name.isEmpty()) {
                return null;
            }

            return new ServerRef(address == null ? "" : address, name.isEmpty() ? address : name);
        }

        public JsonObject json() {
            return NetJson.of("address", this.address.isEmpty() ? null : this.address, "name", this.name);
        }
    }

    public enum State {
        OFFLINE, ONLINE, IN_GAME
    }

    /** What a friend is doing. {@code activity} is launcher, menu, singleplayer or multiplayer, or empty. */
    public record Presence(State state, String activity, @Nullable ServerRef server, String dimension, int players,
                           long lastSeenAt) {
        public static final Presence OFFLINE = new Presence(State.OFFLINE, "", null, "", 0, 0);

        static Presence read(@Nullable JsonObject o) {
            if (o == null) {
                return OFFLINE;
            }

            State state = switch (str(o, "state", "offline")) {
                case "in_game" -> State.IN_GAME;
                case "online" -> State.ONLINE;
                default -> State.OFFLINE;
            };
            return new Presence(state, str(o, "activity", ""), ServerRef.read(obj(o, "server")), str(o, "dimension", ""),
                    (int) num(o, "players", 0), num(o, "last_seen_at", 0));
        }
    }

    public record Friend(UUID uuid, String name, long since, Presence presence, int unread) {
        static @Nullable Friend read(@Nullable JsonObject o) {
            UUID id = NetJson.uuid(o, "uuid");
            return id == null ? null
                    : new Friend(id, str(o, "name", "?"), num(o, "since", 0), Presence.read(obj(o, "presence")),
                    (int) num(o, "unread", 0));
        }

        public Friend with(Presence newPresence) {
            return new Friend(this.uuid, this.name, this.since, newPresence, this.unread);
        }

        public Friend withUnread(int newUnread) {
            return new Friend(this.uuid, this.name, this.since, this.presence, newUnread);
        }
    }

    public record FriendRequest(String id, UserRef from, UserRef to, long createdAt) {
        static @Nullable FriendRequest read(@Nullable JsonObject o) {
            String id = str(o, "id");
            UserRef from = UserRef.read(obj(o, "from"));
            UserRef to = UserRef.read(obj(o, "to"));
            return id == null || from == null || to == null ? null : new FriendRequest(id, from, to, num(o, "created_at", 0));
        }
    }

    /** A cosmetics loadout: the ids of {@code jello/cosmetics}' own lists; a null slot wears nothing. */
    public record Loadout(@Nullable String cape, @Nullable String wings, @Nullable String hat, @Nullable String halo,
                          @Nullable String pet) {
        public static final Loadout NONE = new Loadout(null, null, null, null, null);

        static @Nullable Loadout read(@Nullable JsonObject o) {
            return o == null ? null
                    : new Loadout(str(o, "cape"), str(o, "wings"), str(o, "hat"), str(o, "halo"), str(o, "pet"));
        }

        public boolean isEmpty() {
            return this.cape == null && this.wings == null && this.hat == null && this.halo == null && this.pet == null;
        }
    }

    public record SharedFolder(String id, String name, int waypointCount) {
        static @Nullable SharedFolder read(JsonObject o) {
            String id = str(o, "id");
            return id == null ? null : new SharedFolder(id, str(o, "name", "?"), (int) num(o, "waypoint_count", 0));
        }
    }

    /** The profile card. */
    public record FriendProfile(Friend friend, int mutualCount, List<UserRef> mutual, List<SharedFolder> folders,
                                long lastTogetherAt, @Nullable ServerRef lastTogetherServer, @Nullable Loadout loadout) {
        static @Nullable FriendProfile read(JsonObject o) {
            Friend friend = Friend.read(obj(o, "friend"));
            if (friend == null) {
                return null;
            }

            JsonObject last = obj(o, "last_together");
            return new FriendProfile(friend, (int) num(o, "mutual_count", 0), list(o, "mutual", UserRef::read),
                    list(o, "shared_folders", SharedFolder::read), num(last, "at", 0), ServerRef.read(obj(last, "server")),
                    Loadout.read(obj(o, "loadout")));
        }
    }

    public record Member(UUID uuid, String name, boolean ready, boolean online) {
        static @Nullable Member read(JsonObject o) {
            UUID id = NetJson.uuid(o, "uuid");
            return id == null ? null : new Member(id, str(o, "name", "?"), bool(o, "ready", false), bool(o, "online", true));
        }
    }

    public record LaunchProfile(String name, String version, String client) {
        static @Nullable LaunchProfile read(@Nullable JsonObject o) {
            return o == null ? null
                    : new LaunchProfile(str(o, "name", "Default"), str(o, "version", ""), str(o, "client", "jello"));
        }

        public JsonObject json() {
            return NetJson.of("name", this.name, "version", this.version, "client", this.client);
        }
    }

    public record Party(String id, @Nullable UUID leader, List<Member> members, @Nullable LaunchProfile profile,
                        @Nullable ServerRef server) {
        static @Nullable Party read(@Nullable JsonObject o) {
            String id = str(o, "id");
            return id == null ? null
                    : new Party(id, NetJson.uuid(o, "leader"), list(o, "members", Member::read),
                    LaunchProfile.read(obj(o, "profile")), ServerRef.read(obj(o, "server")));
        }

        public @Nullable Member member(UUID uuid) {
            for (Member member : this.members) {
                if (member.uuid().equals(uuid)) {
                    return member;
                }
            }

            return null;
        }
    }

    public record Invite(String partyId, UserRef from, long expiresAt, @Nullable LaunchProfile profile,
                         @Nullable ServerRef server) {
        static @Nullable Invite read(@Nullable JsonObject o) {
            String party = str(o, "party_id");
            UserRef from = UserRef.read(obj(o, "from"));
            return party == null || from == null ? null
                    : new Invite(party, from, num(o, "expires_at", 0), LaunchProfile.read(obj(o, "profile")),
                    ServerRef.read(obj(o, "server")));
        }
    }

    public record Message(long id, UUID from, UUID to, String text, long createdAt) {
        static @Nullable Message read(@Nullable JsonObject o) {
            UUID from = NetJson.uuid(o, "from");
            UUID to = NetJson.uuid(o, "to");
            return from == null || to == null ? null
                    : new Message(num(o, "id", 0), from, to, str(o, "text", ""), num(o, "created_at", 0));
        }
    }

    /** A party member's live position. */
    public record Position(String dimension, double x, double y, double z, String server, long at) {
        static Position read(JsonObject o) {
            return new Position(str(o, "dim", ""), NetJson.real(o, "x", 0), NetJson.real(o, "y", 0),
                    NetJson.real(o, "z", 0), str(o, "server", ""), num(o, "at", System.currentTimeMillis()));
        }
    }

    public record SharedWaypoint(String id, UserRef owner, String name, String server, String dimension, int x, int y,
                                 int z, int color, String folder, String icon) {
        static @Nullable SharedWaypoint read(@Nullable JsonObject o) {
            String id = str(o, "id");
            UserRef owner = UserRef.read(obj(o, "owner"));
            return id == null || owner == null ? null
                    : new SharedWaypoint(id, owner, str(o, "name", "Waypoint"), str(o, "server", ""), str(o, "dim", ""),
                    (int) num(o, "x", 0), (int) num(o, "y", 64), (int) num(o, "z", 0), (int) num(o, "color", 0x3D99F6),
                    str(o, "folder_id", ""), str(o, "icon", "pin"));
        }
    }

    /** A folder of shared waypoints; {@code partyId} is the party it is linked to, or empty. */
    public record WaypointFolder(String id, String name, String partyId, List<SharedWaypoint> waypoints) {
        static @Nullable WaypointFolder read(@Nullable JsonObject o) {
            String id = str(o, "id");
            return id == null ? null : new WaypointFolder(id, str(o, "name", "Folder"), str(o, "party_id", ""),
                    NetJson.list(o, "waypoints", SharedWaypoint::read));
        }

        WaypointFolder with(SharedWaypoint added) {
            List<SharedWaypoint> next = new ArrayList<>(this.waypoints);
            next.removeIf(old -> old.id().equals(added.id()));
            next.add(added);
            return new WaypointFolder(this.id, this.name, this.partyId, next);
        }

        WaypointFolder without(String waypointId) {
            return new WaypointFolder(this.id, this.name, this.partyId,
                    this.waypoints.stream().filter(old -> !old.id().equals(waypointId)).toList());
        }
    }

    /**
     * A ping: a party member's, or one of the player's own. {@code at} is when it got here by this PC's clock and it
     * shows for {@code showMillis} from then, so other PCs' clocks do not matter. A {@code local} ping never left this
     * PC (no party, Orbit offline, or pings off on this server).
     */
    public record PartyPing(UUID id, UUID from, PingKind kind, String dimension, double x, double y, double z,
                            String server, @Nullable PingTarget target, boolean far, long at, long showMillis,
                            boolean local) {
        /** How long a ping shows that came without a lifetime (an older server). */
        public static final long SHOW_MILLIS = 10_000;
        /** A ping fades out over its last second. */
        public static final long FADE_MILLIS = 1_000;

        public long expiresAt() {
            return this.at + this.showMillis;
        }

        public boolean alive(long now) {
            return now < this.expiresAt();
        }

        /** 1 while showing, down to 0 over its last second. */
        public float fade(long now) {
            long left = this.expiresAt() - now;
            return left <= 0 ? 0.0F : Math.min(1.0F, left / (float) FADE_MILLIS);
        }

        /** The ping an On my way joins, or null. */
        public @Nullable UUID joins() {
            return this.kind == PingKind.OMW && this.target != null ? this.target.ping() : null;
        }

        public PartyPing at(double x, double y, double z) {
            return new PartyPing(this.id, this.from, this.kind, this.dimension, x, y, z, this.server, this.target, this.far,
                    this.at, this.showMillis, this.local);
        }

        public PartyPing lasting(long at, long showMillis) {
            return new PartyPing(this.id, this.from, this.kind, this.dimension, this.x, this.y, this.z, this.server,
                    this.target, this.far, at, showMillis, this.local);
        }
    }

    static List<String> strings(@Nullable JsonObject parent, String key) {
        List<String> out = new ArrayList<>();
        if (parent != null && parent.get(key) instanceof JsonArray array) {
            array.forEach(item -> out.add(item.getAsString()));
        }

        return out;
    }
}
