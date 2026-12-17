package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Follows an enemy's ender pearl: when an enemy throws one, works out where it will land, finds the throw that lands
 * your own pearl there and throws it after "Delay" ticks. Aims through the use packet, so your camera stays put.
 */
public class AutoPearl extends Module {
    private static final double GRAVITY = 0.03;
    private static final double DRAG = 0.99;
    private static final double SPEED = 1.5;
    private static final int MAX_STEPS = 200;

    private final Set<Integer> seen = new HashSet<>();
    private @Nullable Vec3 landing;
    private int wait;

    public AutoPearl() {
        super(ModuleCategory.COMBAT, "AutoPearl", "Throws a pearl after an enemy's pearl");
        this.registerSetting(new NumberSetting<Float>("Range", "Only pearls thrown by enemies this close", 16.0F, 4.0F, 64.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Max distance", "Furthest landing spot to follow", 48.0F, 8.0F, 80.0F, 1.0F));
        this.registerSetting(new NumberSetting<Float>("Delay", "Ticks before your pearl goes", 2.0F, 0.0F, 20.0F, 1.0F));
    }

    @Override
    public void onDisable() {
        this.seen.clear();
        this.landing = null;
        super.onDisable();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.seen.clear();
        this.landing = null;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return;
        }
        if (this.landing == null) {
            this.watch(player, level);
            return;
        }
        if (this.wait-- > 0) {
            return;
        }
        Vec3 target = this.landing;
        this.landing = null;
        int pearl = CombatHelper.findHotbar(Items.ENDER_PEARL);
        if (pearl == CombatHelper.NONE || player.getCooldowns().isOnCooldown(player.getInventory().getItem(pearl))) {
            return;
        }
        float[] rotation = solve(level, player.getEyePosition(), target);
        if (rotation != null) {
            CombatHelper.withSlot(pearl, true, () -> CombatHelper.useLooking(player, InteractionHand.MAIN_HAND, rotation[0], rotation[1]));
        }
    }

    /** Looks for a fresh enemy pearl and, if its landing spot is in reach, remembers it. */
    private void watch(LocalPlayer player, ClientLevel level) {
        double range = this.getNumberValueBySettingName("Range");
        double maxDistance = this.getNumberValueBySettingName("Max distance");
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl pearl) || !this.seen.add(pearl.getId())) {
                continue;
            }
            Entity owner = pearl.getOwner();
            if (owner == null || !CombatTargets.isEnemy(player, owner, range, false)) {
                continue;
            }
            Vec3 land = simulate(level, pearl.position(), pearl.getDeltaMovement());
            if (land != null && land.distanceTo(player.position()) <= maxDistance) {
                this.landing = land;
                this.wait = (int) this.getNumberValueBySettingName("Delay");
                return;
            }
        }
        this.seen.removeIf(id -> level.getEntity(id) == null);
    }

    /** Where a pearl at {@code pos} moving {@code motion} hits a block, or null if it does not within 10 seconds. */
    private static @Nullable Vec3 simulate(ClientLevel level, Vec3 pos, Vec3 motion) {
        for (int step = 0; step < MAX_STEPS; step++) {
            motion = new Vec3(motion.x, motion.y - GRAVITY, motion.z).scale(DRAG);
            Vec3 next = pos.add(motion);
            HitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() != HitResult.Type.MISS) {
                return hit.getLocation();
            }
            if (next.y < level.getMinY()) {
                return null;
            }
            pos = next;
        }
        return null;
    }

    /** The yaw and pitch that land a pearl thrown from {@code eye} closest to {@code target} (the lower arc first). */
    private static float @Nullable [] solve(ClientLevel level, Vec3 eye, Vec3 target) {
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float best = Float.NaN;
        double bestMiss = 2.5;
        for (float pitch = 60.0F; pitch >= -89.0F; pitch -= 0.5F) {
            Vec3 land = simulate(level, eye, look(yaw, pitch).scale(SPEED));
            if (land != null) {
                double miss = land.distanceTo(target);
                if (miss < bestMiss) {
                    bestMiss = miss;
                    best = pitch;
                }
            }
        }
        return Float.isNaN(best) ? null : new float[]{Mth.wrapDegrees(yaw), best};
    }

    private static Vec3 look(float yaw, float pitch) {
        float yawRad = yaw * Mth.DEG_TO_RAD;
        float pitchRad = pitch * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yawRad) * Mth.cos(pitchRad), -Mth.sin(pitchRad), Mth.cos(yawRad) * Mth.cos(pitchRad));
    }
}
