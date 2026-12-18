package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.HotbarUse;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Port of upstream {@code movement/ElytraFly}, extended for Meteor parity (07 §B.3).
 * <ul>
 *   <li><b>Jello</b> (default, upstream behavior; named "Sigma" until the Jello rename, saved values fall back to it): auto take-off when falling, flat glide at 6.3x walk speed after 7
 *       flying ticks, sneak descends (NCP) / jump and sneak climb and descend (non-NCP), holding jump fires a rocket
 *       straight up every 65 ticks.</li>
 *   <li><b>Control</b>: hover in place, fly along the input at "Speed", jump/sneak for "Vertical speed".</li>
 *   <li><b>Pitch40</b>: hands-free climbing glide: dive at +40 degrees until fast, climb at -40 until slow.</li>
 *   <li><b>Packet</b>: Control's movement, but the wings open only on the server: START_FALL_FLYING goes out while
 *       the synced glide flag is down (never while it is up: a 26.x server treats a repeat as "stop"), retried every
 *       {@value #PACKET_RETRY} ticks until the server echoes it. Works straight from a jump, no fall needed.</li>
 *   <li><b>Bounce</b>: hold forward to bounce along the ground: jump at once on landing, sprint, open the wings
 *       right after each jump and hold "Bounce pitch", so each landing keeps the glide's speed and the next sprint
 *       jump adds to it.</li>
 *   <li><b>Assist</b> (module wave, movement lane; the "Elytra boost, recast, autopilot" helpers): vanilla gliding with
 *       helpers. "Auto take off" re-opens the wings whenever they close mid-air (the recast). "Auto boost" fires a
 *       rocket from the offhand or hotbar when the glide drops below "Boost below". "Autopilot" holds "Cruise height"
 *       by setting the pitch, diving to pick up speed when the glide gets too slow. Settings on this module rather
 *       than a new one, since take-off, rockets and the durability guard are already here.</li>
 * </ul>
 * 26.x changes: take-off is {@code ServerboundPlayerCommandPacket.START_FALL_FLYING} + {@code startFallFlying()};
 * upstream accumulated firework boost from {@code SEntityVelocityPacket}s that 26.x no longer sends for attached
 * rockets (the client simulates the boost), so Jello/Control simply yield to vanilla while a rocket is attached.
 * Upstream non-NCP sneak climbed (an inverted branch); it descends here.
 * <p>Elytra exist from 1.9: enabling it in a world on an older server (ViaFabricPlus) says so and turns it off.
 */
public class ElytraFly extends Module {
    private static final int ROCKET_INTERVAL = 65;
    private static final int PACKET_RETRY = 10;
    /** Assist: ticks between auto boosts, so a rocket that is still spawning is not followed by a second one. */
    private static final int BOOST_COOLDOWN = 20;

    private final ModeSetting mode;
    private int glideTicks;
    private int rocketCounter;
    private boolean descending;
    private boolean climbing;
    private boolean packetGliding;
    private int packetCooldown;
    private boolean bouncing;
    private int boostCooldown;

    public ElytraFly() {
        super(ModuleCategory.MOVEMENT, "ElytraFly", "Better elytra flying");
        this.registerSetting(new BooleanSetting("NCP", "Bypass NCP", true));
        this.registerSetting(this.mode = new ModeSetting("Mode", "How to fly", 0, "Jello", "Control", "Pitch40", "Packet", "Bounce", "Assist"));
        this.registerSetting(new NumberSetting<>("Speed", "Control: horizontal speed", 1.8F, 0.1F, 5.0F, 0.1F)
                .setHidden(() -> !this.isControlled()));
        this.registerSetting(new NumberSetting<>("Vertical speed", "Control: climb and descend speed", 1.0F, 0.1F, 3.0F, 0.1F)
                .setHidden(() -> !this.isControlled()));
        this.registerSetting(new NumberSetting<>("Bounce pitch", "Bounce: pitch held while bouncing", 80.0F, 0.0F, 90.0F, 1.0F)
                .setHidden(() -> !"Bounce".equals(this.mode.getCurrentValue())));
        this.registerSetting(new BooleanSetting("Auto boost", "Assist: fire a rocket when the glide gets slow", true)
                .setHidden(() -> !this.isAssist()));
        this.registerSetting(new NumberSetting<>("Boost below", "Assist: boost below this speed (blocks per tick)", 1.0F, 0.2F, 2.5F, 0.1F)
                .setHidden(() -> !this.isAssist() || !this.getBooleanValueFromSettingName("Auto boost")));
        this.registerSetting(new BooleanSetting("Autopilot", "Assist: hold the cruise height", false)
                .setHidden(() -> !this.isAssist()));
        this.registerSetting(new NumberSetting<>("Cruise height", "Assist: height the autopilot holds", 200.0F, -60.0F, 320.0F, 5.0F)
                .setHidden(() -> !this.isAssist() || !this.getBooleanValueFromSettingName("Autopilot")));
        this.registerSetting(new BooleanSetting("Auto take off", "Open the elytra automatically when falling", true));
        this.registerSetting(new NumberSetting<>("Min durability", "Stop flying below this elytra durability (%)", 5.0F, 0.0F, 50.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        if (mc.player != null && !MovementVersions.hasElytra(ViaCompat.targetVersion())) {
            if (Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send("ElytraFly", JelloText.t("modtext.elytrafly.needsVersion", "Elytras need a 1.9+ server"));
            }
            this.setEnabled(false);
            return;
        }
        this.glideTicks = 0;
        this.rocketCounter = 0;
        this.climbing = false;
        this.packetGliding = false;
        this.packetCooldown = 0;
        this.bouncing = false;
        this.boostCooldown = 0;
        if (mc.player != null && mc.player.onGround() && "Jello".equals(this.mode.getCurrentValue())) {
            Vec3 motion = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(motion.x, 0.3994F, motion.z);
        }
    }

    /** Sneak drives "descend" instead of crouching while gliding (upstream released the sneak key every tick). */
    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        this.descending = event.sneaking;
        if (mc.player == null) {
            return;
        }

        if (mc.player.isFallFlying()) {
            event.sneaking = false;
        }

        this.bouncing = "Bounce".equals(this.mode.getCurrentValue()) && event.forward > 0.0F && !mc.player.isInLiquid()
                && this.isUsable(mc.player.getItemBySlot(EquipmentSlot.CHEST));
        if (this.bouncing) {
            event.jumping = true;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (!"Packet".equals(this.mode.getCurrentValue())) {
            this.packetGliding = false;
        }

        // Durability guard: hand control back to vanilla gliding (never close the wings mid-air) and say why.
        if ((mc.player.isFallFlying() || this.packetGliding) && this.isWornOut(chest)) {
            if (Client.getInstance().notificationManager != null) {
                Client.getInstance().notificationManager.send("ElytraFly", JelloText.t("modtext.elytrafly.durabilityLow", "Elytra durability low, disabled"));
            }
            this.setEnabled(false);
            return;
        }

        switch (this.mode.getCurrentValue()) {
            case "Jello" -> {
            }
            case "Packet" -> {
                this.packetTick(chest);
                return;
            }
            case "Bounce" -> {
                this.bounceTick();
                return;
            }
            default -> {
                this.tryTakeOff(chest);
                if ("Pitch40".equals(this.mode.getCurrentValue()) && mc.player.isFallFlying()) {
                    this.pitch40();
                } else if (this.isAssist() && mc.player.isFallFlying()) {
                    this.assistTick();
                }
                return;
            }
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
            case "Control" -> {
                if (mc.player.isFallFlying()) {
                    this.moveControl(event);
                }
            }
            case "Packet" -> {
                if (this.packetGliding) {
                    this.moveControl(event);
                }
            }
            case "Jello" -> this.moveSigma(event);
            default -> {
            }
        }
    }

    /** Holding jump fires a rocket straight up every {@link #ROCKET_INTERVAL} ticks (Jello mode). */
    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.player == null || !"Jello".equals(this.mode.getCurrentValue())) {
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

        MovementUtil.setMotion(event, 0.0);
        if (!mc.player.isFallFlying()) {
            this.glideTicks = 0;
        } else {
            if (this.glideTicks > 0) {
                if (this.glideTicks > 7) {
                    MovementUtil.setMotion(event, speed * 6.3F);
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
        double vertical = this.getNumberValueBySettingName("Vertical speed");
        boolean jumping = ((LivingEntityAccessor) mc.player).sigma$isJumping();
        MovementUtil.setMotion(event, MovementUtil.isMoving() ? this.getNumberValueBySettingName("Speed") : 0.0);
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

    /**
     * Assist: rocket when slow (one at a time), and with "Autopilot" pitch towards the cruise height: up to 30 degrees
     * up below it, up to 20 down above it, and 10 down whenever the glide is about to stall.
     */
    private void assistTick() {
        Vec3 motion = mc.player.getDeltaMovement();
        double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (this.boostCooldown > 0) {
            this.boostCooldown--;
        }

        if (this.getBooleanValueFromSettingName("Auto boost") && speed < this.getNumberValueBySettingName("Boost below")
                && this.boostCooldown == 0 && !this.rocketAttached() && HotbarUse.use(Items.FIREWORK_ROCKET, Float.NaN)) {
            this.boostCooldown = BOOST_COOLDOWN;
        }

        if (this.getBooleanValueFromSettingName("Autopilot")) {
            double below = this.getNumberValueBySettingName("Cruise height") - mc.player.getY();
            float pitch = MthCompat.clamp((float) (-below * 4.0), -30.0F, 20.0F);
            if (speed < 0.5 && !this.rocketAttached()) {
                pitch = Math.max(pitch, 10.0F);
            }

            mc.player.setXRot(pitch);
        }
    }

    /** Keeps the server's glide flag up while airborne; the client's flag only follows the server's echo. */
    private void packetTick(ItemStack chest) {
        this.packetGliding = !mc.player.onGround() && !mc.player.isInLiquid() && !mc.player.getAbilities().flying
                && this.isUsable(chest);
        if (!this.packetGliding || mc.player.isFallFlying()) {
            this.packetCooldown = 0;
            return;
        }

        if (this.packetCooldown-- <= 0) {
            this.sendStartFallFlying();
            this.packetCooldown = PACKET_RETRY;
        }
    }

    private void bounceTick() {
        if (!this.bouncing) {
            return;
        }

        mc.player.setSprinting(true);
        mc.player.setXRot(this.getNumberValueBySettingName("Bounce pitch"));
        if (mc.player.onGround()) {
            ((LivingEntityAccessor) mc.player).sigma$setNoJumpDelay(0);
        } else if (!mc.player.isFallFlying()) {
            this.startGlide();
        }
    }

    private void tryTakeOff(ItemStack chest) {
        if (!this.getBooleanValueFromSettingName("Auto take off") || mc.player.isFallFlying() || mc.player.onGround()
                || mc.player.isInLiquid() || !this.isUsable(chest) || mc.player.getDeltaMovement().y >= 0.08) {
            return;
        }

        this.startGlide();
    }

    private void startGlide() {
        this.sendStartFallFlying();
        mc.player.startFallFlying();
    }

    private void sendStartFallFlying() {
        mc.getConnection().send(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
    }

    private boolean isAssist() {
        return "Assist".equals(this.mode.getCurrentValue());
    }

    private boolean isControlled() {
        String mode = this.mode.getCurrentValue();
        return "Control".equals(mode) || "Packet".equals(mode);
    }

    private boolean isUsable(ItemStack chest) {
        return chest.has(DataComponents.GLIDER) && !this.isWornOut(chest);
    }

    private boolean isWornOut(ItemStack chest) {
        if (!chest.isDamageableItem()) {
            return false;
        }

        float left = (chest.getMaxDamage() - chest.getDamageValue()) * 100.0F / chest.getMaxDamage();
        return chest.nextDamageWillBreak() || left < this.getNumberValueBySettingName("Min durability");
    }

    /** The hotbar slot holding the most rockets, or -1. */
    private int findRocketSlot() {
        int best = -1;
        int bestCount = 0;
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.is(Items.FIREWORK_ROCKET) && stack.getCount() > bestCount) {
                best = i;
                bestCount = stack.getCount();
            }
        }

        return best;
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
        int slot = this.findRocketSlot();
        if (slot < 0 || mc.gameMode == null || !mc.player.isFallFlying()) {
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
