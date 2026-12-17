package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.combat.TargetLock;
import com.mentalfrostbyte.jello.module.impl.combat.Teams;
import com.mentalfrostbyte.jello.util.game.player.combat.CombatUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Who the combat modules may fight: the same rules as KillAura's target list (friends, bots, Teams, armor stands,
 * invulnerable, your own vehicle are never targets), and {@link TargetLock} when it is on.
 */
public final class CombatTargets {
    private static final Minecraft mc = Minecraft.getInstance();

    private CombatTargets() {
    }

    /** An enemy within {@code range} of you: players, and with {@code mobs} other living things too. */
    public static boolean isEnemy(LocalPlayer player, Entity entity, double range, boolean mobs) {
        if (entity == player || entity.getUUID().equals(player.getUUID()) || player.distanceTo(entity) > range) {
            return false;
        }
        if (!(entity instanceof LivingEntity living) || entity instanceof ArmorStand) {
            return false;
        }
        if (!living.isAlive() || living.getHealth() <= 0.0F || !player.canAttack(living) || entity.isInvulnerable()) {
            return false;
        }
        Client client = Client.getInstance();
        if (client.friendManager.isFriend(entity) || entity.equals(player.getVehicle())) {
            return false;
        }
        if (entity instanceof Player other) {
            if (other.isSpectator() || client.botManager.isBot(entity)) {
                return false;
            }
            return !(client.isModuleEnabled(Teams.class) && CombatUtil.arePlayersOnSameTeam(other));
        }
        return mobs;
    }

    /** Every enemy within {@code range}, nearest first; only the locked one while TargetLock holds a target. */
    public static List<LivingEntity> enemies(double range, boolean mobs) {
        List<LivingEntity> list = new ArrayList<>();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return list;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (isEnemy(player, entity, range, mobs)) {
                list.add((LivingEntity) entity);
            }
        }
        list.sort(Comparator.comparingDouble(player::distanceToSqr));
        return TargetLock.filter(list);
    }

    /** The nearest enemy within {@code range} (the locked one with TargetLock), or null. */
    public static @Nullable LivingEntity nearest(double range, boolean mobs) {
        List<LivingEntity> list = enemies(range, mobs);
        return list.isEmpty() ? null : list.get(0);
    }
}
