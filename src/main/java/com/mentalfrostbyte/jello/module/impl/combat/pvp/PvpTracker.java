package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;

/**
 * Shared combat statistics for the PvP HUD modules: combo, last landed reach and clicks per second. Registered once
 * (the first PvP module constructed) and always listening; it only reads what the client already knows: your own
 * clicks, your attacks and the {@code hurtTime} the game shows on entities (the red flash), so it also works on
 * servers that speak older protocols.
 * <p>
 * A hit counts as landed when the entity you attacked starts its hurt flash within {@link #CONFIRM_TICKS} ticks.
 * The combo ends when you start your own hurt flash. All state is touched on the main thread only.
 */
public final class PvpTracker {
    private static final int CONFIRM_TICKS = 12;
    private static final PvpTracker INSTANCE = new PvpTracker();
    private static final ArrayDeque<Long> CLICKS = new ArrayDeque<>();
    private static boolean registered;

    private static int combo;
    private static double lastReach = -1.0;
    private static int pendingId = -1;
    private static int pendingBaseline;
    private static int pendingAge;
    private static double pendingReach;
    private static int lastOwnHurt;

    private PvpTracker() {
    }

    /** Starts listening; safe to call from every module constructor. */
    public static void ensureRegistered() {
        if (!registered) {
            registered = true;
            EventBus.register(INSTANCE);
        }
    }

    public static int combo() {
        return combo;
    }

    /** Distance of the last landed hit in blocks, or -1 before the first. */
    public static double lastReach() {
        return lastReach;
    }

    public static int cps() {
        long cutoff = System.currentTimeMillis() - 1000L;
        while (!CLICKS.isEmpty() && CLICKS.peekFirst() < cutoff) {
            CLICKS.pollFirst();
        }
        return CLICKS.size();
    }

    /** Eye position to the nearest point of the target's hitbox. */
    static double reachTo(LocalPlayer player, Entity target) {
        Vec3 eye = player.getEyePosition();
        AABB box = target.getBoundingBox();
        double x = Math.max(box.minX, Math.min(eye.x, box.maxX));
        double y = Math.max(box.minY, Math.min(eye.y, box.maxY));
        double z = Math.max(box.minZ, Math.min(eye.z, box.maxZ));
        return eye.distanceTo(new Vec3(x, y, z));
    }

    @EventTarget
    public void onClick(EventClick event) {
        if (!event.cancelled && event.getButton() == EventClick.Button.LEFT) {
            CLICKS.addLast(System.currentTimeMillis());
        }
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isHovering() || event.cancelled || player == null || !(event.getEntity() instanceof LivingEntity target)) {
            return;
        }
        pendingId = target.getId();
        pendingBaseline = target.hurtTime;
        pendingAge = 0;
        pendingReach = reachTo(player, target);
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        if (player.hurtTime > lastOwnHurt) {
            combo = 0;
        }
        lastOwnHurt = player.hurtTime;

        if (pendingId != -1) {
            Entity entity = mc.level.getEntity(pendingId);
            if (entity instanceof LivingEntity target && target.hurtTime > pendingBaseline) {
                combo++;
                lastReach = pendingReach;
                pendingId = -1;
            } else if (++pendingAge > CONFIRM_TICKS || entity == null) {
                pendingId = -1;
            }
        }
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        combo = 0;
        lastReach = -1.0;
        pendingId = -1;
        lastOwnHurt = 0;
    }
}
