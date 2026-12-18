package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.cosmetics.CosmeticsClient;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheel;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.atlas.hud.PingStatus;
import com.mentalfrostbyte.jello.hud.party.PingFeed;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetModels.PartyPing;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.network.ping.PingRules.Route;
import com.mentalfrostbyte.jello.network.ui.PingWheelScreen;
import com.mentalfrostbyte.jello.network.ui.Toasts;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Orbit pings, "look and ping": the key (tap, hold for the wheel, tap twice for Danger), where a ping goes, the line
 * under the crosshair, and what a party member's ping sounds like. Client thread.
 */
public final class Pings {
    public static final KeyMapping KEY = new KeyMapping("key.sigma.orbit_ping", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_Z, EmoteWheel.CATEGORY);
    public static final long STATUS_MILLIS = 2_500L;

    /** How the line under the crosshair looks. */
    public enum Tone {
        SENT, ONLY_YOU, WARN
    }

    public record Status(String text, Tone tone, long at) {
    }

    private static final PingKey TIMING = new PingKey();
    /** What the crosshair was on as the key went down: turning while holding does not move the ping. */
    private static PingAim.@Nullable Aim pressed;
    private static @Nullable PartyPing pressedOn;
    /** The player's last new ping, for the second tap. */
    private static @Nullable UUID lastSent;
    private static @Nullable Status status;

    private Pings() {
    }

    public static void register() {
        KeyMappingHelper.registerKeyMapping(KEY);
        // after the party list, so the feed's place in the left column is under it
        PingFeed.register();
        PingStatus.register();
    }

    public static String keyLabel() {
        return KEY.isUnbound() ? "" : KEY.getTranslatedKeyMessage().getString();
    }

    /** Called at the end of every client tick. */
    public static void tick(Minecraft mc) {
        PingSounds.tick();
        boolean clicked = false;
        while (KEY.consumeClick()) {
            clicked = true;
        }

        if (mc.player == null || mc.level == null || !route().any() || mc.gui.screen() != null) {
            TIMING.cancel();
            return;
        }

        long now = System.currentTimeMillis();
        switch (TIMING.update(clicked, down(), now, PingOptions.wheel(), PingOptions.doubleTap())) {
            case PRESS -> {
                pressed = PingAim.aim(mc, atlasReach(), PingOptions.reach());
                pressedOn = PingAim.under(mc, NetworkClient.get().pings(), pressed);
            }
            case TAP -> tap(mc);
            case DOUBLE_TAP -> doubleTap(mc);
            case WHEEL -> {
                if (pressed != null) {
                    mc.gui.setScreen(new PingWheelScreen(pressed, pressedOn));
                }
            }
            case NONE -> {
            }
        }
    }

    /** The key's state from the keyboard itself (a held key sends no new event), or the mapping's for a mouse button. */
    private static boolean down() {
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(KEY);
        return bound.getType() == InputConstants.Type.KEYBOARD ? MovementKeys.isPhysicallyDown(KEY) : KEY.isDown();
    }

    /** Pings past the render distance land on the Atlas map: Jello only, Legit stops at what it can see. */
    private static boolean atlasReach() {
        return !NetworkClient.legit();
    }

    private static void tap(Minecraft mc) {
        PingAim.Aim aim = pressed;
        PartyPing on = pressedOn;
        if (aim == null) {
            return;
        }

        if (on != null) {
            onPing(mc, on);
            return;
        }

        PingKind kind = PingRules.smart(aim.aimed());
        if (kind == null) {
            say(JelloText.t("orbit.ping.status.nothing", "Nothing to ping there"), Tone.WARN);
            return;
        }

        send(mc, kind, aim, null);
    }

    /** A tap on a ping: the player's own is taken back; a member's gets (or loses) the player's On my way. */
    private static void onPing(Minecraft mc, PartyPing on) {
        NetworkClient client = NetworkClient.get();
        if (mine(on)) {
            client.removePing(on.id());
            lastSent = null;
            PingSounds.own();
            say(JelloText.t("orbit.ping.status.taken_back", "Ping taken back"), Tone.SENT);
            return;
        }

        PartyPing joined = on.joins() == null ? on : client.pingBook().get(on.joins());
        if (joined == null) {
            return;
        }

        PartyPing mineAlready = client.pingBook().onTheWay(joined.id(), me(mc), System.currentTimeMillis());
        if (mineAlready != null) {
            client.removePing(mineAlready.id());
            PingSounds.own();
            say(JelloText.t("orbit.ping.status.omw_back", "On my way taken back"), Tone.SENT);
            return;
        }

        omw(mc, joined);
    }

    /** The Atlas's On my way: as a tap on a party member's ping, never taking back the player's own. */
    public static void onMyWay(UUID id) {
        Minecraft mc = Minecraft.getInstance();
        PartyPing on = NetworkClient.get().pingBook().get(id);
        if (on != null && !mine(on) && mc.player != null && route().any()) {
            onPing(mc, on);
        }
    }

    /** The Atlas's Clear mine: takes back every ping of the player's. */
    public static void clearMine() {
        NetworkClient client = NetworkClient.get();
        for (PartyPing ping : client.pingBook().live(System.currentTimeMillis())) {
            if (mine(ping)) {
                client.removePing(ping.id());
            }
        }
        lastSent = null;
    }

    /** The second tap: the ping just sent becomes Danger (the same ping, so everyone's marker changes). */
    private static void doubleTap(Minecraft mc) {
        NetworkClient client = NetworkClient.get();
        PartyPing last = lastSent == null ? null : client.pingBook().get(lastSent);
        if (last == null || last.kind() == PingKind.DANGER || last.kind() == PingKind.OMW) {
            tap(mc);
            return;
        }

        long now = System.currentTimeMillis();
        PartyPing danger = new PartyPing(last.id(), last.from(), PingKind.DANGER, last.dimension(), last.x(), last.y(), last.z(),
                last.server(), last.target(), last.far(), now, PingKind.DANGER.lifetimeMillis(), last.local());
        put(danger, route());
    }

    /** Sends a ping of {@code kind} from what {@code aim} found (the wheel's slices come here too). */
    public static void send(Minecraft mc, PingKind kind, PingAim.Aim aim, @Nullable PartyPing on) {
        if (mc.player == null) {
            return;
        }

        if (kind == PingKind.OMW) {
            PartyPing joined = on != null && !mine(on) ? on
                    : NetworkClient.get().pingBook().newestFromOthers(me(mc), System.currentTimeMillis());
            if (joined == null) {
                say(JelloText.t("orbit.ping.status.omw_none", "No party ping to head to"), Tone.WARN);
                return;
            }
            omw(mc, joined);
            return;
        }

        Vec3 at = aim.at();
        PingTarget target = aim.target();
        boolean far = aim.far();
        if (kind == PingKind.HELP) {
            at = mc.player.position();
            target = PingTarget.self();
            far = false;
        } else if (aim.aimed() == PingRules.Aimed.NOTHING) {
            say(JelloText.t("orbit.ping.status.nothing", "Nothing to ping there"), Tone.WARN);
            return;
        }

        lastSent = place(mc, kind, at, target, far, aim.dimension());
    }

    private static void omw(Minecraft mc, PartyPing joined) {
        long now = System.currentTimeMillis();
        long left = joined.expiresAt() - now;
        if (left <= 0) {
            return;
        }
        Route route = route();
        PartyPing ping = new PartyPing(UUID.randomUUID(), me(mc), PingKind.OMW, joined.dimension(), joined.x(), joined.y(),
                joined.z(), server(), PingTarget.joining(joined.id()), joined.far(), now, left, !route.shared());
        put(ping, route);
    }

    /** Pings a block for the party, as the Atlas map and Spotlight do. Null when pings are off here or it was too soon. */
    public static @Nullable PartyPing placeAt(BlockPos pos, String dimension, PingKind kind) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        Vec3 at = Vec3.atBottomCenterOf(pos);
        boolean far = at.distanceTo(mc.player.position()) > mc.options.getEffectiveRenderDistance() * 16.0;
        UUID id = place(mc, kind, at, null, far, dimension);
        return id == null ? null : NetworkClient.get().pingBook().get(id);
    }

    private static @Nullable UUID place(Minecraft mc, PingKind kind, Vec3 at, @Nullable PingTarget target, boolean far,
                                        String dimension) {
        Route route = route();
        if (!route.any()) {
            if (route == Route.BANNED) {
                say(PingRules.sentStatus(route, 0), Tone.WARN);
            }
            return null;
        }

        PartyPing ping = new PartyPing(UUID.randomUUID(), me(mc), kind, dimension, at.x, at.y, at.z, server(), target, far,
                System.currentTimeMillis(), kind.lifetimeMillis(), !route.shared());
        return put(ping, route) ? ping.id() : null;
    }

    private static boolean put(PartyPing ping, Route route) {
        NetworkClient client = NetworkClient.get();
        if (!route.shared()) {
            client.keepPing(ping);
            PingSounds.own();
            say(PingRules.sentStatus(route, 0), Tone.ONLY_YOU);
            return true;
        }

        switch (client.sendPing(ping)) {
            case SLOW_DOWN -> {
                say(JelloText.t("orbit.ping.status.slow", "Slow down: a few pings at a time"), Tone.WARN);
                return false;
            }
            case LOCAL -> {
                PingSounds.own();
                say(PingRules.sentStatus(Route.OFFLINE, 0), Tone.ONLY_YOU);
                return true;
            }
            case PARTY -> {
                PingSounds.own();
                say(PingRules.sentStatus(Route.PARTY, seeing(client)), Tone.SENT);
                return true;
            }
        }
        return false;
    }

    /** Party members online in this world, who get the ping. */
    private static int seeing(NetworkClient client) {
        NetModels.Party party = client.party();
        if (party == null) {
            return 0;
        }
        int count = 0;
        for (NetModels.Member member : party.members()) {
            NetModels.Position position = client.positionOf(member.uuid());
            if (!client.isMe(member.uuid()) && member.online() && position != null && client.sameWorld(position.server())) {
                count++;
            }
        }
        return count;
    }

    private static boolean mine(PartyPing ping) {
        return ping.local() || NetworkClient.get().isMe(ping.from());
    }

    private static UUID me(Minecraft mc) {
        NetModels.UserRef me = NetworkClient.get().me();
        return me != null ? me.uuid() : mc.player != null ? mc.player.getUUID() : new UUID(0, 0);
    }

    private static String server() {
        NetModels.ServerRef server = NetworkClient.currentServer();
        return server == null ? "" : server.address();
    }

    // ------------------------------------------------------------------------------------------------ gates

    /** Where a ping goes right now. */
    public static Route route() {
        NetworkClient client = NetworkClient.get();
        NetModels.Party party = client.party();
        String address = server();
        boolean legit = NetworkClient.legit();
        boolean online = client.status() == NetworkClient.Status.ONLINE && client.pingsOn() || client.isMock();
        return PingRules.route(new PingRules.Gate(CosmeticsClient.active(), BuiltInFeature.ORBIT.isEnabled(), legit, online,
                party == null ? 0 : party.members().size(), client.choices().appearOffline(), client.positionAllowedHere(),
                !address.isEmpty() && ServerRules.restricted(address), legit && waypointsBanned()));
    }

    /** Jello Legit on a server whose rules ban waypoints (G3): no ping markers, the player's own included. */
    private static boolean waypointsBanned() {
        ServerRules.Server here = ServerLocks.here();
        if (here == null) {
            return false;
        }
        ServerRules.Verdict verdict = ServerRules.book().verdict(here, "Beacons", LocalDate.now());
        return verdict != null && verdict.locks();
    }

    /** Markers, arrows and the feed show: Jello or Jello Legit, Orbit on, and not a Legit server that bans waypoints. */
    public static boolean showing() {
        return route().any();
    }

    // ------------------------------------------------------------------------------------------------ receiving

    /** A party member's ping arrived (or changed): its sound, and a toast when the world cannot show it. */
    public static void received(PartyPing ping, boolean update) {
        Minecraft mc = Minecraft.getInstance();
        if (!showing() || !PingOptions.partyPings() || mc.player == null) {
            return;
        }

        NetworkClient client = NetworkClient.get();
        boolean here = ping.dimension().equals(PingAim.dimension(mc)) && client.sameWorld(ping.server());
        if (!here && !client.positionAllowedHere()) {
            return;
        }
        if (!update || ping.kind() == PingKind.DANGER) {
            double distance = here ? mc.player.position().distanceTo(new Vec3(ping.x(), ping.y(), ping.z())) : -1;
            PingSounds.party(ping.kind(), distance);
        }
        // another dimension or server: the feed says it, or a toast when the feed is off
        if (!here && !update && !PingOptions.feed()) {
            Toasts.ping(ping, nameOf(ping.from()));
        }
    }

    /** The service turned a ping down. */
    public static void refused(String code) {
        switch (code) {
            case "rate_limited" -> say(JelloText.t("orbit.ping.status.slow", "Slow down: a few pings at a time"), Tone.WARN);
            case "feature_disabled" -> say(JelloText.t("orbit.ping.status.service_off", "Pings are off on Orbit for now"),
                    Tone.WARN);
            default -> {
            }
        }
    }

    public static String nameOf(UUID uuid) {
        NetworkClient client = NetworkClient.get();
        if (client.isMe(uuid)) {
            return JelloText.t("orbit.ping.you", "You");
        }
        NetModels.Party party = client.party();
        NetModels.Member member = party == null ? null : party.member(uuid);
        return member == null ? "?" : member.name();
    }

    // ------------------------------------------------------------------------------------------------ status line

    public static void say(String text, Tone tone) {
        if (!text.isEmpty()) {
            status = new Status(text, tone, System.currentTimeMillis());
        }
    }

    /** The line under the crosshair, while it shows. */
    public static @Nullable Status status() {
        Status now = status;
        if (now != null && System.currentTimeMillis() - now.at() >= STATUS_MILLIS) {
            status = null;
            return null;
        }
        return now;
    }

    /** The visible pings: the player's own and, with party pings on, the party's in this world. */
    public static List<PartyPing> visible() {
        if (!showing()) {
            return List.of();
        }
        List<PartyPing> all = NetworkClient.get().pings();
        return PingOptions.partyPings() ? all : all.stream().filter(Pings::mine).toList();
    }
}
