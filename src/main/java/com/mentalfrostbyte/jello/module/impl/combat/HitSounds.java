package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * When a player is hurt, plays extra hurt ("Hypixel") and/or critical sounds at the local player, pitched at
 * "Sound Pitch" plus up to 1. Settings as upstream.
 * <p>
 * 26.x: the server no longer sends a sound packet for player hurt (the client plays it from the damage event), so
 * the trigger is {@link ClientboundDamageEventPacket} for a player. The sounds play on the main thread (upstream
 * touched the level from the Netty thread).
 */
// Ported; remove once lane A's event hooks and lane D's facade bodies are in and it is verified in game.
@InDevelopment
public class HitSounds extends Module {
    public HitSounds() {
        super(ModuleCategory.COMBAT, "HitSounds", "Changes the player hurting sounds client side.");
        this.registerSetting(new BooleanSetting("Hypixel", "Replicate hypixel hit onDamage.", false));
        this.registerSetting(new BooleanSetting("Criticals", "Play critical sound onDamage.", false));
        this.registerSetting(new NumberSetting<Float>("Sound Pitch", "Reproduced sound pitch.", 1, 1, 4, 0.1f));
    }

    @EventTarget
    @LowerPriority
    public void onReceivePacket(EventReceivePacket event) {
        if (event.cancelled || !(event.getPacket() instanceof ClientboundDamageEventPacket packet)) {
            return;
        }
        mc.execute(() -> this.onDamage(packet.entityId()));
    }

    private void onDamage(int entityId) {
        if (!this.isEnabled() || mc.level == null || mc.player == null) {
            return;
        }
        Entity entity = mc.level.getEntity(entityId);
        if (!(entity instanceof Player)) {
            return;
        }
        if (this.getBooleanValueFromSettingName("Hypixel")) {
            this.playTwice(SoundEvents.PLAYER_HURT);
        }
        if (this.getBooleanValueFromSettingName("Criticals")) {
            this.playTwice(SoundEvents.PLAYER_ATTACK_CRIT);
        }
    }

    private void playTwice(SoundEvent sound) {
        float basePitch = this.getNumberValueBySettingName("Sound Pitch");
        for (int i = 0; i < 2; i++) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), sound, SoundSource.PLAYERS,
                    1.0F, (float) (basePitch + Math.random()), false);
        }
    }
}
