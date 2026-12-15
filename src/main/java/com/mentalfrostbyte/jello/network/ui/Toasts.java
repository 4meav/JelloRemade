package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetModels.Friend;
import com.mentalfrostbyte.jello.network.NetModels.FriendRequest;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetModels.Presence;
import com.mentalfrostbyte.jello.network.NetModels.SharedWaypoint;
import com.mentalfrostbyte.jello.network.NetModels.UserRef;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Network's cards in the top right corner: a friend coming online, a party invite, a shared waypoint, a message or a
 * friend request. The HUD draws them; their buttons work while any screen is open (chat, or the J friends list).
 * Client thread only.
 */
public final class Toasts {
    private static final float WIDTH = 352.0F;
    private static final float GAP = 12.0F;
    private static final int MOST = 3;

    private enum Type {
        FRIEND_ONLINE, INVITE, WAYPOINT, MESSAGE, REQUEST, NOTICE
    }

    private static final class Toast {
        final Type type;
        final Object data;
        final long created = System.currentTimeMillis();
        final long expires;

        Toast(Type type, Object data, long duration) {
            this.type = type;
            this.data = data;
            this.expires = this.created + duration;
        }

        float height() {
            return switch (this.type) {
                case FRIEND_ONLINE, MESSAGE -> 76.0F;
                case INVITE, WAYPOINT, REQUEST -> 124.0F;
                case NOTICE -> 44.0F;
            };
        }
    }

    private static final List<Toast> TOASTS = new ArrayList<>();
    /** Where the stack was last drawn, so that clicks on it are not passed on. */
    private static float left;
    private static float top;
    private static float right;
    private static float bottom;

    private Toasts() {
    }

    public static void friendOnline(Friend friend) {
        add(new Toast(Type.FRIEND_ONLINE, friend, 7_000));
    }

    public static void partyInvite(Invite invite) {
        long left = invite.expiresAt() - System.currentTimeMillis();
        add(new Toast(Type.INVITE, invite, Math.min(30_000, Math.max(5_000, left))));
    }

    public static void waypoint(SharedWaypoint waypoint) {
        add(new Toast(Type.WAYPOINT, waypoint, 15_000));
    }

    public static void message(UserRef from, String text) {
        TOASTS.removeIf(toast -> toast.type == Type.MESSAGE && ((Object[]) toast.data)[0].equals(from));
        add(new Toast(Type.MESSAGE, new Object[]{from, text}, 6_000));
    }

    public static void friendRequest(FriendRequest request) {
        add(new Toast(Type.REQUEST, request, 15_000));
    }

    public static void notice(String text) {
        TOASTS.removeIf(toast -> toast.type == Type.NOTICE);
        add(new Toast(Type.NOTICE, text, 4_000));
    }

    public static void clear() {
        TOASTS.clear();
    }

    /** True when the point is on a card. */
    static boolean covers(float x, float y) {
        return !isEmpty() && x >= left && x < right && y >= top && y < bottom;
    }

    private static void add(Toast toast) {
        TOASTS.add(toast);
        while (TOASTS.size() > MOST) {
            TOASTS.remove(0);
        }
    }

    public static boolean isEmpty() {
        long now = System.currentTimeMillis();
        TOASTS.removeIf(toast -> now > toast.expires);
        return TOASTS.isEmpty();
    }

    /** Draws the stack with its right edge at {@code right}; buttons react only when {@code ui} has input. */
    public static void draw(NetStyle.Ui ui, float right, float top) {
        if (isEmpty()) {
            return;
        }

        Toasts.right = right;
        Toasts.left = right - WIDTH;
        Toasts.top = top;
        float y = top;
        Toast used = null;
        for (Toast toast : List.copyOf(TOASTS)) {
            Ui6Canvas c = ui.c();
            float in = ui.anim().value01(toast, 2, 1.0F, Ui6Tokens.spring("quick"));
            c.push();
            c.opacity(in);
            float x = right - WIDTH + (1.0F - in) * 40.0F;
            if (draw(ui, toast, x, y)) {
                used = toast;
            }

            c.pop();
            y += toast.height() + GAP;
        }

        bottom = y - GAP;
        if (used != null) {
            TOASTS.remove(used);
        }
    }

    /** True when the toast was acted on and should go. */
    private static boolean draw(NetStyle.Ui ui, Toast toast, float x, float y) {
        Ui6Canvas c = ui.c();
        float h = toast.height();
        if (toast.type == Type.NOTICE) {
            c.glass(x, y, WIDTH, h, NetStyle.toastRadius(), NetStyle.darkGlass());
            NetStyle.badge(c, x + 14.0F, y + 12.0F, 20.0F);
            String text = NetStyle.medium().fit((String) toast.data, 13.0F, WIDTH - 58.0F);
            NetStyle.line(c, NetStyle.medium(), text, x + 44.0F, y + h / 2.0F, 13.0F, NetStyle.onDark());
            return false;
        }

        c.glass(x, y, WIDTH, h, NetStyle.toastRadius(), NetStyle.darkGlass());
        NetworkClient client = NetworkClient.get();
        return switch (toast.type) {
            case FRIEND_ONLINE -> friendCard(ui, client, (Friend) toast.data, x, y);
            case MESSAGE -> messageCard(ui, (Object[]) toast.data, x, y);
            case INVITE -> inviteCard(ui, client, toast, (Invite) toast.data, x, y);
            case REQUEST -> requestCard(ui, client, (FriendRequest) toast.data, x, y);
            case WAYPOINT -> waypointCard(ui, (SharedWaypoint) toast.data, x, y);
            case NOTICE -> false;
        };
    }

    /** The avatar with its dot, the small caps header, the title and one detail line. */
    private static void heading(NetStyle.Ui ui, @Nullable UUID face, float x, float top, NetIcons icon, String header,
                                String title, String detail, float textWidth) {
        Ui6Canvas c = ui.c();
        if (face != null) {
            Avatars.draw(c, face, x + 14.0F, top + 4.0F, 44.0F);
            NetStyle.statusDot(c, x + 14.0F + 40.0F, top + 4.0F + 40.0F, 13.0F,
                    com.mentalfrostbyte.jello.network.NetModels.State.IN_GAME, NetStyle.darkTint(0.95F));
        }

        float tx = x + 70.0F;
        icon.draw(c, tx, top + 1.0F, 12.0F, NetStyle.onDark(0.78F));
        NetStyle.line(c, NetStyle.medium(), header, tx + 18.0F, top + 7.0F, 11.0F, NetStyle.onDark(0.78F));
        NetStyle.line(c, NetStyle.medium(), NetStyle.medium().fit(title, 15.0F, textWidth), tx, top + 25.0F, 15.0F,
                NetStyle.onDark());
        NetStyle.line(c, NetStyle.body(), NetStyle.body().fit(detail, 13.0F, textWidth), tx, top + 44.0F, 13.0F,
                NetStyle.onDark(0.82F));
    }

    private static boolean friendCard(NetStyle.Ui ui, NetworkClient client, Friend friend, float x, float y) {
        Presence presence = friend.presence();
        boolean joinable = presence.server() != null && !presence.server().address().isEmpty();
        heading(ui, friend.uuid(), x, y + 12.0F, NetIcons.USERS, "FRIEND ONLINE", friend.name() + " is online",
                Describe.activity(presence), joinable ? 190.0F : 266.0F);
        if (joinable && NetStyle.pill(ui, "toast.join." + friend.uuid(), x + WIDTH - 14.0F - 66.0F, y + 21.0F, 66.0F,
                34.0F, "Join", 14.0F, NetStyle.Kind.PRIMARY, null)) {
            client.connect(presence.server());
            return true;
        }

        return false;
    }

    private static boolean messageCard(NetStyle.Ui ui, Object[] data, float x, float y) {
        UserRef from = (UserRef) data[0];
        heading(ui, from.uuid(), x, y + 12.0F, NetIcons.CHAT, "MESSAGE", from.name(), (String) data[1], 184.0F);
        if (NetStyle.pill(ui, "toast.reply." + from.uuid(), x + WIDTH - 14.0F - 72.0F, y + 21.0F, 72.0F, 34.0F, "Reply",
                14.0F, NetStyle.Kind.PRIMARY, null)) {
            Minecraft.getInstance().gui.setScreen(FriendsScreen.openThread(from.uuid()));
            return true;
        }

        return false;
    }

    private static float twoButtons(float width) {
        return (width - 28.0F - 8.0F) / 2.0F;
    }

    private static boolean inviteCard(NetStyle.Ui ui, NetworkClient client, Toast toast, Invite invite, float x, float y) {
        String server = invite.server() == null ? "No server yet" : invite.server().name();
        String profile = invite.profile() == null ? "" : " · " + invite.profile().name() + " profile";
        heading(ui, invite.from().uuid(), x, y + 12.0F, NetIcons.USERS, "PARTY INVITE",
                invite.from().name() + " invited you", server + profile, 266.0F);
        float button = twoButtons(WIDTH);
        float left = 1.0F - (System.currentTimeMillis() - toast.created) / (float) (toast.expires - toast.created);
        ui.c().rect(x, y + toast.height() - 3.0F, WIDTH * Math.clamp(left, 0.0F, 1.0F), 3.0F, NetStyle.accent());
        if (NetStyle.pill(ui, "toast.accept." + invite.partyId(), x + 14.0F, y + 78.0F, button, 34.0F, "Accept", 14.0F,
                NetStyle.Kind.PRIMARY, null)) {
            client.acceptInvite(invite);
            return true;
        }

        if (NetStyle.pill(ui, "toast.decline." + invite.partyId(), x + 22.0F + button, y + 78.0F, button, 34.0F,
                "Decline", 14.0F, NetStyle.Kind.GLASS, null)) {
            client.declineInvite(invite);
            return true;
        }

        return false;
    }

    private static boolean requestCard(NetStyle.Ui ui, NetworkClient client, FriendRequest request, float x, float y) {
        UUID from = request.from().uuid();
        heading(ui, from, x, y + 12.0F, NetIcons.USER_PLUS, "FRIEND REQUEST", request.from().name(),
                "Wants to be your friend", 266.0F);
        float button = twoButtons(WIDTH);
        if (NetStyle.pill(ui, "toast.friend." + request.id(), x + 14.0F, y + 78.0F, button, 34.0F, "Accept", 14.0F,
                NetStyle.Kind.PRIMARY, null)) {
            client.acceptRequest(request);
            return true;
        }

        if (NetStyle.pill(ui, "toast.nofriend." + request.id(), x + 22.0F + button, y + 78.0F, button, 34.0F,
                "Decline", 14.0F, NetStyle.Kind.GLASS, null)) {
            client.declineRequest(request);
            return true;
        }

        return false;
    }

    private static boolean waypointCard(NetStyle.Ui ui, SharedWaypoint waypoint, float x, float y) {
        Ui6Canvas c = ui.c();
        c.roundRect(x + 14.0F, y + 16.0F, 44.0F, 44.0F, NetStyle.avatarRadius(44.0F), NetStyle.primary());
        NetIcons.PIN.draw(c, x + 25.0F, y + 27.0F, 22.0F, NetStyle.onDark());
        heading(ui, null, x, y + 12.0F, NetIcons.PIN, "WAYPOINT SHARED", waypoint.name(),
                "From " + waypoint.owner().name() + distance(waypoint), 266.0F);
        float button = twoButtons(WIDTH);
        if (NetStyle.pill(ui, "toast.atlas." + waypoint.id(), x + 14.0F, y + 78.0F, button, 34.0F, "Show on Atlas", 14.0F,
                NetStyle.Kind.PRIMARY, null)) {
            keep(waypoint);
            UxScreens.openByName(UxScreens.MAPS);
            return true;
        }

        if (NetStyle.pill(ui, "toast.goto." + waypoint.id(), x + 22.0F + button, y + 78.0F, button, 34.0F, "Goto", 14.0F,
                NetStyle.Kind.GLASS, null)) {
            Waypoint kept = keep(waypoint);
            if (kept != null && PathingService.get().isAvailable()) {
                PathingService.get().goTo(kept.pos(), kept.dim(), GotoOptions.defaults(kept.name()));
            } else {
                notice("Goto is not available here.");
            }

            return true;
        }

        return false;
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

    /** Adds the shared waypoint to this world's list (the same id, so it is only added once). */
    private static @Nullable Waypoint keep(SharedWaypoint shared) {
        Identifier dimension = Identifier.tryParse(shared.dimension());
        if (dimension == null || Minecraft.getInstance().level == null) {
            return null;
        }

        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
        UUID id = UUID.nameUUIDFromBytes(("jello-network:" + shared.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Waypoint waypoint = new Waypoint(id, shared.name(), new BlockPos(shared.x(), shared.y(), shared.z()), true, key,
                0xFF000000 | shared.color(), WaypointIcons.PIN, Waypoint.Type.MANUAL, true);
        WaypointStore.current().add(waypoint);
        return waypoint;
    }
}
