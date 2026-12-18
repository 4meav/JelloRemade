package com.mentalfrostbyte.jello.network;

import com.mentalfrostbyte.jello.cosmetics.Emote;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendProfile;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetModels.LaunchProfile;
import com.mentalfrostbyte.jello.network.NetModels.Loadout;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Message;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.Position;
import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.SharedFolder;
import com.mentalfrostbyte.jello.network.NetModels.SharedWaypoint;
import com.mentalfrostbyte.jello.network.NetModels.WaypointFolder;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.PingTarget;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetModels.UserRef;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.network.ui.PlayerTags;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@code -Djello.network.mock=true}: the Network as the design boards show it, with no service and nothing sent. For
 * screenshots and for working on the screens. {@link #scene} switches between the boards.
 */
public final class NetworkMock {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final UserRef NOVA = user("Nova_K");
    private static final UserRef MIRA = user("Mira_Fox");
    private static final UserRef KAITO = user("KaitoDev");
    private static final UserRef PIXEL = user("Pixelpine");
    private static final UserRef JUNO = user("Juno_Ray");
    private static final UserRef BRAMBLE = user("Bramble");
    private static final UserRef TESSA = user("TessaWave");
    private static final UserRef COBALT = user("Cobalt9");
    private static final UserRef LUMEN = user("Lumen_Ash");
    private static final UserRef QUILL = user("Quill_7");
    private static final UserRef ALT = user("AltBuilder");
    private static final ServerRef PINEGROVE = new ServerRef("play.pinegrove.example", "Pinegrove SMP");
    private static final ServerRef BLUECOVE = new ServerRef("mc.bluecove.example", "Bluecove Survival");
    private static final ServerRef SKYFALL = new ServerRef("skyfall.example", "Skyfall Creative");

    private static final List<RemotePlayer> PUPPETS = new ArrayList<>();
    private static boolean waving;
    private static long wavedAt;

    private NetworkMock() {
    }

    private static UserRef user(String name) {
        // Version 3 ids: nothing asks Mojang about them.
        return new UserRef(UUID.nameUUIDFromBytes(("jello-mock:" + name).getBytes()), name);
    }

    static void install() {
        NetworkClient client = NetworkClient.get();
        client.mock = true;
        Avatars.useOnlyPlaceholders();
        preset(NOVA, 0xC99A74, 0x4A3222, 0x3B5BDB, 0);
        preset(MIRA, 0xF0CFA8, 0xB5532A, 0x2E7D4F, 1);
        preset(KAITO, 0xE0B48A, 0x1F1F24, 0x5A3A22, 0);
        preset(PIXEL, 0xC99A74, 0x2F6F8F, 0x3B5BDB, 2);
        preset(JUNO, 0xA56F4B, 0xD9A441, 0x2E7D4F, 1);
        preset(BRAMBLE, 0x8D5A3B, 0xC93D5A, 0x5A3A22, 0);
        preset(TESSA, 0xF0CFA8, 0x7A4FB3, 0x3B5BDB, 1);
        preset(COBALT, 0x6F4430, 0xC9C9D1, 0x5D6372, 2);
        preset(LUMEN, 0xBFE3E6, 0x8C7A3C, 0x2E7D4F, 0);
        preset(QUILL, 0x2F5E8F, 0x173252, 0x5D6372, 1);
        preset(ALT, 0xC99A74, 0x4A3222, 0x3B5BDB, 0);

        client.status = NetworkClient.Status.ONLINE;
        client.latency = 34;
        client.me = NOVA;
        client.selfPlace = "Pinegrove SMP · Overworld";
        client.choices = new NetworkConfig.Account(true, false, true, true, true, true);
        client.readOrbitServer();
        long now = System.currentTimeMillis();
        long october = LocalDate.of(2026, 10, 3).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        friend(client, MIRA, october, new Presence(State.IN_GAME, "multiplayer", PINEGROVE, OVERWORLD, 4, now));
        friend(client, KAITO, october, new Presence(State.IN_GAME, "multiplayer", BLUECOVE, NETHER, 12, now));
        friend(client, PIXEL, october, new Presence(State.IN_GAME, "multiplayer", PINEGROVE, OVERWORLD, 4, now));
        friend(client, JUNO, october, new Presence(State.ONLINE, "launcher", null, "", 0, now));
        friend(client, BRAMBLE, october, new Presence(State.ONLINE, "menu", null, "", 0, now));
        friend(client, TESSA, october, new Presence(State.OFFLINE, "", null, "", 0, now - 3 * 3_600_000L));
        friend(client, COBALT, october, new Presence(State.OFFLINE, "", null, "", 0, now - 26 * 3_600_000L));
        client.publishFriendNames();

        client.threads.put(MIRA.uuid(), new ArrayList<>(List.of(
                new Message(1, MIRA.uuid(), NOVA.uuid(), "come check out the new wings", now - 180_000),
                new Message(2, NOVA.uuid(), MIRA.uuid(), "on my way, two minutes", now - 120_000),
                new Message(3, MIRA.uuid(), NOVA.uuid(), "by the cherry hill", now - 60_000))));

        ClientTickEvents.END_CLIENT_TICK.register(NetworkMock::tick);
    }

    private static void preset(UserRef user, int skin, int hair, int eye, int style) {
        Avatars.preset(user.uuid(), 0xFF000000 | skin, 0xFF000000 | hair, 0xFF000000 | eye, style);
        // The in-world and minimap heads show the same faces.
    }

    private static void friend(NetworkClient client, UserRef user, long since, Presence presence) {
        client.friends.put(user.uuid(), new Friend(user.uuid(), user.name(), since, presence, 0));
    }

    /** "friends", "profile", "party", "atlas" (the party with its shared pins and a ping), "partyclose" (party members beside the player), "thirdperson" or "wardrobe". */
    public static void scene(String name) {
        NetworkClient client = NetworkClient.get();
        Minecraft mc = Minecraft.getInstance();
        if (!client.mock) {
            return;
        }

        clear(client, mc);
        switch (name) {
            case "friends" -> {
                // Pixelpine stands 42 blocks away, so the list can say so.
                Spot spot = spot(mc, 42.0, 30.0);
                if (spot != null) {
                    client.positions.put(PIXEL.uuid(), position(OVERWORLD, spot.x, spot.y, spot.z));
                }
            }
            case "profile" -> profile(client);
            case "party" -> party(client, mc);
            // The party list boards: MainJ6/J5 (five), Rows (all eight, every kind of row), Empty (just you).
            case "partylist" -> partyList(client, mc, false);
            case "partyrows" -> partyList(client, mc, true);
            // Expanded's other rows: not shared, offline, on another server (five members, so not Compact by itself).
            case "partyrest" -> {
                partyList(client, mc, true);
                client.party = new Party("mock", MIRA.uuid(), client.party.members().stream()
                        .filter(m -> !m.uuid().equals(ALT.uuid()) && !m.uuid().equals(KAITO.uuid()) && !m.uuid().equals(PIXEL.uuid()))
                        .toList(), new LaunchProfile("Default", "26.3", "jello"), PINEGROVE);
            }
            case "partyone" -> client.party = new Party("mock", NOVA.uuid(), List.of(new Member(NOVA.uuid(), NOVA.name(), true, true)),
                    new LaunchProfile("Default", "26.3", "jello"), PINEGROVE);
            case "partyclose" -> {
                thirdPerson(client, mc);
                party(client, mc);
                Toasts.clear();
            }
            case "atlas" -> {
                party(client, mc);
                Toasts.clear();
                shared(client, mc);
            }
            case "thirdperson" -> thirdPerson(client, mc);
            // The Spotlight's shots of B11b: the service gone, and never joined.
            case "down" -> client.status = NetworkClient.Status.OFFLINE;
            case "signedout" -> client.choices = NetworkConfig.Account.NOT_JOINED;
            // Orbit's main-menu button, one scene per state on the "Button states" board, and the hub's Home.
            case "notjoined" -> {
                client.choices = NetworkConfig.Account.NOT_JOINED;
                client.status = NetworkClient.Status.OFF;
            }
            case "signingin" -> client.status = NetworkClient.Status.CONNECTING;
            case "offline" -> client.status = NetworkClient.Status.OFFLINE;
            case "signedin" -> {
            }
            case "unread" -> unread(client);
            case "invite" -> {
                unread(client);
                client.invites.add(new Invite("mock-mira", MIRA, System.currentTimeMillis() + 120_000,
                        new LaunchProfile("Default", "26.3", "jello"), PINEGROVE));
            }
            case "nomicrosoft" -> {
                client.choices = NetworkConfig.Account.NOT_JOINED;
                client.status = NetworkClient.Status.OFF;
                client.mockNoAccount = true;
            }
            case "hub" -> {
                unread(client);
                client.invites.add(new Invite("mock-mira", MIRA, System.currentTimeMillis() + 120_000,
                        new LaunchProfile("Default", "26.3", "jello"), PINEGROVE));
                long now = System.currentTimeMillis();
                client.incoming.add(new NetModels.FriendRequest("mock-lumen", LUMEN, NOVA, now - 25 * 60_000L));
                client.incoming.add(new NetModels.FriendRequest("mock-quill", QUILL, NOVA, now - 3 * 3_600_000L));
            }
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ Orbit pings (b5-orbit)

    /**
     * The ping boards' scenes ({@code net pings <scene>}), with the party list's five: demo (the Atlas board's four live
     * pings), near, far, walls (behind blocks and past the render distance), stack, edge, feed (the feed with a Nether
     * Help and the status line), local (no party: only you) and solo (the party of one, for the settings card).
     */
    public static void pings(String scene) {
        NetworkClient client = NetworkClient.get();
        Minecraft mc = Minecraft.getInstance();
        if (!client.mock || mc.player == null || mc.level == null) {
            return;
        }

        clear(client, mc);
        if (scene.equals("local") || scene.equals("solo")) {
            client.party = new Party("mock", NOVA.uuid(), List.of(new Member(NOVA.uuid(), NOVA.name(), true, true)),
                    new LaunchProfile("Default", "26.3", "jello"), PINEGROVE);
        } else {
            partyList(client, mc, false);
        }

        long now = System.currentTimeMillis();
        switch (scene) {
            case "demo" -> {
                PartyPing go = ping(client, mc, MIRA, PingKind.GO, 120.0, 25.0, 0.0, null, now - 4_000L);
                ping(client, mc, ALT, PingKind.DANGER, 38.0, -20.0, 0.0, PingTarget.entity("minecraft:zombie", -1), now - 3_000L);
                ping(client, mc, NOVA, PingKind.LOOT, 6.0, 12.0, 0.0, PingTarget.block("minecraft:chest"), now - 6_000L);
                client.pings.put(new PartyPing(UUID.randomUUID(), KAITO.uuid(), PingKind.HELP, NETHER, 12.5, 70.0, -40.5,
                        server(), PingTarget.self(), false, now - 3_000L, PingKind.HELP.lifetimeMillis(), false), now);
                if (go != null) {
                    client.pings.put(new PartyPing(UUID.randomUUID(), PIXEL.uuid(), PingKind.OMW, OVERWORLD, go.x(), go.y(),
                            go.z(), server(), PingTarget.joining(go.id()), false, now - 1_000L,
                            go.expiresAt() - now + 1_000L, false), now);
                }
            }
            case "near" -> {
                ping(client, mc, ALT, PingKind.LOOK, 12.0, 6.0, 0.0, PingTarget.block("minecraft:oak_log"), now - 1_000L);
                ping(client, mc, MIRA, PingKind.DANGER, 21.0, -16.0, 0.0, PingTarget.entity("minecraft:zombie", -1),
                        now - 2_000L);
                ping(client, mc, NOVA, PingKind.GO, 17.0, 22.0, 0.0, null, now - 500L);
            }
            case "far" -> {
                ping(client, mc, MIRA, PingKind.GO, 60.0, -9.0, 0.0, null, now - 1_000L);
                ping(client, mc, ALT, PingKind.LOOT, 140.0, 5.0, 0.0, PingTarget.block("minecraft:diamond_ore"), now - 2_000L);
                ping(client, mc, PIXEL, PingKind.LOOK, 230.0, 14.0, 0.0, null, now - 3_000L);
            }
            case "walls" -> {
                ping(client, mc, ALT, PingKind.DANGER, 28.0, -4.0, -9.0, PingTarget.entity("minecraft:creeper", -1),
                        now - 1_000L);
                PartyPing far = ping(client, mc, MIRA, PingKind.GO, 700.0, 10.0, 0.0, null, now - 2_000L);
                if (far != null) {
                    client.pings.put(new PartyPing(far.id(), far.from(), far.kind(), far.dimension(), far.x(), far.y(), far.z(),
                            far.server(), null, true, far.at(), far.showMillis(), false), now);
                }
            }
            case "stack" -> {
                // close enough to the crosshair that the stack's list opens (board 03: within 160 px)
                ping(client, mc, MIRA, PingKind.GO, 62.0, 1.0, 0.0, null, now - 3_000L);
                ping(client, mc, ALT, PingKind.DANGER, 64.0, 1.8, 0.0, PingTarget.entity("minecraft:skeleton", -1),
                        now - 2_000L);
                ping(client, mc, PIXEL, PingKind.LOOT, 60.0, 2.6, 0.0, PingTarget.block("minecraft:chest"), now - 1_000L);
                ping(client, mc, MIRA, PingKind.LOOK, 40.0, -18.0, 0.0, null, now - 4_000L);
            }
            case "edge" -> {
                ping(client, mc, ALT, PingKind.DANGER, 40.0, 115.0, 0.0, PingTarget.entity("minecraft:zombie", -1),
                        now - 1_000L);
                ping(client, mc, MIRA, PingKind.HELP, 60.0, -100.0, 0.0, PingTarget.self(), now - 2_000L);
                ping(client, mc, PIXEL, PingKind.GO, 90.0, 180.0, 0.0, null, now - 3_000L);
                ping(client, mc, MIRA, PingKind.LOOT, 70.0, 60.0, 0.0, PingTarget.block("minecraft:barrel"), now - 4_000L);
            }
            case "feed" -> {
                ping(client, mc, PIXEL, PingKind.LOOK, 64.0, -30.0, 0.0, null, now - 5_000L);
                client.pings.put(new PartyPing(UUID.randomUUID(), KAITO.uuid(), PingKind.HELP, NETHER, 12.5, 70.0, -40.5,
                        server(), PingTarget.self(), false, now - 3_500L, PingKind.HELP.lifetimeMillis(), false), now);
                ping(client, mc, ALT, PingKind.DANGER, 38.0, -20.0, 0.0, PingTarget.entity("minecraft:zombie", -1),
                        now - 2_000L);
                ping(client, mc, MIRA, PingKind.GO, 120.0, 25.0, 0.0, null, now - 500L);
                com.mentalfrostbyte.jello.network.ping.Pings.say(com.mentalfrostbyte.jello.network.ping.PingRules
                        .sentStatus(com.mentalfrostbyte.jello.network.ping.PingRules.Route.PARTY, 4),
                        com.mentalfrostbyte.jello.network.ping.Pings.Tone.SENT);
            }
            case "local" -> {
                ping(client, mc, NOVA, PingKind.LOOT, 9.0, -8.0, 0.0, PingTarget.block("minecraft:chest"), now - 1_000L);
                ping(client, mc, NOVA, PingKind.GO, 46.0, 14.0, 0.0, null, now - 500L);
                com.mentalfrostbyte.jello.network.ping.Pings.say(com.mentalfrostbyte.jello.network.ping.PingRules
                        .sentStatus(com.mentalfrostbyte.jello.network.ping.PingRules.Route.SOLO, 0),
                        com.mentalfrostbyte.jello.network.ping.Pings.Tone.ONLY_YOU);
            }
            default -> {
            }
        }
    }

    /** A ping {@code distance} blocks away, {@code bearing} degrees right of the view, {@code dy} off the ground. */
    private static @Nullable PartyPing ping(NetworkClient client, Minecraft mc, UserRef from, PingKind kind, double distance,
                                            double bearing, double dy, @Nullable PingTarget target, long at) {
        Spot spot = spot(mc, distance, bearing);
        if (spot == null || mc.level == null) {
            return null;
        }
        double ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(spot.x), (int) Math.floor(spot.z));
        boolean mine = from == NOVA;
        PartyPing ping = new PartyPing(UUID.randomUUID(), from.uuid(), kind, OVERWORLD, Math.floor(spot.x) + 0.5, ground + dy,
                Math.floor(spot.z) + 0.5, server(), target, false, at, kind.lifetimeMillis(), mine && client.party != null
                && client.party.members().size() < 2);
        client.pings.put(ping, System.currentTimeMillis());
        return ping;
    }

    private static String server() {
        ServerRef here = NetworkClient.currentServer();
        return here == null ? "" : here.address();
    }

    /** The friend the profile board is about. */
    public static UUID profileFriend() {
        return MIRA.uuid();
    }

    /** Three unread: one from Mira, two from KaitoDev, and the threads the hub's Messages card shows. */
    private static void unread(NetworkClient client) {
        long now = System.currentTimeMillis();
        client.friends.computeIfPresent(MIRA.uuid(), (id, friend) -> friend.withUnread(1));
        client.friends.computeIfPresent(KAITO.uuid(), (id, friend) -> friend.withUnread(2));
        client.threads.put(MIRA.uuid(), new ArrayList<>(List.of(
                new Message(1, MIRA.uuid(), NOVA.uuid(), "come check out the new wings", now - 180_000))));
        client.threads.put(KAITO.uuid(), new ArrayList<>(List.of(
                new Message(4, KAITO.uuid(), NOVA.uuid(), "gg, same time tomorrow?", now - 600_000))));
        client.threads.put(JUNO.uuid(), new ArrayList<>(List.of(
                new Message(5, NOVA.uuid(), JUNO.uuid(), "sent you the seed", now - 3_600_000))));
        client.threads.put(BRAMBLE.uuid(), new ArrayList<>(List.of(
                new Message(6, BRAMBLE.uuid(), NOVA.uuid(), "around later?", now - 7_200_000))));
    }

    private static void clear(NetworkClient client, Minecraft mc) {
        Toasts.clear();
        client.mockNoAccount = false;
        client.invites.clear();
        client.incoming.clear();
        client.friends.replaceAll((id, friend) -> friend.withUnread(0));
        client.status = NetworkClient.Status.ONLINE;
        client.choices = new NetworkConfig.Account(true, false, true, true, true, true);
        client.party = null;
        client.positions.clear();
        client.folders.clear();
        client.pings.clearAll();
        client.loadouts.clear();
        client.emotes.clear();
        waving = false;
        PlayerTags.forceCard(null);
        for (RemotePlayer puppet : PUPPETS) {
            puppet.discard();
        }

        PUPPETS.clear();
    }

    private static void profile(NetworkClient client) {
        Loadout loadout = new Loadout(null, "dragon", "top_hat", null, null);
        client.loadouts.put(MIRA.uuid(), loadout);
        Friend mira = client.friends.get(MIRA.uuid());
        long yesterday = System.currentTimeMillis() - 24 * 3_600_000L;
        client.profiles.put(MIRA.uuid(), new FriendProfile(mira, 5, List.of(KAITO, PIXEL, JUNO, BRAMBLE),
                List.of(new SharedFolder("pinegrove", "Pinegrove crew", 4)), yesterday, PINEGROVE, loadout));
    }

    private static void party(NetworkClient client, Minecraft mc) {
        // As the board: the three others, with Mira leading.
        client.party = new Party("mock", MIRA.uuid(), List.of(new Member(MIRA.uuid(), MIRA.name(), true, true),
                new Member(KAITO.uuid(), KAITO.name(), true, true), new Member(PIXEL.uuid(), PIXEL.name(), false, true)),
                new LaunchProfile("Default", "26.3", "jello"), PINEGROVE);
        Spot mira = spot(mc, 42.0, 13.0);
        Spot pixel = spot(mc, 310.0, -128.0);
        Spot base = spot(mc, 65.0, 20.0);
        if (mira != null && pixel != null && base != null) {
            client.positions.put(MIRA.uuid(), position(OVERWORLD, mira.x, mira.y + 2.9, mira.z));
            client.positions.put(PIXEL.uuid(), position(OVERWORLD, pixel.x, pixel.y, pixel.z));
            client.positions.put(KAITO.uuid(), position(NETHER, 0.0, 70.0, 0.0));
            // The newest card goes on top: post them from the bottom up.
            Toasts.waypoint(new SharedWaypoint("mock-base", MIRA, "Cherry hill base", "", OVERWORLD, (int) base.x,
                    (int) base.y, (int) base.z, 0x3D99F6, "pinegrove", "pin"));
            Toasts.partyInvite(new Invite("mock-2", KAITO, System.currentTimeMillis() + 30_000,
                    new LaunchProfile("Default", "26.3", "jello"), BLUECOVE));
            Toasts.friendOnline(new Friend(JUNO.uuid(), JUNO.name(), 0,
                    new Presence(State.IN_GAME, "multiplayer", SKYFALL, OVERWORLD, 9, System.currentTimeMillis()), 0));
        }
    }

    /**
     * The party list boards: Mira (leader, 24 m off screen to the left), AltBuilder (32 m ahead, in view), Pixelpine (310 m,
     * away for 6 minutes) and KaitoDev (in the Nether); with {@code all}, also Juno_Ray (position not shared), Bramble
     * (offline) and TessaWave (on Pinegrove SMP), in the Rows board's order.
     */
    private static void partyList(NetworkClient client, Minecraft mc, boolean all) {
        List<Member> members = new ArrayList<>(List.of(new Member(NOVA.uuid(), NOVA.name(), true, true),
                new Member(MIRA.uuid(), MIRA.name(), true, true), new Member(ALT.uuid(), ALT.name(), true, true)));
        if (all) {
            members.add(new Member(KAITO.uuid(), KAITO.name(), true, true));
            members.add(new Member(PIXEL.uuid(), PIXEL.name(), true, true));
            members.add(new Member(JUNO.uuid(), JUNO.name(), true, true));
            members.add(new Member(BRAMBLE.uuid(), BRAMBLE.name(), true, false));
            members.add(new Member(TESSA.uuid(), TESSA.name(), true, true));
        } else {
            members.add(new Member(PIXEL.uuid(), PIXEL.name(), true, true));
            members.add(new Member(KAITO.uuid(), KAITO.name(), true, true));
        }

        client.party = new Party("mock", MIRA.uuid(), members, new LaunchProfile("Default", "26.3", "jello"), PINEGROVE);
        Spot mira = spot(mc, 24.0, -62.0);
        Spot alt = spot(mc, 32.0, 9.0);
        Spot pixel = spot(mc, 310.0, -128.0);
        if (mira != null && alt != null && pixel != null) {
            client.positions.put(MIRA.uuid(), position(OVERWORLD, mira.x, mira.y, mira.z));
            client.positions.put(ALT.uuid(), position(OVERWORLD, alt.x, alt.y, alt.z));
            Position still = position(OVERWORLD, pixel.x, pixel.y, pixel.z);
            client.positions.put(PIXEL.uuid(), new Position(still.dimension(), still.x(), still.y(), still.z(), still.server(),
                    System.currentTimeMillis() - 6 * 60_000L - 20_000L));
            client.positions.put(KAITO.uuid(), position(NETHER, 0.0, 70.0, 0.0));
            if (all) {
                client.positions.put(TESSA.uuid(), new Position(OVERWORLD, 0.0, 70.0, 0.0, PINEGROVE.address(),
                        System.currentTimeMillis()));
            }
        }
    }

    /** The Atlas board's "Pinegrove crew" folder, and Mira pinging a spot. */
    private static void shared(NetworkClient client, Minecraft mc) {
        List<SharedWaypoint> pins = new ArrayList<>();
        pin(mc, pins, "Cherry hill base", MIRA, 65.0, 20.0, 0x3D99F6);
        pin(mc, pins, "Iron cave", NOVA, 90.0, -55.0, 0xD9A21B);
        pin(mc, pins, "Spawn village", PIXEL, 120.0, 140.0, 0x1FA463);
        pin(mc, pins, "Fishing dock", MIRA, 75.0, 95.0, 0x14998A);
        client.folders.add(new WaypointFolder("pinegrove", "Pinegrove crew", "mock", pins));
        Spot ping = spot(mc, 30.0, -14.0);
        if (ping != null) {
            long now = System.currentTimeMillis();
            client.pings.put(new PartyPing(UUID.randomUUID(), MIRA.uuid(), PingKind.GO, OVERWORLD, ping.x, ping.y, ping.z, "",
                    null, false, now, PingKind.GO.lifetimeMillis(), false), now);
        }
    }

    private static void pin(Minecraft mc, List<SharedWaypoint> into, String name, UserRef owner, double distance,
                            double bearing, int color) {
        Spot spot = spot(mc, distance, bearing);
        if (spot != null) {
            into.add(new SharedWaypoint("mock-" + name, owner, name, "", OVERWORLD, (int) Math.floor(spot.x),
                    (int) spot.y, (int) Math.floor(spot.z), color, "pinegrove", "pin"));
        }
    }

    private static void thirdPerson(NetworkClient client, Minecraft mc) {
        client.loadouts.put(MIRA.uuid(), new Loadout("sunset", "dragon", null, null, null));
        client.loadouts.put(KAITO.uuid(), new Loadout(null, null, null, null, null));
        // Mira ahead and to the right with their back to the camera, KaitoDev further off, facing it.
        puppet(mc, MIRA, 2.9, 2.1, 0.0F);
        puppet(mc, KAITO, 6.0, -2.25, 180.0F);
        waving = true;
        wave(client);
        PlayerTags.forceCard(MIRA.uuid());
        mc.gui.hud.getChat().addClientSystemMessage(Component.literal("<Mira_Fox> come check out the new wings"));
        mc.gui.hud.getChat().addClientSystemMessage(Component.literal("<KaitoDev> o/ waving at you"));
    }

    private static void wave(NetworkClient client) {
        wavedAt = System.currentTimeMillis();
        client.emotes.put(KAITO.uuid(), new NetworkClient.RemoteEmote(Emote.WAVE, wavedAt - 900));
    }

    private static void tick(Minecraft mc) {
        if (waving && System.currentTimeMillis() - wavedAt > 1500) {
            wave(NetworkClient.get());
        }
    }

    private record Spot(double x, double y, double z) {
    }

    /** The point {@code distance} blocks away, {@code bearing} degrees right of where the player looks, on the ground. */
    private static @Nullable Spot spot(Minecraft mc, double distance, double bearing) {
        if (mc.player == null || mc.level == null) {
            return null;
        }

        double yaw = Math.toRadians(mc.player.getYRot() + bearing);
        double x = mc.player.getX() - Math.sin(yaw) * distance;
        double z = mc.player.getZ() + Math.cos(yaw) * distance;
        return new Spot(x, mc.player.getY(), z);
    }

    private static Position position(String dimension, double x, double y, double z) {
        // In the world the shot pretends is a server (-Djello.network.world, net server), positions are shared there.
        ServerRef here = NetworkClient.currentServer();
        return new Position(dimension, x, y, z, here == null ? "" : here.address(), System.currentTimeMillis());
    }

    /** A client-side player {@code ahead} blocks in front and {@code right} to the side, facing turned by {@code turn}. */
    public static void puppet(Minecraft mc, UserRef user, double ahead, double right, float turn) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        float facing = mc.player.getYRot();
        double yaw = Math.toRadians(facing);
        double x = mc.player.getX() - Math.sin(yaw) * ahead - Math.cos(yaw) * right;
        double z = mc.player.getZ() + Math.cos(yaw) * ahead - Math.sin(yaw) * right;
        double y = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        RemotePlayer puppet = new RemotePlayer(mc.level, new GameProfile(user.uuid(), user.name())) {
            // a real player's cape and outer skin layers are on; a client-made one has them all off
            @Override
            public boolean isModelPartShown(PlayerModelPart part) {
                return true;
            }
        };
        puppet.setId(-7300 - PUPPETS.size());
        float body = facing + turn;
        puppet.snapTo(x, y, z, body, 0.0F);
        puppet.setYHeadRot(body);
        puppet.yHeadRotO = body;
        puppet.setYBodyRot(body);
        puppet.yBodyRotO = body;
        mc.level.addEntity(puppet);
        PUPPETS.add(puppet);
    }
}
