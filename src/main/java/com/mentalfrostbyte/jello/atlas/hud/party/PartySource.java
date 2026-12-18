package com.mentalfrostbyte.jello.atlas.hud.party;

import com.mentalfrostbyte.jello.network.ping.PingKind;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Where the HUD gets the party from. Jello Network feeds it later (through the Atlas party feed); until then nothing is
 * installed and there is no party, except in dev shots ({@link DemoParty}).
 */
public interface PartySource {
    /** The other party members, wherever they are. Client thread, every frame. */
    List<Member> members();

    /** "Ping here" marks that are still showing. */
    default List<Ping> pings() {
        return List.of();
    }

    /**
     * Orbit pings to draw (board 11): the player's own and, where party positions are allowed, the party's. Additive
     * (b5-orbit); a source without pings keeps the default.
     */
    default List<Mark> marks() {
        return List.of();
    }

    /** False keeps party heads off the compass strip (the party list says who and how far); waypoints and pings stay. */
    default boolean compassHeads() {
        return true;
    }

    /** The members whose in-world tag was on screen last frame, for the party list's "In view". */
    static Set<UUID> onScreen() {
        // the markers did not draw lately (their module is off, or a screen covers the world)
        return System.currentTimeMillis() - Holder.markedAt > 500L ? Set.of() : Holder.onScreen;
    }

    /** Set by the in-world markers each frame. */
    static void markOnScreen(Set<UUID> shown) {
        Holder.onScreen = Set.copyOf(shown);
        Holder.markedAt = System.currentTimeMillis();
    }

    /** {@code pos} is the member's feet. */
    record Member(UUID uuid, String name, Vec3 pos, ResourceKey<Level> dimension) {
    }

    /** A mark a member put down; {@code at} is {@link System#currentTimeMillis()}. */
    record Ping(UUID from, String name, Vec3 pos, ResourceKey<Level> dimension, long at) {
        /** How long a ping shows. */
        public static final long SHOW_MS = 10_000L;
    }

    /**
     * An Orbit ping as the HUD draws it. {@code pos} is where it is now (on the entity it follows while that is loaded and
     * near), {@code title} "Kind · what", {@code who} the sender's name ("You" for the player's own), {@code color} the
     * sender's party colour; {@code far}: found on the Atlas map past the render distance, so its height is a guess.
     */
    record Mark(UUID id, UUID from, String who, PingKind kind, String title, Vec3 pos, ResourceKey<Level> dimension,
                int color, long at, long expiresAt, boolean mine, boolean far, boolean following) {
        /** Fades in over 150 ms and out over the last second. */
        public float alpha(long now) {
            float in = Math.min(1.0F, Math.max(0.0F, (now - this.at) / 150.0F));
            float out = Math.min(1.0F, Math.max(0.0F, (this.expiresAt - now) / 1000.0F));
            return Math.min(in, out);
        }
    }

    /** The installed source; an empty party when none. */
    static PartySource current() {
        return Holder.source;
    }

    /** Installs the party feed (Jello Network); null removes it. */
    static void install(PartySource source) {
        Holder.source = source == null ? List::of : source;
    }

    final class Holder {
        private static volatile PartySource source = List::of;
        private static volatile Set<UUID> onScreen = Set.of();
        private static volatile long markedAt;

        private Holder() {
        }
    }
}
