package com.mentalfrostbyte.jello.module.impl.combat.killaura.sorters;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.impl.combat.killaura.TimedEntity;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;

/**
 * KillAura's target orderings, one per "Sort Mode" value, plus the friend ordering applied after every sort.
 * <p>
 * Replaces upstream's {@code RangeSorter}, {@code HealthSorter}, {@code AngleSorter}, {@code ArmorSorter},
 * {@code PrevRangeSorter}, {@code FriendSorter} and {@code FriendSorter2}. Those returned 1 for every non-negative
 * difference, which breaks the {@link Comparator} contract (TimSort may throw "Comparison method violates its general
 * contract"). These are built from {@link Comparator#comparingDouble} and keep the same keys and tie-breaks:
 * Health, Angle and Armor fall back to range.
 */
public final class TargetSorters {
    private TargetSorters() {
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static double range(Entity entity) {
        return mc().player.distanceTo(entity);
    }

    public static final Comparator<TimedEntity> RANGE = Comparator.comparingDouble(t -> range(t.getEntity()));

    public static final Comparator<TimedEntity> HEALTH = Comparator
            .<TimedEntity>comparingDouble(t -> t.getEntity() instanceof LivingEntity living ? living.getHealth() : Float.MAX_VALUE)
            .thenComparing(RANGE);

    /** Smallest yaw difference between the player's view and the target first. */
    public static final Comparator<TimedEntity> ANGLE = Comparator
            .<TimedEntity>comparingDouble(t -> RotationService.angleDiff(RotationService.getEntityRotation(t.getEntity()).yaw, mc().player.getYRot()))
            .thenComparing(RANGE);

    /**
     * Least armor first, non-players count as 0 (upstream order: ascending total armor protection).
     */
    public static final Comparator<TimedEntity> ARMOR = Comparator
            .<TimedEntity>comparingDouble(t -> t.getEntity() instanceof Player player ? InvManagerUtil.getTotalArmorProtection(player) : 0)
            .thenComparing(RANGE);

    /** Closest to the current KillAura target first (falls back to the player when there is none). */
    public static final Comparator<TimedEntity> PREV_RANGE = Comparator.comparingDouble(t -> {
        Entity origin = KillAura.targetData != null && KillAura.targetData.getEntity() != null
                ? KillAura.targetData.getEntity()
                : mc().player;
        return origin.distanceTo(t.getEntity());
    });

    /**
     * Friends first, everything else keeps its order (stable sort). Upstream applied this after every sort; friends
     * are already filtered out of the target list, so this only matters for callers that keep them.
     */
    public static final Comparator<TimedEntity> FRIENDS_FIRST = Comparator
            .comparing(t -> !Client.getInstance().friendManager.isFriend(t.getEntity()));

    /** The comparator for a "Sort Mode" value; unknown values keep the list order. */
    public static Comparator<TimedEntity> forMode(String sortMode) {
        return switch (sortMode == null ? "" : sortMode) {
            case "Range" -> RANGE;
            case "Health" -> HEALTH;
            case "Angle" -> ANGLE;
            case "Armor" -> ARMOR;
            case "Prev Range" -> PREV_RANGE;
            default -> (a, b) -> 0;
        };
    }
}
