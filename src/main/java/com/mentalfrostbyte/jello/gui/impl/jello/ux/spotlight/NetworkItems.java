package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.Member;
import com.mentalfrostbyte.jello.network.NetModels.Party;
import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.State;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.Describe;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import com.mentalfrostbyte.jello.network.ui.ProfileScreen;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Orbit (Jello Network): friends with their presence, and party actions. Reads only what {@link NetworkClient} already holds.
 * Signed out, only a "Join Orbit" result answers friend and party words; with the service unreachable the
 * cached friends are faded and their buttons are off.
 */
final class NetworkItems {
    private static final int FRIENDS_BLUE = 0xFF3B99FD;

    private NetworkItems() {
    }

    /** Adds the people and party results; the lower-cased names of the friends added are returned. */
    static Set<String> add(List<PaletteItem> items) {
        Set<String> names = new HashSet<>();
        if (!NetworkEntry.active()) {
            return names;
        }

        NetworkClient net = NetworkClient.get();
        if (!net.joined()) {
            items.add(joinRow());
            return names;
        }

        boolean down = net.status() != NetworkClient.Status.ONLINE;
        for (Friend friend : net.friends()) {
            names.add(friend.name().toLowerCase(Locale.ROOT));
            items.add(person(net, friend, down));
        }

        if (!down) {
            party(items, net);
        }

        return names;
    }

    private static PaletteItem joinRow() {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.PERSON, "network:join", JelloText.t("spotlight.network.join", "Join Orbit to find friends"),
                JelloText.t("spotlight.network.joinDetail", "Not joined · Return opens Orbit's Join step"), UxIcons.FRIEND);
        item.art = new PaletteItem.Art.Tile(FRIENDS_BLUE, UxIcons.FRIEND);
        item.alt = "friend friends party invite message people join network";
        item.english("Join Orbit to find friends");
        item.run = host -> {
            host.closeQuietly();
            Minecraft.getInstance().gui.setScreen(new OrbitHubScreen(OrbitHubScreen.Page.HOME, null));
        };
        return item;
    }

    private static PaletteItem person(NetworkClient net, Friend friend, boolean down) {
        Presence presence = friend.presence();
        State state = presence.state();
        ServerRef server = presence.server();
        boolean joinable = state == State.IN_GAME && server != null && !server.address().isEmpty()
                && !(W2Services.inWorld() && net.sameWorld(server.address()));
        String subtitle = down ? JelloText.t("spotlight.network.lastKnown", "Last known  ·  Orbit unreachable") : Describe.place(presence);
        PaletteItem item = new PaletteItem(PaletteItem.Kind.PERSON, "friend:" + friend.name(), friend.name(), subtitle,
                UxIcons.FRIEND);
        PaletteItem.Dot dot = state == State.OFFLINE ? PaletteItem.Dot.OFFLINE
                : state == State.IN_GAME && server != null ? PaletteItem.Dot.PLAYING : PaletteItem.Dot.ONLINE;
        item.art = new PaletteItem.Art.Face(friend.uuid(), dot);
        item.alt = "friend " + (server == null ? "" : server.name() + " " + server.address());
        item.dimmed = down;
        item.boost = !down && server != null && W2Services.inWorld() && net.sameWorld(server.address()) ? 40 : 0;

        if (joinable) {
            item.buttons.add(new PaletteItem.Button(JelloText.t("spotlight.network.join.button", "Join"), true, !down, host -> join(host, net, server)));
        }

        if (state != State.OFFLINE) {
            item.buttons.add(new PaletteItem.Button(JelloText.t("spotlight.network.message", "Message"), false, !down, host -> message(host, friend)));
        }

        if (down) {
            item.run = host -> StatusPill.post(UxIcons.ALERT, JelloText.t("spotlight.network.unreachable", "Orbit is unreachable"), JelloText.t("spotlight.network.unreachableDetail", "Join and Message are off"));
        } else {
            item.run = joinable ? host -> join(host, net, server) : host -> message(host, friend);
            item.second = host -> message(host, friend);
            if (joinable) {
                item.more.add(new PaletteItem.Action(JelloText.t("spotlight.network.join.button", "Join"), UxIcons.GO, server.name(), item.run));
            }

            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.network.message", "Message"), UxIcons.RETURN, joinable ? JelloText.t("spotlight.key.shiftReturn", "Shift+Return") : JelloText.t("spotlight.key.return", "Return"), item.second));
            if (state != State.OFFLINE && !inParty(net, friend)) {
                item.more.add(new PaletteItem.Action(JelloText.t("spotlight.network.invite", "Invite to party"), UxIcons.PLUS, host -> invite(host, net, friend)));
            }

            item.more.add(new PaletteItem.Action(JelloText.t("spotlight.network.viewProfile", "View profile"), UxIcons.INFO, host -> {
                host.closeQuietly();
                Minecraft.getInstance().gui.setScreen(new ProfileScreen(friend.uuid(), null));
            }));
        }

        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    private static void party(List<PaletteItem> items, NetworkClient net) {
        Party party = net.party();
        String size = party == null ? "" : JelloText.t("spotlight.party.size", "{0} of 8", party.members().size());
        String header = party == null ? JelloText.t("spotlight.party.header", "PARTY") : JelloText.t("spotlight.party.headerCount", "PARTY  ·  {0} OF 8", party.members().size());

        if (party != null && W2Services.inWorld() && net.positionAllowedHere()) {
            PaletteItem ping = partyItem("party:ping", JelloText.t("spotlight.party.ping", "Ping here"), JelloText.t("spotlight.party.detail", "Party  ·  {0}", size), UxIcons.WAYPOINT, header);
            ping.alt = "party ping mark";
            ping.english("Ping here");
            ping.suggested = true;
            ping.run = host -> {
                host.closeQuietly();
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.level != null) {
                    boolean sent = net.ping(mc.player.blockPosition(), mc.level.dimension().identifier().toString()) != null;
                    StatusPill.post(sent ? UxIcons.WAYPOINT : UxIcons.ALERT, sent ? JelloText.t("spotlight.party.pinged", "Pinged for the party") : JelloText.t("spotlight.party.pingNotSent", "Ping not sent"),
                            sent ? null : JelloText.t("spotlight.party.tryAgain", "Wait a moment and try again"));
                }
            };
            items.add(ping);
        }

        List<Friend> free = new ArrayList<>();
        for (Friend friend : net.friends()) {
            if (friend.presence().state() != State.OFFLINE && !inParty(net, friend)) {
                free.add(friend);
            }
        }

        String with = companions(net, party);
        for (Friend friend : free) {
            PaletteItem invite = partyItem("party:invite:" + friend.name(), JelloText.t("spotlight.party.inviteFriend", "Invite {0} to party", friend.name()),
                    with.isEmpty() ? JelloText.t("spotlight.party.starts", "Starts a party") : with, UxIcons.PLUS, header);
            invite.alt = "party invite " + friend.name();
            invite.english("Invite " + friend.name() + " to party");
            invite.boost = party == null ? 0 : 40;
            invite.run = host -> invite(host, net, friend);
            items.add(invite);
        }

        if (!free.isEmpty()) {
            PaletteItem pick = partyItem("party:invite", JelloText.t("spotlight.party.invitePick", "Invite to party…"), JelloText.t("spotlight.party.pickDetail", "Party  ·  pick a friend"), UxIcons.PLUS, header);
            pick.alt = "party invite friend";
            pick.english("Invite to party…");
            pick.suggested = true;
            pick.run = host -> host.setQuery("invite ");
            items.add(pick);
        }

        if (party != null) {
            PaletteItem leave = partyItem("party:leave", JelloText.t("spotlight.party.leave", "Leave party"), JelloText.t("spotlight.party.leaveDetail", "{0}  ·  asks first", size), UxIcons.CROSS, header);
            leave.alt = "party leave quit";
            leave.english("Leave party");
            leave.confirm = () -> JelloText.t("spotlight.party.leaveConfirm", "Press Return again to leave the party");
            leave.run = host -> {
                host.closeQuietly();
                net.leaveParty();
            };
            items.add(leave);
        }
    }

    private static PaletteItem partyItem(String key, String title, String subtitle, UxIcons icon, String header) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.PARTY, key, title, subtitle, icon);
        item.header = header;
        item.more.add(PaletteIndex.pin(item));
        return item;
    }

    /** "KaitoDev and Pixelpine are in it", or "" with nobody else in the party. */
    private static String companions(NetworkClient net, Party party) {
        if (party == null) {
            return "";
        }

        List<String> names = new ArrayList<>();
        for (Member member : party.members()) {
            if (!net.isMe(member.uuid())) {
                names.add(member.name());
            }
        }

        if (names.isEmpty()) {
            return "";
        }

        String last = names.remove(names.size() - 1);
        return names.isEmpty() ? JelloText.t("spotlight.party.isInIt", "{0} is in it", last) : JelloText.t("spotlight.party.areInIt", "{0} and {1} are in it", String.join(", ", names), last);
    }

    private static boolean inParty(NetworkClient net, Friend friend) {
        Party party = net.party();
        return party != null && party.member(friend.uuid()) != null;
    }

    private static void join(SpotlightHost host, NetworkClient net, ServerRef server) {
        host.closeQuietly();
        net.connect(server);
    }

    private static void message(SpotlightHost host, Friend friend) {
        host.closeQuietly();
        Minecraft.getInstance().gui.setScreen(FriendsScreen.openThread(friend.uuid()));
    }

    private static void invite(SpotlightHost host, NetworkClient net, Friend friend) {
        host.closeQuietly();
        net.invite(friend);
        StatusPill.post(UxIcons.FRIEND, JelloText.t("spotlight.party.invited", "Invited to the party"), friend.name());
    }
}
