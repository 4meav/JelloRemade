package com.mentalfrostbyte.jello.module.impl.render.visx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Client-wide totem pop counter (lane VISX). Fed by {@code mixin.visx.ClientPacketListenerVisxMixin} after vanilla
 * handled an entity event, so it runs on the client thread and counts whether or not a module is enabled.
 * <p>Counts pops ({@link EntityEvent#PROTECTED_FROM_DEATH}, 35) per player-like entity ({@link Avatar}: players and
 * mannequins) and forgets a count when that entity dies ({@link EntityEvent#DEATH}, 3) or the level changes.
 * <p>Other features (TotemPopNotify, TotemPopGhosts, a HUD status pill) subscribe with {@link #addListener}; the
 * callbacks run on the client thread. To forward pops to another HUD element:
 * <pre>{@code TotemPops.addListener(pop -> StatusPill.post(pop.name() + " popped " + pop.count()));}</pre>
 */
public final class TotemPops {
    /**
     * One pop. {@code count} is this entity's pops since its last death, this one included. {@code entity} is the
     * live client entity (read its pose now; do not keep it).
     */
    public record Pop(UUID id, String name, int count, Vec3 pos, boolean self, Avatar entity) {
    }

    public interface Listener {
        void onPop(Pop pop);

        /** {@code name} died after popping {@code pops} totems (only called when {@code pops > 0}). */
        default void onDeath(UUID id, String name, int pops, boolean self) {
        }
    }

    private static final Map<UUID, Integer> COUNTS = new HashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static ClientLevel level;

    private TotemPops() {
    }

    public static void addListener(Listener listener) {
        if (!LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    /** Pops of this entity since its last death (0 if none). */
    public static int getPops(UUID id) {
        checkLevel();
        return COUNTS.getOrDefault(id, 0);
    }

    /** A copy of every current count. */
    public static Map<UUID, Integer> snapshot() {
        checkLevel();
        return new HashMap<>(COUNTS);
    }

    public static void clear() {
        COUNTS.clear();
    }

    /** From the mixin, client thread, after vanilla handled the event. */
    public static void onEntityEvent(Entity entity, byte event) {
        if (!(entity instanceof Avatar avatar)) {
            return;
        }
        checkLevel();
        Minecraft mc = Minecraft.getInstance();
        boolean self = entity == mc.player;
        String name = entity.getName().getString();
        if (event == EntityEvent.PROTECTED_FROM_DEATH) {
            int count = COUNTS.merge(entity.getUUID(), 1, Integer::sum);
            Pop pop = new Pop(entity.getUUID(), name, count, entity.position(), self, avatar);
            for (Listener listener : LISTENERS) {
                listener.onPop(pop);
            }
        } else if (event == EntityEvent.DEATH) {
            Integer pops = COUNTS.remove(entity.getUUID());
            if (pops != null && pops > 0) {
                for (Listener listener : LISTENERS) {
                    listener.onDeath(entity.getUUID(), name, pops, self);
                }
            }
        }
    }

    private static void checkLevel() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            level = now;
            COUNTS.clear();
        }
    }
}
