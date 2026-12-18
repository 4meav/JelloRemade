package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Watches the armed routines' triggers and runs a routine when its condition becomes true. Each trigger fires once
 * per change: Inventory full must clear before it fires again, a player must leave before the next one counts.
 * <ul>
 *     <li>One chain at a time: a trigger that fires during a chain is skipped, except Health below, which stops the
 *     chain and runs.</li>
 *     <li>Joining a world (or changing worlds) disarms everything for a moment; the routines left armed come back after a
 *     short wait, and only a fresh change fires them, so a "Disconnect when health is low" routine cannot throw you off
 *     again the moment you rejoin.</li>
 *     <li>A container screen holds back every trigger but Health below until it closes.</li>
 * </ul>
 * Lane W2's own; Jello only.
 */
public final class Triggers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Triggers INSTANCE = new Triggers();
    /** Ticks after joining before triggers count (chunks, inventory and health arrive first). */
    private static final int JOIN_GRACE_TICKS = 60;
    /** A player must be this much further than the range before Player nearby can fire again. */
    private static final int PLAYER_HYSTERESIS = 4;

    /** One armed routine's state. */
    private static final class Watch {
        final ChainTrigger trigger;
        /** True after it fired (or was true when watching began) until its condition clears. */
        boolean latched;
        /** Every N min: when it fires next. */
        long nextAt;

        Watch(ChainTrigger trigger, boolean latched, long now) {
            this.trigger = trigger;
            this.latched = latched;
            this.nextAt = now + trigger.amount() * 60_000L;
        }
    }

    private final Map<String, Watch> watches = new HashMap<>();
    /** Routines armed from the UI since the last tick: they fire if their condition is already true. */
    private final Set<String> fresh = new HashSet<>();
    private @Nullable ClientLevel level;
    private int grace;
    private boolean registered;

    private Triggers() {
    }

    public static Triggers get() {
        return INSTANCE;
    }

    public void register() {
        if (!this.registered) {
            this.registered = true;
            EventBus.register(this);
        }
    }

    /** A routine was just armed: watch it from scratch, so a condition that is already true fires. */
    void armed(Routines.Routine routine) {
        String key = routine.name().toLowerCase(Locale.ROOT);
        this.watches.remove(key);
        this.fresh.add(key);
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !Chains.enabled()) {
            this.level = null;
            return;
        }
        if (mc.level != this.level) {
            // a new world: everything disarms; what the user left armed comes back after the grace, without firing
            this.level = mc.level;
            this.grace = JOIN_GRACE_TICKS;
            this.watches.clear();
            this.fresh.clear();
            return;
        }
        if (this.grace > 0) {
            this.grace--;
            return;
        }
        long now = System.currentTimeMillis();
        Set<String> seen = new HashSet<>();
        for (Routines.Routine routine : Routines.all()) {
            if (!routine.live()) {
                continue;
            }
            String key = routine.name().toLowerCase(Locale.ROOT);
            seen.add(key);
            Watch watch = this.watches.get(key);
            if (watch == null || !watch.trigger.equals(routine.trigger())) {
                boolean baseline = !this.fresh.remove(key);
                // after joining (not a fresh arm): whatever is true now counts as already seen
                watch = new Watch(routine.trigger(), baseline && condition(routine.trigger(), player, false) != null, now);
                this.watches.put(key, watch);
                if (baseline) {
                    continue;
                }
            }
            this.check(routine, watch, player, mc, now);
        }
        this.watches.keySet().retainAll(seen);
    }

    private void check(Routines.Routine routine, Watch watch, LocalPlayer player, Minecraft mc, long now) {
        ChainTrigger trigger = routine.trigger();
        if (trigger.kind() == ChainTrigger.Kind.EVERY) {
            if (now >= watch.nextAt) {
                watch.nextAt = now + trigger.amount() * 60_000L;
                this.fire(routine, trigger.label());
            }
            return;
        }
        String reason = condition(trigger, player, watch.latched);
        if (watch.latched) {
            if (reason == null) {
                watch.latched = false;
            }
            return;
        }
        if (reason == null) {
            return;
        }
        boolean urgent = trigger.kind() == ChainTrigger.Kind.HEALTH_BELOW;
        if (!urgent && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            // the player is sorting a chest or their inventory: wait until they close it
            return;
        }
        watch.latched = true;
        this.fire(routine, reason);
    }

    private void fire(Routines.Routine routine, String reason) {
        ChainRunner runner = ChainRunner.get();
        if (runner.isRunning()) {
            boolean urgent = routine.trigger().kind() == ChainTrigger.Kind.HEALTH_BELOW;
            if (!urgent || routine.name().equals(runner.name())) {
                LOGGER.info("Chains: {} ({}) skipped, a chain is running", routine.name(), reason);
                return;
            }
            runner.cancel(reason, true);
        }
        LOGGER.info("Chains: {} fired ({})", routine.name(), reason);
        Chains.runTriggered(routine, reason);
    }

    /**
     * Why the trigger holds now ("Inventory full", "Notch nearby"), or null when it does not. While latched, Player
     * nearby clears only a few blocks past its range, so someone at the edge does not fire it over and over.
     */
    private static @Nullable String condition(ChainTrigger trigger, LocalPlayer player, boolean latched) {
        return switch (trigger.kind()) {
            case MANUAL, EVERY -> null;
            case INVENTORY_FULL -> backpackFull(player.getInventory()) ? JelloText.t("pathing.screen.chain.trigger.inventoryFull", "Inventory full") : null;
            case HEALTH_BELOW -> !player.isDeadOrDying() && player.getHealth() < trigger.amount()
                    ? JelloText.t("pathing.screen.chain.trigger.healthBelowN", "Health below {0}", trigger.amount()) : null;
            case PLAYER_NEARBY -> {
                Player near = nearestStranger(player, trigger.amount() + (latched ? PLAYER_HYSTERESIS : 0));
                yield near == null ? null : JelloText.t("pathing.screen.chain.trigger.nearby", "{0} nearby", near.getName().getString());
            }
        };
    }

    /** The 27 slots above the hotbar are all taken (the hotbar holds what you keep at hand, so it does not count). */
    static boolean backpackFull(Inventory inventory) {
        for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getNonEquipmentItems().get(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** The nearest other player within {@code range} blocks who is not on the friends list. */
    private static @Nullable Player nearestStranger(LocalPlayer self, int range) {
        if (self.level() == null) {
            return null;
        }
        Client client = Client.getInstance();
        Player nearest = null;
        double best = (double) range * range;
        for (Player other : self.level().players()) {
            if (other == self || other.isSpectator() || client.friendManager != null && client.friendManager.isFriend(other)) {
                continue;
            }
            double d = other.distanceToSqr(self);
            if (d <= best) {
                best = d;
                nearest = other;
            }
        }
        return nearest;
    }
}
