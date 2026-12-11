package com.mentalfrostbyte.jello.module.impl.combat.killaura;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.combat.Teams;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.sorters.TargetSorters;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.jello.util.game.world.EntityUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * KillAura's helper (name kept from upstream): the target filter chain, the CPS timings and the autoblock.
 * <p>
 * 26.x changes:
 * <ul>
 *     <li>Swords no longer block. Autoblock uses whatever item in either hand has the {@code blocks_attacks}
 *     component (shields), through {@code MultiPlayerGameMode.useItem}/{@code releaseUsingItem}, which handle the
 *     use-item sequence numbers.</li>
 *     <li>"Interact autoblock" only interacts with player targets: on 26.x an entity interaction can mount, trade or
 *     leash, which is never what an aura wants.</li>
 *     <li>"Monsters" matches every {@link Enemy} (slimes, ghasts, phantoms, shulkers included), "Animals" matches
 *     {@link Animal} and villagers, as upstream.</li>
 *     <li>Upstream's dead {@code shouldAttack}/{@code hasReachedCpsTiming} (they read a missing "Attack Mode"
 *     setting) are gone; {@link #rollNextTiming()} replaces the unused {@code updateCpsTimings}.</li>
 * </ul>
 */
public class InteractAutoBlock {
    private final float[] cpsTimings = new float[3];
    private final Module parent;
    public final Minecraft mc = Minecraft.getInstance();
    public boolean blocking;

    public InteractAutoBlock(Module parent) {
        this.parent = parent;
        this.initializeCpsTimings();
    }

    public boolean isBlocking() {
        return this.blocking;
    }

    public void setBlockingState(boolean blocking) {
        this.blocking = blocking;
    }

    /** The hand holding an item that can block attacks (main hand first), or null. */
    public InteractionHand getBlockingHand() {
        return blockingHand(this.mc.player);
    }

    /**
     * The hand of {@code player} holding a {@code blocks_attacks} item (main hand first), or null. In 26.x only such
     * items (shields) block; upstream blocked with swords. Also used by AutoClicker's autoblock.
     */
    public static InteractionHand blockingHand(LocalPlayer player) {
        if (player == null) {
            return null;
        }
        if (player.getMainHandItem().has(DataComponents.BLOCKS_ATTACKS)) {
            return InteractionHand.MAIN_HAND;
        }
        return player.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) ? InteractionHand.OFF_HAND : null;
    }

    public boolean hasBlockingItem() {
        return this.getBlockingHand() != null;
    }

    public void performAutoBlock(Entity target, float yaw, float pitch) {
        InteractionHand hand = this.getBlockingHand();
        if (hand == null || this.mc.gameMode == null) {
            return;
        }

        if (this.parent.getBooleanValueFromSettingName("Interact autoblock")) {
            // Upstream: INTERACT_AT + INTERACT on whatever the server rotation points at (the target itself when
            // Raytrace is off). 26.x sends one interact packet with the hit location.
            EntityHitResult hit = EntityUtil.rayTraceEntity(
                    !this.parent.getBooleanValueFromSettingName("Raytrace") ? target : null,
                    yaw, pitch, entity -> true, this.parent.getNumberValueBySettingName("Range"));
            if (hit != null && hit.getEntity() instanceof Player) {
                this.mc.gameMode.interact(this.mc.player, hit.getEntity(), hit, hand);
            }
        }

        this.mc.gameMode.useItem(this.mc.player, hand);
        this.setBlockingState(true);
    }

    public void stopAutoBlock() {
        if (this.mc.gameMode != null && this.mc.player != null && this.mc.player.isUsingItem()) {
            this.mc.gameMode.releaseUsingItem(this.mc.player);
        }
        this.setBlockingState(false);
    }

    public boolean canAutoBlock() {
        String mode = this.parent.getStringSettingValueByName("Autoblock Mode");
        return mode != null && !mode.equals("None") && this.hasBlockingItem() && !this.isBlocking();
    }

    /** Re-rolls all three timings from the Min/Max CPS settings. Called when either setting changes. */
    public void initializeCpsTimings() {
        for (int i = 0; i < this.cpsTimings.length; i++) {
            this.cpsTimings[i] = this.randomTiming();
        }
    }

    /** Ticks between attacks for the upcoming attack ({@code index} 0), and the next two. -1 when out of range. */
    public float getCpsTiming(int index) {
        return index >= 0 && index < this.cpsTimings.length ? this.cpsTimings[index] : -1.0F;
    }

    /** Moves on to the next timing after an attack, so the interval varies between Min and Max CPS. */
    public void rollNextTiming() {
        this.cpsTimings[0] = this.cpsTimings[1];
        this.cpsTimings[1] = this.cpsTimings[2];
        this.cpsTimings[2] = this.randomTiming();
    }

    private float randomTiming() {
        float minCps = Math.max(1.0F, this.parent.getNumberValueBySettingName("Min CPS"));
        float maxCps = Math.max(1.0F, this.parent.getNumberValueBySettingName("Max CPS"));
        float minTicks = Math.min(20.0F / minCps, 20.0F / maxCps);
        float maxTicks = Math.max(20.0F / minCps, 20.0F / maxCps);
        return minTicks + (float) Math.random() * (maxTicks - minTicks);
    }

    /**
     * Every living entity within {@code range} that passes the target settings. Unsorted.
     */
    public List<TimedEntity> getPotentialTargets(float range) {
        List<TimedEntity> targets = new ArrayList<>();
        LocalPlayer player = this.mc.player;
        if (player == null || this.mc.level == null) {
            return targets;
        }

        for (Entity entity : this.mc.level.entitiesForRendering()) {
            if (this.isValidTarget(player, entity, range)) {
                targets.add(new TimedEntity(entity));
            }
        }

        return targets;
    }

    private boolean isValidTarget(LocalPlayer player, Entity entity, float range) {
        // Blink's fake body is a copy of the local player (same UUID): never a target.
        if (entity == player || entity.getUUID().equals(player.getUUID())) {
            return false;
        }
        if (player.distanceTo(entity) > range) {
            return false;
        }
        if (Client.getInstance().friendManager.isFriend(entity)) {
            return false;
        }
        if (!(entity instanceof LivingEntity living) || entity instanceof ArmorStand) {
            return false;
        }
        if (living.getHealth() == 0.0F || !living.isAlive() || !player.canAttack(living)) {
            return false;
        }
        if (entity instanceof Player) {
            if (!this.parent.getBooleanValueFromSettingName("Players")) {
                return false;
            }
            if (Client.getInstance().botManager.isBot(entity)) {
                return false;
            }
        }
        if (!this.parent.getBooleanValueFromSettingName("Invisible") && entity.isInvisible()) {
            return false;
        }
        if (!this.parent.getBooleanValueFromSettingName("Animals") && (entity instanceof Animal || entity instanceof AbstractVillager)) {
            return false;
        }
        if (!this.parent.getBooleanValueFromSettingName("Monsters") && entity instanceof Enemy) {
            return false;
        }
        if (player.getVehicle() != null && player.getVehicle().equals(entity)) {
            return false;
        }
        if (entity.isInvulnerable()) {
            return false;
        }
        if (entity instanceof Player other
                && Client.getInstance().isModuleEnabled(Teams.class)
                && CombatUtil.arePlayersOnSameTeam(other)) {
            return false;
        }
        // Not through walls: some point of the hitbox must be visible from the eye.
        return this.parent.getBooleanValueFromSettingName("Through walls") || RotationService.getAdvancedRotation(entity, true) != null;
    }

    /** Sorts in place by the "Sort Mode" setting and returns the same list. */
    public List<TimedEntity> sortTargets(List<TimedEntity> timedEntities) {
        timedEntities.sort(TargetSorters.forMode(this.parent.getStringSettingValueByName("Sort Mode")));
        return timedEntities;
    }
}
