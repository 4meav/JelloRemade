package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

/**
 * The rules of pinging that need no game: which kind a tap picks, and where a ping may go. {@code PingAim} sorts what
 * the player looks at into an {@link Aimed}; {@code Pings} asks {@link #route} before anything is sent.
 */
public final class PingRules {
    private PingRules() {
    }

    /** What the crosshair found, as far as the smart kind cares. */
    public enum Aimed {
        NOTHING, HOSTILE, OTHER_PLAYER, PARTY_PLAYER, PASSIVE, ITEM, OTHER_ENTITY, LOOT_BLOCK, BLOCK
    }

    /**
     * The kind a tap sends: Danger on a hostile mob or a player outside the party; Loot on a dropped item or a loot block;
     * Look on a party member or a passive mob; Go here on anything else. Null for nothing (sky, past the reach).
     */
    public static @Nullable PingKind smart(Aimed aimed) {
        return switch (aimed) {
            case NOTHING -> null;
            case HOSTILE, OTHER_PLAYER -> PingKind.DANGER;
            case ITEM, LOOT_BLOCK -> PingKind.LOOT;
            case PARTY_PLAYER, PASSIVE -> PingKind.LOOK;
            case OTHER_ENTITY, BLOCK -> PingKind.GO;
        };
    }

    /** Chests, barrels, shulker boxes, ores and spawners: what a Loot ping is for. */
    public static boolean lootBlock(String key) {
        int colon = key.indexOf(':');
        String path = colon < 0 ? key : key.substring(colon + 1);
        return path.equals("chest") || path.equals("trapped_chest") || path.endsWith("copper_chest")
                || path.equals("barrel") || path.endsWith("shulker_box") || path.endsWith("_ore")
                || path.equals("ancient_debris") || path.equals("spawner") || path.equals("trial_spawner");
    }

    /** Where a ping goes. Everything but {@link #OFF} and {@link #BANNED} still shows the player their own marker. */
    public enum Route {
        /** Not Jello or Jello Legit, or Orbit is turned off: no key, no markers. */
        OFF,
        /** Jello Legit on a server whose rules ban waypoints: not even a marker of your own. */
        BANNED,
        /** To the party. */
        PARTY,
        /** Only you: not in a party. */
        SOLO,
        /** Only you: Orbit is not connected. */
        OFFLINE,
        /** Only you: you appear offline. */
        HIDDEN,
        /** Only you: Jello Legit, party positions not allowed on this server yet. */
        NOT_ALLOWED,
        /** Only you: this server's rules ban party positions. */
        SERVER_RULES;

        public boolean shared() {
            return this == PARTY;
        }

        public boolean any() {
            return this != OFF && this != BANNED;
        }
    }

    /** What decides a ping's route; see {@link #route(Gate)}. */
    public record Gate(boolean jelloMode, boolean orbitOn, boolean legit, boolean online, int partySize,
                       boolean appearOffline, boolean positionsAllowed, boolean rulesBanPositions,
                       boolean rulesBanWaypoints) {
    }

    /**
     * Pings follow the party-position rules: Jello uses ServerRules G4 (the player's override still applies), Jello Legit
     * the servers the player allowed. Not in a party, offline, hidden or not allowed: the ping stays on this PC.
     */
    public static Route route(Gate gate) {
        if (!gate.jelloMode() || !gate.orbitOn()) {
            return Route.OFF;
        }
        if (gate.legit() && gate.rulesBanWaypoints()) {
            return Route.BANNED;
        }
        if (!gate.online()) {
            return Route.OFFLINE;
        }
        if (gate.partySize() < 2) {
            return Route.SOLO;
        }
        if (!gate.positionsAllowed()) {
            return gate.legit() && !gate.rulesBanPositions() ? Route.NOT_ALLOWED : Route.SERVER_RULES;
        }
        if (gate.appearOffline()) {
            return Route.HIDDEN;
        }
        return Route.PARTY;
    }

    /** The status line after a ping went out (or stayed here). */
    public static String sentStatus(Route route, int othersSeeing) {
        return switch (route) {
            case PARTY -> othersSeeing > 0
                    ? JelloText.t("orbit.ping.status.sent", "Pinged for your party · {0} see it", othersSeeing)
                    : JelloText.t("orbit.ping.status.sent_none", "Pinged for your party");
            case SOLO -> JelloText.t("orbit.ping.status.solo", "Only you see it · not in a party");
            case OFFLINE -> JelloText.t("orbit.ping.status.offline", "Only you see it · Orbit is offline");
            case HIDDEN -> JelloText.t("orbit.ping.status.hidden", "Only you see it · you appear offline");
            case NOT_ALLOWED -> JelloText.t("orbit.ping.status.not_allowed", "Only you see it · party positions are off here");
            case SERVER_RULES -> JelloText.t("orbit.ping.status.rules", "Only you see it · off on this server");
            case BANNED -> JelloText.t("orbit.ping.status.banned", "Pings are off on this server");
            case OFF -> "";
        };
    }
}
