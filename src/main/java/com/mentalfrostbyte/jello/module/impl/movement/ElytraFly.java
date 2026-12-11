package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/ElytraFly}, extended for Meteor parity (07 §B.3).
 * <ul>
 *   <li><b>Sigma</b> (default, upstream behavior): auto take-off when falling, flat glide at 6.3x walk speed after 7
 *       flying ticks, sneak descends (NCP) / jump and sneak climb and descend (non-NCP), holding jump fires a rocket
 *       straight up every 65 ticks.</li>
 *   <li><b>Control</b>: hover in place, fly along the input at "Speed", jump/sneak for "Vertical speed".</li>
 *   <li><b>Pitch40</b>: hands-free climbing glide: dive at +40 degrees until fast, climb at -40 until slow.</li>
 * </ul>
 * 26.x changes: take-off is {@code ServerboundPlayerCommandPacket.START_FALL_FLYING} + {@code startFallFlying()};
 * upstream accumulated firework boost from {@code SEntityVelocityPacket}s that 26.x no longer sends for attached
 * rockets (the client simulates the boost), so Sigma/Control simply yield to vanilla while a rocket is attached.
 * Upstream non-NCP sneak climbed (an inverted branch); it descends here.
 */
@InDevelopment
public class ElytraFly extends Module {
    private static final int ROCKET_INTERVAL = 65;

    private final ModeSetting mode;
    private int glideTicks;
    private int rocketCounter;
    private boolean descending;
    private boolean climbing;

    public ElytraFly() {
        super(ModuleCategory.MOVEMENT, "ElytraFly", "Better elytra flying");
        this.registerSetting(new BooleanSetting("NCP", "Bypass NCP", true));
        this.registerSetting(this.mode = new ModeSetting("Mode", "How to fly", 0, "Sigma", "Control", "Pitch40"));
        this.registerSetting(new NumberSetting<>("Speed", "Control: horizontal speed", 1.8F, 0.1F, 5.0F, 0.1F)
                .setHidden(() -> !"Control".equals(this.mode.getCurrentValue())));
        this.registerSetting(new NumberSetting<>("Vertical speed", "Control: climb and descend speed", 1.0F, 0.1F, 3.0F, 0.1F)
                .setHidden(() -> !"Control".equals(this.mode.getCurrentValue())));
        this.registerSetting(new BooleanSetting("Auto take off", "Open the elytra automatically when falling", true));
        this.registerSetting(new NumberSetting<>("Min durability", "Stop flying below this elytra durability (%)", 5.0F, 0.0F, 50.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        this.glideTicks = 0;
        this.rocketCounter = 0;
        this.climbing = false;
        if (mc.player != null && mc.player.onGround() && "Sigma".equals(this.mode.getCurrentValue())) {
            Vec3 motion = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(motion.x, 0.3994F, motion.z);
        }
    }

    /** Sneak drives "descend" instead of crouching while gliding (upstream released the sneak key every tick). */
    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        this.descending = event.sneaking;
        if (mc.player != null && mc.player.isFallFlying()) {
            event.sneaking = false;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        // Durability guard: hand control back to vanilla gliding (never close the wings mid-air) and say why.
        if (mc.player.isFallFlying() && this.isWornOut(chest)) {
            if (Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send("ElytraFly", "Elytra durability low, disabled");
            }
            this.setEnabled(false);
            return;
        }

        if (!"Sigma".equals(this.mode.getCurrentValue())) {
            this.tryTakeOff(chest);
            if ("Pitch40".equals(this.mode.getCurrentValue()) && mc.player.isFallFlying()) {
                this.pitch40();
            }
            return;
        }

        // Upstream Sigma loop: close the wings while rising or grounded (sneak then turns the module off), reopen
        // them as soon as the player falls again.
        if (mc.player.getDeltaMovement().y >= 0.08 || mc.player.onGround()) {
            if (mc.player.isFallFlying()) {
                mc.player.stopFallFlying();
            }
            if (MovementKeys.isPhysicallyDown(mc.options.keyShift) && mc.player.onGround()) {
                this.setEnabled(false);
            }
        } else {
            this.tryTakeOff(chest);
        }
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null || this.rocketAttached()) {
            return;
        }

        switch (this.mode.getCurrentValue()) {
            case "Control" -> this.moveControl(event);
            case "Sigma" -> this.moveSigma(event);
            default -> {
            }
        }
    }

    /** Holding jump fires a rocket straight up every {@link #ROCKET_INTERVAL} ticks (Sigma mode). */
    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null || !"Sigma".equals(this.mode.getCurrentValue())) {
            return;
        }

        boolean jumping = ((LivingEntityAccessor) mc.player).sigma$isJumping();
        if (this.rocketCounter == ROCKET_INTERVAL - 1) {
            this.useRocket();
        } else if (this.rocketCounter <= 0 && jumping) {
            this.rocketCounter = ROCKET_INTERVAL;
        }

        if (this.rocketCounter > 0) {
            event.setPitch(-90.0F);
        }

        if (!jumping) {
            this.rocketCounter = 0;
        }

        this.rocketCounter--;
    }

    private void moveSigma(EventMove event) {
        double speed = MovementUtil.getSmartSpeed();
        boolean ncp = this.getBooleanValueFromSettingName("NCP");
        if (!ncp && this.descending) {
            speed *= 2.5;
        }

        MoveEvents.setMotion(event, 0.0);
        if (!mc.player.isFallFlying()) {
            this.glideTicks = 0;
        } else {
            if (this.glideTicks > 0) {
                if (this.glideTicks > 7) {
                    MoveEvents.setMotion(event, speed * 6.3F);
                }

                Vec3 motion = mc.player.getDeltaMovement();
                mc.player.setDeltaMovement(motion.x, -0.071, motion.z);
                event.setY(-1.0001E-4F);
            }

            this.glideTicks++;
        }

        boolean jumping = ((LivingEntityAccessor) mc.player).sigma$isJumping();
        if (ncp) {
            if (MovementKeys.isPhysicallyDown(mc.options.keyShift)) {
                event.setY(-0.9F);
            }
        } else if (jumping) {
            event.setY(1.4F);
        } else if (this.descending) {
            event.setY(-1.4F);
        }
    }

    private void moveControl(EventMove event) {
        if (!mc.player.isFallFlying()) {
            return;
        }

        double vertical = this.getNumberValueBySettingName("Vertical speed");
        boolean jumping = ((LivingEntityAccessor) mc.player).sigma$isJumping();
        MoveEvents.setMotion(event, MovementUtil.isMoving() ? this.getNumberValueBySettingName("Speed") : 0.0);
        double y = jumping && !this.descending ? vertical : this.descending && !jumping ? -vertical : 0.0;
        event.setY(y);
        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, y, motion.z);
    }

    /** Dive at +40 until the glide is fast, then climb at -40 until it slows; the camera pitch steers the elytra. */
    private void pitch40() {
        Vec3 motion = mc.player.getDeltaMovement();
        double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (this.climbing && speed < 0.75) {
            this.climbing = false;
        } else if (!this.climbing && speed > 2.0) {
            this.climbing = true;
        }

        mc.player.setXRot(this.climbing ? -40.0F : 40.0F);
    }

    private void tryTakeOff(ItemStack chest) {
        if (!this.getBooleanValueFromSettingName("Auto take off") || mc.player.isFallFlying() || mc.player.onGround()
                || mc.player.isInLiquid() || !chest.has(DataComponents.GLIDER) || this.isWornOut(chest)
                || mc.player.getDeltaMovement().y >= 0.08) {
            return;
        }

        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        mc.player.startFallFlying();
    }

    private boolean isWornOut(ItemStack chest) {
        if (!chest.isDamageableItem()) {
            return false;
        }

        float left = (chest.getMaxDamage() - chest.getDamageValue()) * 100.0F / chest.getMaxDamage();
        return chest.nextDamageWillBreak() || left < this.getNumberValueBySettingName("Min durability");
    }

    private boolean rocketAttached() {
        return mc.player.isFallFlying()
                && !mc.level.getEntitiesOfClass(FireworkRocketEntity.class, mc.player.getBoundingBox().inflate(1.0)).isEmpty();
    }

    /**
     * Fires a rocket from the hotbar without visibly switching (upstream: held-item packet, use packet, held-item
     * packet). 26.x: select the slot, {@code gameMode.useItem} (sequence + rotation in the packet), select back; the
     * game mode re-sends the real slot next tick. The use packet carries the rotation, so the pitch is set to -90 for
     * the call to keep upstream's straight-up boost.
     */
    private void useRocket() {
        int slot = InvManagerUtil.getSlotWithMaxItemCount(Items.FIREWORK_ROCKET);
        if (slot < 0 || slot >= Inventory.getSelectionSize() || mc.gameMode == null || !mc.player.isFallFlying()) {
            return;
        }

        Inventory inventory = mc.player.getInventory();
        int previous = inventory.getSelectedSlot();
        float pitch = mc.player.getXRot();
        inventory.setSelectedSlot(slot);
        mc.player.setXRot(-90.0F);
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        mc.player.setXRot(pitch);
        inventory.setSelectedSlot(previous);
    }
}
