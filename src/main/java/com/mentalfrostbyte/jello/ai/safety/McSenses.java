package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.combat.util.PhysicalKeys;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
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

    private float lastHealth = -1;
    private int scanTick;
    private double hostile = Senses.NONE;
    private double creeper = Senses.NONE;
    private @Nullable ResourceKey<Level> dimension;

    /** A job starts: remember its dimension and the health to compare against. */
    public void start(LocalPlayer player) {
        this.dimension = player.level().dimension();
        this.lastHealth = player.getHealth();
        this.scanTick = SCAN_EVERY;
        this.hostile = Senses.NONE;
        this.creeper = Senses.NONE;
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
        boolean unplannedFall = !player.onGround() && !player.isInWater() && player.fallDistance > plannedDrop + 1.5;

        if (++this.scanTick >= SCAN_EVERY) {
            this.scanTick = 0;
            this.scan(player, hostileRange);
        }

        Options o = Minecraft.getInstance().options;
        boolean input = false;
        for (KeyMapping key : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift}) {
            input |= PhysicalKeys.isDown(key);
        }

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
                player.isUnderWater() && player.getAirSupply() <= player.getMaxAirSupply() / 3);
    }

    private void scan(LocalPlayer player, int hostileRange) {
        this.hostile = Senses.NONE;
        this.creeper = Senses.NONE;
        double range = Math.max(hostileRange, SafetyMonitor.CREEPER_RANGE + 2);
        for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(range),
                e -> e instanceof Enemy && e.isAlive())) {
            double distance = player.distanceTo(entity);
            if (entity instanceof Creeper creeper && (creeper.getSwellDir() > 0 || creeper.isIgnited())) {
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
