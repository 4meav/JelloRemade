package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Estimates what an explosion does to an entity, from what the client can see: vanilla's distance and exposure
 * formula, difficulty, armor and toughness, Resistance, and Protection / Blast Protection on the armor. Used to pick
 * crystal, anchor and bed spots and to show "damage to target / damage to you". An estimate: the server has the final
 * word (enchantments from other sources and absorption are not counted).
 */
public final class ExplosionDamage {
    /** End crystal explosion power. */
    public static final float CRYSTAL = 6.0F;
    /** Respawn anchor and bed explosion power. */
    public static final float ANCHOR = 5.0F;
    public static final float BED = 5.0F;

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private ExplosionDamage() {
    }

    /** Estimated damage to {@code entity} from an explosion of {@code power} at {@code center}. */
    public static float estimate(LivingEntity entity, Vec3 center, float power) {
        return estimate(entity, center, power, null);
    }

    /**
     * As {@link #estimate(LivingEntity, Vec3, float)}, seeing through the blocks {@code ignore} accepts: an anchor or a
     * bed is removed just before it explodes, so it does not shield anyone from its own blast.
     */
    public static float estimate(LivingEntity entity, Vec3 center, float power, @Nullable Predicate<BlockPos> ignore) {
        if (entity.isInvulnerable() || (entity instanceof Player player && (player.isCreative() || player.isSpectator()))) {
            return 0.0F;
        }
        double diameter = power * 2.0;
        double distance = Math.sqrt(entity.distanceToSqr(center)) / diameter;
        if (distance > 1.0) {
            return 0.0F;
        }
        double exposure = exposure(entity, center, ignore);
        double impact = (1.0 - distance) * exposure;
        float damage = (float) ((impact * impact + impact) / 2.0 * 7.0 * diameter + 1.0);

        if (entity instanceof Player) {
            Difficulty difficulty = entity.level().getDifficulty();
            damage = switch (difficulty) {
                case PEACEFUL -> 0.0F;
                case EASY -> Math.min(damage / 2.0F + 1.0F, damage);
                case HARD -> damage * 1.5F;
                default -> damage;
            };
        }
        if (damage <= 0.0F) {
            return 0.0F;
        }

        DamageSource source = entity.level().damageSources().explosion(null, null);
        damage = CombatRules.getDamageAfterAbsorb(entity, damage, source, entity.getArmorValue(),
                (float) entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS));

        MobEffectInstance resistance = entity.getEffect(MobEffects.RESISTANCE);
        if (resistance != null) {
            damage *= Math.max(0.0F, 1.0F - (resistance.getAmplifier() + 1) * 0.2F);
        }

        int protection = 0;
        for (EquipmentSlot slot : ARMOR) {
            var stack = entity.getItemBySlot(slot);
            protection += ItemModuleUtil.enchantLevel(stack, Enchantments.PROTECTION);
            protection += 2 * ItemModuleUtil.enchantLevel(stack, Enchantments.BLAST_PROTECTION);
        }
        if (protection > 0) {
            damage = CombatRules.getDamageAfterMagicAbsorb(damage, Math.min(protection, 20));
        }
        return Math.max(0.0F, damage);
    }

    /**
     * Damage a blast at {@code center} does to {@code target}, or 0 when it is under {@code minDamage} (and not lethal),
     * does more than {@code maxSelf} to {@code self}, or, with {@code antiSuicide}, could kill {@code self}.
     */
    public static float worth(LivingEntity self, LivingEntity target, Vec3 center, float power, @Nullable Predicate<BlockPos> ignore,
                              float minDamage, float maxSelf, boolean antiSuicide) {
        if (target.position().distanceToSqr(center) > power * power * 4.0) {
            return 0.0F;
        }
        float damage = estimate(target, center, power, ignore);
        boolean lethal = damage >= target.getHealth() + target.getAbsorptionAmount();
        if (damage < minDamage && !lethal) {
            return 0.0F;
        }
        float hurt = estimate(self, center, power, ignore);
        if (hurt > maxSelf || (antiSuicide && hurt >= self.getHealth() + self.getAbsorptionAmount() - 0.5F)) {
            return 0.0F;
        }
        return damage;
    }

    /** Vanilla's exposure ({@code ServerExplosion.getSeenPercent}): the share of rays from the hitbox that reach the blast. */
    private static double exposure(LivingEntity entity, Vec3 center, @Nullable Predicate<BlockPos> ignore) {
        AABB box = entity.getBoundingBox();
        double stepX = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0);
        double stepY = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0);
        double stepZ = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        double offsetX = (1.0 - Math.floor(1.0 / stepX) * stepX) / 2.0;
        double offsetZ = (1.0 - Math.floor(1.0 / stepZ) * stepZ) / 2.0;
        if (stepX < 0.0 || stepY < 0.0 || stepZ < 0.0) {
            return 0.0;
        }
        int seen = 0;
        int total = 0;
        for (double x = 0.0; x <= 1.0; x += stepX) {
            for (double y = 0.0; y <= 1.0; y += stepY) {
                for (double z = 0.0; z <= 1.0; z += stepZ) {
                    Vec3 sample = new Vec3(Mth.lerp(x, box.minX, box.maxX) + offsetX, Mth.lerp(y, box.minY, box.maxY),
                            Mth.lerp(z, box.minZ, box.maxZ) + offsetZ);
                    BlockHitResult hit = entity.level().clip(new ClipContext(sample, center, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, entity));
                    if (hit.getType() == HitResult.Type.MISS || (ignore != null && ignore.test(hit.getBlockPos()))) {
                        seen++;
                    }
                    total++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) seen / total;
    }
}
