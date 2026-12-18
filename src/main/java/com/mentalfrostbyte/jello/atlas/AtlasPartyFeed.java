package com.mentalfrostbyte.jello.atlas;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.UUID;

/**
 * What the Atlas needs to show a party: who is in it and where, what they share and where they ping. Jello Network
 * implements it; install one with {@code AtlasParty.install}. All methods are called on the client thread and must not
 * block.
 */
public interface AtlasPartyFeed {
    /**
     * Another member of the party (never the player).
     *
     * @param status a few words for the member list, such as "mining" or "building"; may be empty
     * @param face   the 8×8 (or larger, square) head, or null for a plain one
     */
    record Member(UUID id, String name, boolean online, ResourceKey<Level> dimension, BlockPos pos, String status,
                  int color, @Nullable BufferedImage face) {
        /** The dimension of a member whose whereabouts are unknown: no map shows them, and {@code status} says why. */
        public static final ResourceKey<Level> NOWHERE = ResourceKey.create(Registries.DIMENSION,
                Identifier.fromNamespaceAndPath("jello", "nowhere"));

        public boolean located() {
            return !NOWHERE.equals(this.dimension);
        }
    }

    /** A waypoint someone shared with the party. */
    record Shared(Waypoint waypoint, UUID owner, String ownerName) {
    }

    record Folder(String id, String name, List<Shared> waypoints) {
    }

    /**
     * A "look here" on the map.
     *
     * @param by     the member who pinged, or null for the player
     */
    record Ping(UUID id, @Nullable UUID by, String byName, ResourceKey<Level> dimension, BlockPos pos, long atMillis,
                long expiresAtMillis) {
    }

    /**
     * A ping with its kind, for feeds that have kinds (Orbit pings).
     *
     * @param kind      "go", "danger", "loot", "omw", "help" or "look"
     * @param label     the kind in words, such as "Danger"
     * @param title     what the map label says, such as "Danger · Zombie"
     * @param onTheWay  the members on their way to it (never the player)
     * @param meOnTheWay whether the player said On my way to it
     * @param joins     for an On my way, the ping it joins
     * @param face      the sender's head, or null for a plain one
     */
    record LivePing(Ping ping, String kind, String label, String title, int color, List<UUID> onTheWay,
                    boolean meOnTheWay, @Nullable UUID joins, @Nullable BufferedImage face) {
    }

    /** Whether there is a party to show. When false the Atlas offers only what it has. */
    boolean connected();

    /** Shown in the party footer, such as "Orbit". */
    String providerName();

    List<Member> members();

    List<Folder> folders();

    /** Pings that have not expired. */
    List<Ping> pings();

    /**
     * The live pings with their kinds, the player's own first-class too. Empty for a feed with plain pings only: the
     * Atlas then draws {@link #pings()} as it always has.
     */
    default List<LivePing> livePings() {
        return List.of();
    }

    /** Pings a place with a kind ({@link LivePing#kind()}). A feed without kinds pings it as {@link #ping}. */
    default @Nullable Ping ping(BlockPos pos, ResourceKey<Level> dimension, String kind) {
        return this.ping(pos, dimension);
    }

    /** The colour of the player's own pings. */
    default int pingColor() {
        return 0xFF3D99F6;
    }

    /** The game's ping key in words, such as "Z", or null when there is none. */
    default @Nullable String pingKey() {
        return null;
    }

    /** Says the player is on the way to a member's ping, or takes that back when they already said so. */
    default void onMyWay(UUID id) {
    }

    /** Takes back all of the player's own pings. */
    default void clearMine() {
        this.pings().stream().filter(ping -> ping.by() == null).forEach(ping -> this.undoPing(ping.id()));
    }

    /** Pings a place for the party. Returns the ping, or null when it could not be sent. */
    @Nullable Ping ping(BlockPos pos, ResourceKey<Level> dimension);

    /** Takes back one of the player's own pings. */
    void undoPing(UUID id);

    /** Shares one of the player's waypoints with the party. */
    void share(Waypoint waypoint);

    /** Opens whatever invites people to the party. */
    void invite();

    /** Once a client tick while installed. */
    default void tick() {
    }
}
