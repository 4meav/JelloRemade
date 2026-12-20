package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.plan.MobField;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.creaking.Creaking;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The dangerous mobs around the player (CR-B5-AI-MOBS): only ones the player can see, or that hit them, so Jello AI
 * knows no more than a person would. {@link McSenses} feeds it. Client thread only.
 */
public final class MobWatch {
    /** Blocks looked at around the player, and up and down. */
    static final double RANGE = 16;
    static final double HEIGHT = 8;
    /** A mob that hit the player counts as its attacker this long after its last hit: 10 s. */
    static final int HIT_TICKS = 200;
    /** A creeper in sight this close is backed away from: at 3 it swells, and goes on until it is 7 away. */
    static final double CREEPER_CLOSE = 4.5;

    private final List<Mob> threats = new ArrayList<>();
    private MobField field = MobField.NONE;
    private int attacker = -1;
    private long attackedAt;
    private long ticks;

    void clear() {
        this.threats.clear();
        this.field = MobField.NONE;
        this.attacker = -1;
    }

    void tick() {
        this.ticks++;
    }

    void hitBy(Entity entity) {
        if (entity instanceof Mob) {
            this.attacker = entity.getId();
            this.attackedAt = this.ticks;
        }
    }

    /** Ticks since a mob last hit the player. */
    long sinceHit() {
        return this.attacker < 0 ? Long.MAX_VALUE : this.ticks - this.attackedAt;
    }

    void scan(LocalPlayer player) {
        this.threats.clear();
        List<MobField.Mob> around = new ArrayList<>();
        for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(RANGE, HEIGHT, RANGE),
                e -> e instanceof Mob && e.isAlive())) {
            Mob mob = (Mob) entity;
            MobRules.Facts facts = this.facts(mob);
            if (!MobRules.avoid(facts) || !facts.hitPlayer() && !player.hasLineOfSight(mob)) {
                continue;
            }
            this.threats.add(mob);
            double range = facts.creeper() ? MobField.CREEPER_RANGE : facts.strong() ? MobField.STRONG_RANGE : MobField.RANGE;
            double cost = facts.creeper() ? MobField.CREEPER_COST : facts.strong() ? MobField.STRONG_COST : MobField.COST;
            around.add(new MobField.Mob(mob.getX(), mob.getY(), mob.getZ(), range, cost));
        }
        this.field = around.isEmpty() ? MobField.NONE : new MobField(around);
    }

    /** What the planner walks around. */
    public MobField field() {
        return this.field;
    }

    private MobRules.Facts facts(Mob mob) {
        boolean hit = mob.getId() == this.attacker && this.sinceHit() <= HIT_TICKS;
        boolean neutral = mob instanceof NeutralMob || mob instanceof Piglin || mob instanceof Spider;
        // isAggressive is the flag the server sends every client; a zombified piglin's anger itself stays on the server.
        boolean attacking = mob.isAggressive() || mob instanceof NeutralMob angry && angry.isAngry()
                || mob instanceof Enderman enderman && enderman.isCreepy();
        boolean offLimits = mob instanceof AbstractVillager
                || mob instanceof OwnableEntity owned && owned.getOwnerReference() != null;
        boolean strong = mob instanceof Warden || mob instanceof WitherBoss || mob instanceof EnderDragon
                || mob instanceof ElderGuardian || mob instanceof Ravager || mob instanceof IronGolem
                || mob instanceof Creaking;
        return new MobRules.Facts(mob instanceof Enemy, neutral, attacking, hit, offLimits, mob.hasCustomName(),
                mob instanceof Creeper, strong);
    }

    /** The mob that hit the player last, while it lives and for {@link #HIT_TICKS}; null when none did. */
    public @Nullable Mob attacker(LocalPlayer player) {
        if (this.sinceHit() > HIT_TICKS || !(player.level().getEntity(this.attacker) instanceof Mob mob) || !mob.isAlive()) {
            return null;
        }
        return MobRules.avoid(this.facts(mob)) ? mob : null;
    }

    /** The nearest mob within {@code reach} that is going for somebody and may be hit, but none to {@code skip}; or null. */
    public @Nullable Mob pressing(LocalPlayer player, double reach, Predicate<Mob> skip) {
        Mob best = null;
        double nearest = reach;
        for (Mob mob : this.threats) {
            double d = distance(player, mob);
            if (mob.isAlive() && !mob.isRemoved() && d <= nearest && !skip.test(mob)) {
                MobRules.Facts facts = this.facts(mob);
                if (MobRules.fight(facts) && (facts.attacking() || facts.hitPlayer())) {
                    best = mob;
                    nearest = d;
                }
            }
        }
        return best;
    }

    /** The nearest dangerous mob within {@code range} blocks, or null. */
    public @Nullable Mob nearest(LocalPlayer player, double range) {
        Mob best = null;
        double nearest = range;
        for (Mob mob : this.threats) {
            double d = distance(player, mob);
            if (mob.isAlive() && !mob.isRemoved() && d <= nearest) {
                best = mob;
                nearest = d;
            }
        }
        return best;
    }

    /** The nearest dangerous mob too near for a player with little health ({@link MobRules#tooNear}), or null. */
    public @Nullable Mob tooNear(LocalPlayer player, double reach) {
        Mob best = null;
        double nearest = Double.MAX_VALUE;
        for (Mob mob : this.threats) {
            double d = distance(player, mob);
            if (mob.isAlive() && !mob.isRemoved() && d < nearest && MobRules.tooNear(shoots(mob), d, reach)) {
                best = mob;
                nearest = d;
            }
        }
        return best;
    }

    /** It hurts from a distance: with the bow, crossbow or trident it holds, or by its kind. */
    public static boolean shoots(Mob mob) {
        if (mob instanceof AbstractSkeleton || mob instanceof Drowned || mob instanceof Piglin) {
            return mob.isHolding(stack -> stack.getItem() instanceof ProjectileWeaponItem || stack.is(Items.TRIDENT));
        }
        return mob instanceof RangedAttackMob || mob instanceof Blaze || mob instanceof Ghast || mob instanceof Shulker
                || mob instanceof Guardian || mob instanceof Breeze;
    }

    /** A mob to stay away from now, so hurting it along with another is no loss. */
    public boolean dangerous(Entity entity) {
        return entity instanceof Mob mob && MobRules.avoid(this.facts(mob));
    }

    public boolean mayFight(Mob mob) {
        return MobRules.fight(this.facts(mob));
    }

    /**
     * A mob that may be hit and stands on the next steps of the way, within {@code reach}: there was no way around it
     * ({@code planned} already knew of it). The nearest, or null.
     */
    public @Nullable Mob inTheWay(LocalPlayer player, List<PathStep> steps, int index, MobField planned, double reach) {
        Mob best = null;
        double nearest = reach;
        for (Mob mob : this.threats) {
            double d = distance(player, mob);
            if (!mob.isAlive() || d > nearest || !planned.knows(mob.getX(), mob.getY(), mob.getZ(), 3) || !this.mayFight(mob)) {
                continue;
            }
            for (int i = Math.max(0, index); i < Math.min(steps.size(), index + 4); i++) {
                long to = steps.get(i).to();
                double dx = Pos.x(to) + 0.5 - mob.getX();
                double dz = Pos.z(to) + 0.5 - mob.getZ();
                double room = 0.6 + mob.getBbWidth() / 2;
                if (dx * dx + dz * dz < room * room && Math.abs(Pos.y(to) - mob.getY()) < 2) {
                    best = mob;
                    nearest = d;
                    break;
                }
            }
        }
        return best;
    }

    /** From the eye to the nearest point of the mob's box: what vanilla measures an attack's reach with. */
    public static double distance(LocalPlayer player, LivingEntity mob) {
        return Math.sqrt(mob.getBoundingBox().distanceToSqr(player.getEyePosition()));
    }
}
