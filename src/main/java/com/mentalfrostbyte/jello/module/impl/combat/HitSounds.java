package com.mentalfrostbyte.jello.module.impl.combat;

import com.mentalfrostbyte.jello.event.impl.game.EventRayTraceResult;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * When a player is hurt, plays extra hurt ("Hypixel") and/or critical sounds at the local player, pitched at
 * "Sound Pitch" plus up to 1. Settings as upstream.
 * <p>
 * 26.x: the server no longer sends a sound packet for player hurt (the client plays it from the damage event), so
 * the trigger is {@link ClientboundDamageEventPacket} for a player. The sounds play on the main thread (upstream
 * touched the level from the Netty thread).
 * <p>
 * "Kill Sound" (default Off) plays a sound when a player you attacked in the last {@link #KILL_WINDOW_TICKS} ticks
 * dies. The kill is read from the client's own view of that player (health at zero), so it needs no packet.
 */
public class HitSounds extends Module {
    private static final int KILL_WINDOW_TICKS = 200;
    private static final String[] KILL_SOUNDS = {"Off", "Orb", "Level Up", "Anvil", "Pling", "Bell", "Chime", "Thunder"};

    /** Entity id of a player you attacked -> game time of the attack. */
    private final Map<Integer, Long> attacked = new HashMap<>();

    public HitSounds() {
        super(ModuleCategory.COMBAT, "HitSounds", "Changes the player hurting sounds client side.");
        this.registerSetting(new BooleanSetting("Hypixel", "Replicate hypixel hit onDamage.", false));
        this.registerSetting(new BooleanSetting("Criticals", "Play critical sound onDamage.", false));
        this.registerSetting(new NumberSetting<Float>("Sound Pitch", "Reproduced sound pitch.", 1, 1, 4, 0.1f));
        this.registerSetting(new ModeSetting("Kill Sound", "Sound played when a player you recently hit dies.", "Off", KILL_SOUNDS));
    }

    @Override
    public void onDisable() {
        this.attacked.clear();
        super.onDisable();
    }

    @EventTarget
    public void onAttack(EventRayTraceResult event) {
        if (event.isHovering() && !event.cancelled && event.getEntity() instanceof Player target && mc.level != null) {
            this.attacked.put(target.getId(), mc.level.getGameTime());
        }
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (this.attacked.isEmpty() || mc.level == null || mc.player == null) {
            return;
        }
        long now = mc.level.getGameTime();
        Iterator<Map.Entry<Integer, Long>> iterator = this.attacked.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, Long> entry = iterator.next();
            Entity entity = mc.level.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity living) || now - entry.getValue() > KILL_WINDOW_TICKS) {
                iterator.remove();
            } else if (living.isDeadOrDying()) {
                iterator.remove();
                this.playKillSound();
            }
        }
    }

    private void playKillSound() {
        SoundEvent sound = switch (this.getStringSettingValueByName("Kill Sound")) {
            case "Orb" -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case "Level Up" -> SoundEvents.PLAYER_LEVELUP;
            case "Anvil" -> SoundEvents.ANVIL_LAND;
            case "Pling" -> SoundEvents.NOTE_BLOCK_PLING.value();
            case "Bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "Chime" -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case "Thunder" -> SoundEvents.LIGHTNING_BOLT_THUNDER;
            default -> null;
        };
        if (sound != null) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), sound, SoundSource.PLAYERS, 1.0F, 1.0F, false);
        }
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
