package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashSet;
import java.util.Set;

/**
 * Throws splash potions at your feet: healing and regeneration below "Health" hearts, swiftness whenever it runs out.
 * A potion in the main inventory is first swapped into the hotbar (the first empty slot, else slot 6).
 * <p>Port notes (upstream {@code item.AutoPotion}):
 * <ul>
 *   <li>The aim rides in the use packet: 26.3's {@code ServerboundUseItemPacket} carries a rotation the server snaps
 *       to, so the player's rotation is set around {@code gameMode.useItem} and restored in the same tick (no visible
 *       turn). Upstream rotated in the motion event and threw on the next tick.</li>
 *   <li>Without "Instant" it selects the slot, throws on the next tick and selects the previous slot on the tick
 *       after; with "Instant" all three happen in one tick.</li>
 *   <li>Upstream's potion pick never updated its "best so far" values, so it took the last match; this takes the
 *       highest amplifier, then the longest duration, and skips an effect that is already active.</li>
 *   <li>Only throws after standing on the ground for two ticks, like upstream.</li>
 * </ul>
 */
public class AutoPotion extends Module {
    private static final int NONE = -1;
    private static final int FALLBACK_HOTBAR_SLOT = 5;
    private static final int HEAL_INTERVAL = 18;
    private static final int SPEED_INTERVAL = 60;
    private static final double PREDICT_TICKS = 26.0;

    private int ticksSinceThrow;
    private int groundTicks;
    private int pendingThrow = NONE;
    private int previousSlot = NONE;
    private boolean restorePending;

    public AutoPotion() {
        super(ModuleCategory.ITEM, "AutoPotion", "Automatically throws potion to regen or speed up");
        this.registerSetting(new NumberSetting<Float>("Health", "Maximum health before healing.", 6.0F, 0.5F, 10.0F, 0.5F));
        this.registerSetting(new BooleanSetting("Predict", "Predicts where to pot when moving.", true));
        this.registerSetting(new BooleanSetting("Instant", "Instant potting (more packets).", false));
        this.registerSetting(new BooleanSetting("Speed", "Uses Speed pots.", true));
        this.registerSetting(new BooleanSetting("Regen", "Uses Regen pots.", true));
        this.registerSetting(new BooleanSetting("Custom potion", "Allow the use of custom potions", false));
        this.registerSetting(new BooleanSetting("In fight", "Allows using autopot with killaura", true));
    }

    @Override
    public void onEnable() {
        this.ticksSinceThrow = SPEED_INTERVAL;
        this.groundTicks = 0;
        this.pendingThrow = NONE;
        this.previousSlot = NONE;
        this.restorePending = false;
    }

    @Override
    public void onDisable() {
        this.pendingThrow = NONE;
        this.restore();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }

        if (this.restorePending) {
            this.restore();
            return;
        }
        if (this.pendingThrow != NONE) {
            int slot = this.pendingThrow;
            this.pendingThrow = NONE;
            if (player.getInventory().getSelectedSlot() == slot && this.throwable(player.getInventory().getItem(slot))) {
                this.throwPotion(player);
            }
            this.restorePending = true;
            return;
        }

        this.ticksSinceThrow++;
        this.groundTicks = player.onGround() ? this.groundTicks + 1 : 0;

        if (!player.isAlive() || player.isCreative() || player.isSpectator() || mc.gui.screen() != null || player.isUsingItem()
                || this.groundTicks <= 1
                || !this.getBooleanValueFromSettingName("In fight") && (KillAura.targetEntity != null || KillAura.targetData != null)) {
            return;
        }

        boolean low = player.getHealth() < this.getNumberValueBySettingName("Health") * 2.0F;
        if (low && this.ticksSinceThrow > HEAL_INTERVAL) {
            if (this.use(player, MobEffects.INSTANT_HEALTH)
                    || this.getBooleanValueFromSettingName("Regen") && this.use(player, MobEffects.REGENERATION)) {
                return;
            }
        }
        if (this.getBooleanValueFromSettingName("Speed") && this.ticksSinceThrow > SPEED_INTERVAL) {
            this.use(player, MobEffects.SPEED);
        }
    }

    /** Throws (or brings into the hotbar) the best potion of {@code effect}; true if it did something. */
    private boolean use(LocalPlayer player, Holder<MobEffect> effect) {
        if (effect != MobEffects.INSTANT_HEALTH && player.hasEffect(effect)) {
            return false;
        }

        int index = this.findPotion(player.getInventory(), effect);
        if (index == NONE) {
            return false;
        }

        if (index >= Inventory.getSelectionSize()) {
            if (!ItemModuleUtil.canUseInventory(ItemModuleUtil.MODE_BASIC) || ItemModuleUtil.ticksSinceClick() <= 2) {
                return false;
            }
            InvManagerUtil.clickSlot(ItemModuleUtil.inventoryIndexToMenuSlot(index), this.freeHotbarSlot(player.getInventory()));
            return true;
        }

        Inventory inventory = player.getInventory();
        this.previousSlot = inventory.getSelectedSlot();
        inventory.setSelectedSlot(index);
        if (this.getBooleanValueFromSettingName("Instant")) {
            this.throwPotion(player);
            this.restore();
            KillAura.attackCooldown = 1;
        } else {
            this.pendingThrow = index;
        }
        return true;
    }

    private void throwPotion(LocalPlayer player) {
        float[] aim = this.aim(player);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        player.setYRot(aim[0]);
        player.setXRot(aim[1]);
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        player.setYRot(yaw);
        player.setXRot(pitch);
        this.ticksSinceThrow = 0;
    }

    private float[] aim(LocalPlayer player) {
        if (!this.getBooleanValueFromSettingName("Predict")) {
            return new float[]{player.getYRot(), 90.0F};
        }
        Vec3 motion = player.getDeltaMovement();
        return ItemModuleUtil.rotationTo(new Vec3(player.getX() + motion.x * PREDICT_TICKS,
                player.getBoundingBox().minY - 3.6, player.getZ() + motion.z * PREDICT_TICKS));
    }

    private void restore() {
        if (this.previousSlot != NONE && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        this.previousSlot = NONE;
        this.restorePending = false;
    }

    /** Inventory index of the best splash potion of {@code effect}, or {@link #NONE}. */
    private int findPotion(Inventory inventory, Holder<MobEffect> effect) {
        int best = NONE;
        int bestAmplifier = -1;
        int bestDuration = -1;
        for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
            ItemStack stack = inventory.getItem(index);
            if (!this.throwable(stack)) {
                continue;
            }
            for (MobEffectInstance instance : stack.get(DataComponents.POTION_CONTENTS).getAllEffects()) {
                if (instance.getEffect().is(effect) && (instance.getAmplifier() > bestAmplifier
                        || instance.getAmplifier() == bestAmplifier && instance.getDuration() > bestDuration)) {
                    best = index;
                    bestAmplifier = instance.getAmplifier();
                    bestDuration = instance.getDuration();
                }
            }
        }
        return best;
    }

    /** A splash potion with effects, and only one kind of effect unless "Custom potion" is on. */
    private boolean throwable(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (!stack.is(Items.SPLASH_POTION) || contents == null) {
            return false;
        }
        Set<Holder<MobEffect>> kinds = new HashSet<>();
        for (MobEffectInstance instance : contents.getAllEffects()) {
            kinds.add(instance.getEffect());
        }
        return kinds.size() == 1 || !kinds.isEmpty() && this.getBooleanValueFromSettingName("Custom potion");
    }

    /** First empty hotbar slot, else slot 6 (upstream). */
    private int freeHotbarSlot(Inventory inventory) {
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                return slot;
            }
        }
        return FALLBACK_HOTBAR_SLOT;
    }
}
