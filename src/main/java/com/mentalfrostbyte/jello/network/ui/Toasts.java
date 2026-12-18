package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.network.LegitServers;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendRequest;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetModels.ServerRef;
import com.mentalfrostbyte.jello.network.NetModels.SharedWaypoint;
import com.mentalfrostbyte.jello.network.NetModels.UserRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.network.ping.PingColors;
import com.mentalfrostbyte.jello.network.ping.PingKind;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.atlas.hud.gfx.PingBadge;
import com.mentalfrostbyte.jello.hud.party.PingFeed;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * What the Network says in the kit's toast queue: a friend coming online, a party invite, a shared waypoint, a message or
 * a friend request. The buttons work while a UI 6 screen is open (the J friends list, say); in the game each card names
 * the key. Client thread only.
 */
public final class Toasts {
    /** The last card of each subject, so that a newer one replaces it and leaving the Network takes them all down. */
    private static final Map<String, Ui6Toast> LIVE = new HashMap<>();

    private Toasts() {
    }

    public static void friendOnline(Friend friend) {
        ServerRef server = friend.presence().server();
        Ui6Toast toast = new Ui6Toast(friend.name() + " is online")
                .kicker("FRIEND ONLINE")
                .body(Describe.activity(friend.presence()))
                .art(face(friend.uuid()))
                .seconds(7.0F);
        if (server != null && !server.address().isEmpty()) {
            hint(toast, "to join");
            toast.action("Join", true, () -> NetworkClient.get().connect(server));
        }

        show("online:" + friend.uuid(), toast);
    }

    public static void partyInvite(Invite invite) {
        String server = invite.server() == null ? "No server yet" : invite.server().name();
        String profile = invite.profile() == null ? "" : " · " + invite.profile().name() + " profile";
        long left = invite.expiresAt() - System.currentTimeMillis();
        Ui6Toast toast = new Ui6Toast(invite.from().name() + " invited you")
                .kicker("PARTY INVITE")
                .body(server + profile)
                .art(face(invite.from().uuid()))
                .seconds(Math.min(30.0F, Math.max(5.0F, left / 1000.0F)))
                .action("Accept", true, () -> NetworkClient.get().acceptInvite(invite))
                .action("Decline", false, () -> NetworkClient.get().declineInvite(invite));
        hint(toast, "to answer");
        show("invite:" + invite.partyId(), toast);
    }

    public static void waypoint(SharedWaypoint waypoint) {
        Ui6Toast toast = new Ui6Toast(waypoint.name())
                .kicker("WAYPOINT SHARED")
                .body("From " + waypoint.owner().name() + distance(waypoint))
                .art(Toasts::pin)
                .seconds(15.0F)
                .action("Show on Atlas", true, () -> {
                    keep(waypoint);
                    UxScreens.openByName(UxScreens.MAPS);
                })
                .action("Goto", false, () -> go(waypoint));
        hint(toast, "to use it");
        show("waypoint:" + waypoint.id(), toast);
    }

    public static void message(UserRef from, String text) {
        Ui6Toast toast = new Ui6Toast(from.name())
                .kicker("MESSAGE")
                .body(text)
                .art(face(from.uuid()))
                .seconds(6.0F)
                .action("Reply", true, () -> Minecraft.getInstance().gui.setScreen(FriendsScreen.openThread(from.uuid())));
        hint(toast, "to reply");
        show("message:" + from.uuid(), toast);
    }

    public static void friendRequest(FriendRequest request) {
        Ui6Toast toast = new Ui6Toast(request.from().name())
                .kicker("FRIEND REQUEST")
                .body("Wants to be your friend")
                .art(face(request.from().uuid()))
                .seconds(15.0F)
                .action("Accept", true, () -> NetworkClient.get().acceptRequest(request))
                .action("Decline", false, () -> NetworkClient.get().declineRequest(request));
        hint(toast, "to answer");
        show("request:" + request.id(), toast);
    }

    /**
     * Jello Legit, once per server not decided yet while in a party (board LegitAsk): "Share party positions here?". Allow
     * turns the server's switch on; Not now turns it off and is remembered. A card that times out asks again next time.
     */
    public static void askPositions(String address) {
        Ui6Toast toast = new Ui6Toast("Share party positions here?")
                .kicker("JELLO LEGIT")
                .body("Off in Jello Legit until you allow it. Only your party sees them, on this server.")
                .art(Toasts::pin)
                .seconds(20.0F)
                .action("Allow on this server", true, () -> {
                    LegitServers.set(address, true, LegitServers.How.SWITCH);
                    notice("Party positions are on for " + LegitServers.host(address) + ".");
                })
                .action("Not now", false, () -> LegitServers.set(address, false, LegitServers.How.NOT_NOW));
        hint(toast, "to answer");
        show("legit:" + LegitServers.host(address), toast);
    }

    /**
     * Jello Legit, the first time on a server with rules on file (again only when the file changes): which of your modules
     * are off here, or how many its rules don't cover, or that it publishes no mod list or was not checked. A server that
     * may judge the whole client says so too.
     */
    public static void serverRules(ServerRules.Server server, List<String> off, int unclear, boolean noList) {
        String title;
        String body;
        if (server.unchecked()) {
            title = server.name() + "'s rules were not checked";
            body = "Jello has not read its rules on client mods, so nothing is turned off. Play at your own risk.";
        } else if (!off.isEmpty()) {
            title = (off.size() == 1 ? off.get(0) + " is" : off.size() + " mods are") + " off until you leave";
            // Two lines at most: the first three names, then a count (the ClickGUI shows them all).
            String names = off.size() > 4 ? String.join(", ", off.subList(0, 3)) + " and " + (off.size() - 3) + " more"
                    : off.size() == 1 ? off.get(0) : String.join(", ", off.subList(0, off.size() - 1)) + " and " + off.get(off.size() - 1);
            body = server.name() + "'s rules don't allow " + names + ".";
        } else if (noList) {
            title = server.name() + " publishes no mod list";
            body = "Only a ban on unfair advantages. Your mods stay on, at your own risk.";
        } else if (unclear > 0) {
            title = unclear == 1 ? "1 mod not covered by its rules" : unclear + " mods not covered by its rules";
            body = server.name() + "'s rules don't mention them. They stay on, marked in the ClickGUI.";
        } else {
            title = "Your mods are allowed on " + server.name();
            body = "Its rules allow every module you have on.";
        }
        Ui6Toast toast = new Ui6Toast(title)
                .kicker("JELLO LEGIT · " + server.hosts().get(0).toUpperCase(Locale.ROOT))
                .body(body)
                .icon(off.isEmpty() ? Ui6Icon.BELL : Ui6Icon.LOCK)
                .seconds(server.wholeClient() != null || !off.isEmpty() ? 12.0F : 8.0F);
        if (!server.sources().isEmpty()) {
            String url = server.sources().get(0).url();
            toast.action("Rules page", false, () -> Blaze3D.openUri(URI.create(url)));
        }
        toast.action("OK", true, () -> { });
        show("rules:" + server.id(), toast);
        if (server.wholeClient() != null) {
            // Its own card: the server may judge the whole jar, not only the modules that are on.
            show("rules-whole:" + server.id(), new Ui6Toast(server.name() + " may judge the whole client")
                    .kicker("JELLO LEGIT · " + server.hosts().get(0).toUpperCase(Locale.ROOT))
                    .body(server.wholeClient())
                    .icon(Ui6Icon.FLAG)
                    .seconds(12.0F)
                    .action("OK", true, () -> { }));
        }
    }

    /**
     * Jello Legit with ViaFabricPlus loaded, joining a server whose rules ban it ({@code ViaJoinWarning}): the join waits for
     * this card. "Join anyway" connects; "Cancel", or letting it time out, does nothing.
     */
    public static void viaBanned(ServerRules.Server server, String host, Runnable joinAnyway) {
        show("via-banned:" + server.id(), new Ui6Toast(server.name() + " bans " + ViaCompat.modName())
                .kicker("JELLO LEGIT · " + (server.hosts().isEmpty() ? host : server.hosts().get(0)).toUpperCase(Locale.ROOT))
                .body("Its rules ban multi-version mods. Turn it off for this profile in the launcher.")
                .icon(Ui6Icon.FLAG)
                .seconds(20.0F)
                .action("Join anyway", false, joinAnyway)
                .action("Cancel", true, () -> { }));
    }

    public static void notice(String text) {
        show("notice", new Ui6Toast("Orbit")
                .body(text)
                .art((ui, rect) -> NetStyle.orbitTile(ui.canvas(), rect.x(), rect.y(), rect.w()))
                .seconds(4.0F));
    }

    /**
     * A party member's ping the world cannot show: in another dimension or on another server, while the ping feed is off.
     */
    public static void ping(NetModels.PartyPing ping, String name) {
        PingKind kind = ping.kind();
        String title = switch (kind) {
            case HELP -> JelloText.t("orbit.ping.toast.help", "{0} needs help", name);
            case DANGER -> JelloText.t("orbit.ping.toast.danger", "{0} sees danger", name);
            case OMW -> JelloText.t("orbit.ping.toast.omw", "{0} is on the way", name);
            default -> JelloText.t("orbit.ping.toast.kind", "{0} pinged: {1}", name, kind.label());
        };
        Ui6Toast toast = new Ui6Toast(title)
                .body(PingFeed.where(ping))
                .art((ui, rect) -> PingBadge.draw(ui.canvas(), rect.x() + rect.w() / 2.0F, rect.y() + rect.h() / 2.0F,
                        rect.w() * 0.5F, kind, PingColors.of(ping.from()), 1.0F))
                .seconds(6.0F);
        String key = Pings.keyLabel();
        if (kind != PingKind.OMW && !key.isEmpty() && !(Minecraft.getInstance().gui.screen() instanceof Ui6Screen)) {
            toast.hint(JelloText.t("orbit.ping.toast.hint", "Hold {0} › On my way", key));
        }
        show("ping:" + ping.from(), toast);
    }

    /** Takes down the "Share party positions here?" card once the server is decided elsewhere. */
    public static void closeAsk(String address) {
        Ui6Toast toast = LIVE.remove("legit:" + LegitServers.host(address));
        if (toast != null) {
            Ui6Toasts.dismiss(toast);
        }
    }

    public static void clear() {
        LIVE.values().forEach(Ui6Toasts::dismiss);
        LIVE.clear();
    }

    private static void show(String subject, Ui6Toast toast) {
        Ui6Toast old = LIVE.put(subject, toast);
        if (old != null) {
            Ui6Toasts.dismiss(old);
        }

        // The corner 5.1 showed its notifications in.
        Ui6Toasts.show(toast.atBottom());
    }

    /** Without a screen there is no pointer for the buttons, so the card says which key opens one. */
    private static void hint(Ui6Toast toast, String what) {
        if (!(Minecraft.getInstance().gui.screen() instanceof Ui6Screen)) {
            toast.hint("Press " + NetworkEntry.friendsKeyLabel() + " " + what);
        }
    }

    /** The player's face with the "in game" dot. */
    private static BiConsumer<Ui6Context, Ui6Rect> face(UUID uuid) {
        return (ui, rect) -> {
            Ui6Canvas c = ui.canvas();
            float size = rect.w();
            Avatars.draw(c, uuid, rect.x(), rect.y(), size, NetStyle.avatarRadius(size), -1);
            NetStyle.statusDot(c, rect.x() + size * 0.91F, rect.y() + size * 0.91F, size * 0.28F, NetModels.State.IN_GAME,
                    NetStyle.darkTint(0.95F));
        };
    }

    private static void pin(Ui6Context ui, Ui6Rect rect) {
        float size = rect.w();
        ui.canvas().roundRect(rect.x(), rect.y(), size, size, NetStyle.avatarRadius(size), NetStyle.primary());
        NetIcons.PIN.draw(ui.canvas(), rect.x() + size * 0.25F, rect.y() + size * 0.25F, size * 0.5F, NetStyle.onDark());
    }

    private static String distance(SharedWaypoint waypoint) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null
                || !mc.level.dimension().identifier().toString().equals(waypoint.dimension())) {
            return "";
        }

        double dx = waypoint.x() - mc.player.getX();
        double dz = waypoint.z() - mc.player.getZ();
        return " · " + Describe.distance(Math.sqrt(dx * dx + dz * dz)) + " away";
    }

    private static void go(SharedWaypoint shared) {
        Waypoint kept = keep(shared);
        if (kept != null && PathingService.get().isAvailable()) {
            PathingService.get().goTo(kept.pos(), kept.dim(), GotoOptions.defaults(kept.name()));
        } else {
            notice("Goto is not available here.");
        }
    }

    /** Adds the shared waypoint to this world's list (the same id, so it is only added once). */
    private static @Nullable Waypoint keep(SharedWaypoint shared) {
        Identifier dimension = Identifier.tryParse(shared.dimension());
        if (dimension == null || Minecraft.getInstance().level == null) {
            return null;
        }

        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
        UUID id = UUID.nameUUIDFromBytes(("jello-network:" + shared.id()).getBytes(StandardCharsets.UTF_8));
        Waypoint waypoint = new Waypoint(id, shared.name(), new BlockPos(shared.x(), shared.y(), shared.z()), true, key,
                0xFF000000 | shared.color(), WaypointIcons.PIN, Waypoint.Type.MANUAL, true);
        WaypointStore.current().add(waypoint);
        return waypoint;
    }
}
