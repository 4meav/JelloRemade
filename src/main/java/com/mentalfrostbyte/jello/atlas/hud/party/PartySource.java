package com.mentalfrostbyte.jello.atlas.hud.party;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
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

    /** {@code pos} is the member's feet. */
    record Member(UUID uuid, String name, Vec3 pos, ResourceKey<Level> dimension) {
    }

    /** A mark a member put down; {@code at} is {@link System#currentTimeMillis()}. */
    record Ping(UUID from, String name, Vec3 pos, ResourceKey<Level> dimension, long at) {
        /** How long a ping shows. */
        public static final long SHOW_MS = 10_000L;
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

        private Holder() {
        }
    }
}
