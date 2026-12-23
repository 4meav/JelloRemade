package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.exec.MoveKeys;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Gathers {@link Senses} from the client each tick, cheaply: mobs are looked for every 5 ticks, the rest is a few
 * field reads. Client thread only.
 */
public final class McSenses {
    private static final int SCAN_EVERY = 5;
    /** Poison, withering and fire this long after a mob's hit are the mob's doing: 30 s. */
    private static final long AFTER_HIT = 600;

    private final MoveKeys keys = new MoveKeys();
    private final MobWatch mobs = new MobWatch();
    private int lastHurtTime;
    private float lastHealth = -1;
    private int scanTick;
    private double hostile = Senses.NONE;
    private double creeper = Senses.NONE;
    private @Nullable ResourceKey<Level> dimension;
    private boolean farm;

    /** A job starts: remember its dimension and the health to compare against; {@code farm}: bushes prick, that is expected. */
    /** The dimension the job started in (a goal's last portal), or null before a start. */
    public @Nullable ResourceKey<Level> dimension() {
        return this.dimension;
    }

    public void start(LocalPlayer player, boolean farm) {
        this.farm = farm;
        this.dimension = player.level().dimension();
        this.lastHealth = player.getHealth();
        this.scanTick = SCAN_EVERY;
        this.hostile = Senses.NONE;
        this.creeper = Senses.NONE;
        this.mobs.clear();
    }

    /** The dangerous mobs around the player, as of the last {@link #read}. */
    public MobWatch mobs() {
        return this.mobs;
    }

    /**
     * @param plannedDrop  blocks the current step drops (0 when it does not)
     * @param breaking     a block is being broken (only then does the tool in hand count)
     * @param hotbarOnly   spares and food may only come from the hotbar (Jello Legit)
     * @param toolFloor    uses left at which a tool counts as worn
     * @param hostileRange blocks to look for hostile mobs
     */
    public Senses read(LocalPlayer player, int plannedDrop, boolean breaking, boolean hotbarOnly, int toolFloor,
                       int hostileRange) {
        float health = player.getHealth();
        boolean hurt = this.lastHealth >= 0 && health < this.lastHealth && player.hurtTime > 0
                && player.hurtTime == player.hurtDuration;
        this.lastHealth = health;
        DamageSource source = hurt ? player.getLastDamageSource() : null;
        boolean fallDamage = source != null && source.is(DamageTypeTags.IS_FALL);
        this.mobs.tick();
        if (player.hurtTime > this.lastHurtTime && player.getLastDamageSource() != null
                && player.getLastDamageSource().getEntity() != null) {
            this.mobs.hitBy(player.getLastDamageSource().getEntity());
        }
        this.lastHurtTime = player.hurtTime;
        boolean mobDamage = source != null && this.byMob(source);
        boolean unplannedFall = !player.onGround() && !player.isInWater() && player.fallDistance > plannedDrop + 1.5;

        if (++this.scanTick >= SCAN_EVERY) {
            this.scanTick = 0;
            this.scan(player, hostileRange);
        }

        boolean input = this.keys.moved();

        Inventory inventory = player.getInventory();
        ItemStack held = player.getMainHandItem();
        int toolLeft = breaking && held.isDamageableItem() ? ItemModuleUtil.remainingDurability(held) : Integer.MAX_VALUE;
        boolean spare = toolLeft != Integer.MAX_VALUE && spare(inventory, held, hotbarOnly, toolFloor);
        Module autoEat = ItemModuleUtil.findModule("AutoEat");
        boolean dimensionChanged = this.dimension != null && !Objects.equals(player.level().dimension(), this.dimension);
        return new Senses(player.isDeadOrDying(), dimensionChanged, health, player.getFoodData().getFoodLevel(), hurt,
                fallDamage, unplannedFall, this.hostile, this.creeper, input, toolLeft, spare,
                inventory.getFreeSlot() == -1, autoEat != null && autoEat.isEnabled(),
                ToolPicker.food(inventory, hotbarOnly) >= 0,
                player.isUnderWater() && player.getAirSupply() <= player.getMaxAirSupply() / 3, mobDamage,
                this.farm && source != null && source.is(DamageTypes.SWEET_BERRY_BUSH));
    }

    /** A mob hit or shot the player, or poison, withering or fire from its hit is still at work. */
    private boolean byMob(DamageSource source) {
        if (source.getEntity() instanceof Mob) {
            return true;
        }
        return this.mobs.sinceHit() <= AFTER_HIT
                && (source.is(DamageTypes.MAGIC) || source.is(DamageTypes.WITHER) || source.is(DamageTypes.ON_FIRE));
    }

    private void scan(LocalPlayer player, int hostileRange) {
        this.mobs.scan(player);
        this.hostile = Senses.NONE;
        this.creeper = Senses.NONE;
        double range = Math.max(hostileRange, SafetyMonitor.CREEPER_RANGE + 2);
        for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(range),
                e -> e instanceof Enemy && e.isAlive())) {
            double distance = player.distanceTo(entity);
            if (entity instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited()
                    || distance <= MobWatch.CREEPER_CLOSE && player.hasLineOfSight(creeper))) {
                this.creeper = Math.min(this.creeper, distance);
            }
            if (entity instanceof NeutralMob neutral && !neutral.isAngry()) {
                continue;
            }
            this.hostile = Math.min(this.hostile, distance);
        }
    }

    /** Another tool of the held tool's kind, above the floor, where the job may take it from. */
    private static boolean spare(Inventory inventory, ItemStack held, boolean hotbarOnly, int floor) {
        TagKey<Item> kind = ItemModuleUtil.toolKind(held);
        if (kind == null) {
            return false;
        }
        int selected = inventory.getSelectedSlot();
        for (int slot = 0; slot < ToolPicker.slots(hotbarOnly); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (slot != selected && !stack.isEmpty() && kind.equals(ItemModuleUtil.toolKind(stack))
                    && ToolPicker.usable(stack, floor)) {
                return true;
            }
        }
        return false;
    }
}
