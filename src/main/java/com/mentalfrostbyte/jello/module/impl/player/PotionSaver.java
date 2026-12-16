package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Freezes your potion timers while you stand still. New module (module wave, player lane).
 * <p>While you stand still (no movement keys, on the ground, not moving, not using an item or mining) and have a
 * timed effect, your movement packets are not sent, and your own effect timers stop counting down on your screen
 * ({@code LivingEntityWaveMixin}). This saves the effects on servers that count them down with your movement packets
 * (1.8 servers, through the protocol translator). A current vanilla server counts effects down every tick whatever
 * you send, so there it only pauses your look and position updates until you move. "Only with effects" (default)
 * keeps the packets flowing when you have nothing to save.
 */
public class PotionSaver extends Module {
    private final BooleanSetting onlyWithEffects;
    private boolean saving;

    public PotionSaver() {
        super(ModuleCategory.PLAYER, "PotionSaver", "Freeze potion timers while standing still");
        this.registerSetting(this.onlyWithEffects = new BooleanSetting("Only with effects", "Only hold your movement packets while you have a timed effect", true));
    }

    /** True while the local player's effect timers should not count down. */
    public static boolean freezes(LivingEntity entity) {
        return entity == Minecraft.getInstance().player
                && ItemModuleUtil.findModule("PotionSaver") instanceof PotionSaver module && module.isEnabled() && module.saving;
    }

    @Override
    public void onDisable() {
        this.saving = false;
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        this.saving = this.isEnabled() && player != null && this.standingStill(player)
                && (!this.onlyWithEffects.getCurrentValue() || hasTimedEffect(player));
    }

    @EventTarget
    public void onSend(EventSendPacket event) {
        if (this.isEnabled() && this.saving && event.getPacket() instanceof ServerboundMovePlayerPacket) {
            event.setCancelled(true);
        }
    }

    private boolean standingStill(LocalPlayer player) {
        return player.onGround() && !player.isPassenger() && !player.isUsingItem() && !player.isFallFlying()
                && (mc.gameMode == null || !mc.gameMode.isDestroying())
                && !player.input.keyPresses.forward() && !player.input.keyPresses.backward()
                && !player.input.keyPresses.left() && !player.input.keyPresses.right() && !player.input.keyPresses.jump()
                && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-6
                && player.getX() == player.xo && player.getY() == player.yo && player.getZ() == player.zo;
    }

    private static boolean hasTimedEffect(LocalPlayer player) {
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (!effect.isInfiniteDuration() && effect.getDuration() > 0) {
                return true;
            }
        }
        return false;
    }
}
