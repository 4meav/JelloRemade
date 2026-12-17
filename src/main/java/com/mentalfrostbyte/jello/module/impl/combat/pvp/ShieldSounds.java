package com.mentalfrostbyte.jello.module.impl.combat.pvp;

import com.mentalfrostbyte.jello.event.impl.game.action.EventClick;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Shield Sounds (PvP): clearer sounds when a shield blocks a hit or gets disabled. 26.3 plays both from the server at
 * the shield holder's feet ({@code BlocksAttacks.onBlocked} and {@code disable}), with a random pitch, so in a fight
 * they are easy to miss. For your own shield, and for the shield of whoever you hit in the last second and a half,
 * this plays the chosen sound straight into your ears (no distance fade or direction) at a steady pitch, a little
 * higher for theirs than for yours, and by default drops vanilla's copy so it is not heard twice. Other players'
 * shields sound as usual. Client-side only: the server's sound packet is the trigger, nothing is sent.
 */
public class ShieldSounds extends Module {
    /** How long after a hit the target's shield sounds count as "your hits", in nanoseconds. */
    private static final long HIT_WINDOW = 1_500_000_000L;

    private final BooleanSetting yours;
    private final BooleanSetting theirs;
    private final ModeSetting blockSound;
    private final ModeSetting disableSound;
    private final NumberSetting<Float> volume;
    private final BooleanSetting replace;

    /** Snapshots for the Netty thread, refreshed every tick. */
    private volatile @Nullable Vec3 playerPos;
    private volatile @Nullable Vec3 targetPos;
    private int targetId = -1;
    private long hitNanos;

    public ShieldSounds() {
        super(ModuleCategory.COMBAT, "Shield Sounds", "Clearer sounds when a shield blocks or breaks");
        this.registerSetting(this.yours = new BooleanSetting("Your Shield", "When your shield blocks or gets disabled", true));
        this.registerSetting(this.theirs = new BooleanSetting("Your Hits", "When the one you hit blocks or has their shield disabled", true));
        this.registerSetting(this.blockSound = new ModeSetting("Block Sound", "The sound for a blocked hit", "Shield", "Shield", "Anvil", "Bell"));
        this.registerSetting(this.disableSound = new ModeSetting("Disable Sound", "The sound for a disabled shield", "Shield Break", "Shield Break", "Item Break", "Bass"));
        this.registerSetting(this.volume = new NumberSetting<Float>("Volume", "How loud, in percent", 80.0F, 10.0F, 100.0F, 5.0F));
        this.registerSetting(this.replace = new BooleanSetting("Replace Vanilla", "Drop the game's own copy of the sound", true));
    }

    @Override
    public void onDisable() {
        this.forget();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.forget();
    }

    private void forget() {
        this.playerPos = null;
        this.targetPos = null;
        this.targetId = -1;
    }

    @EventTarget
    public void onClick(EventClick event) {
        if (event.getButton() != EventClick.Button.LEFT || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        if (mc.crosshairPickEntity instanceof LivingEntity target && target != mc.player) {
            this.targetId = target.getId();
            this.hitNanos = System.nanoTime();
            this.targetPos = target.position();
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            this.forget();
            return;
        }
        this.playerPos = mc.player.position();
        Entity target = this.targetId >= 0 && System.nanoTime() - this.hitNanos < HIT_WINDOW ? mc.level.getEntity(this.targetId) : null;
        this.targetPos = target != null ? target.position() : null;
    }

    /** Netty thread: only reads the snapshots; the sound itself is played on the main thread. */
    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (!(event.getPacket() instanceof ClientboundSoundPacket packet)) {
            return;
        }
        SoundEvent sound = packet.getSound().value();
        boolean blocked = sound == SoundEvents.SHIELD_BLOCK.value();
        if (!blocked && sound != SoundEvents.SHIELD_BREAK.value()) {
            return;
        }

        Vec3 at = new Vec3(packet.getX(), packet.getY(), packet.getZ());
        Vec3 player = this.playerPos;
        Vec3 target = this.targetPos;
        boolean mine = this.yours.getCurrentValue() && player != null && at.distanceToSqr(player) < 1.5 * 1.5;
        boolean hit = !mine && this.theirs.getCurrentValue() && target != null && at.distanceToSqr(target) < 2.0 * 2.0;
        if (!mine && !hit) {
            return;
        }

        if (this.replace.getCurrentValue()) {
            event.setCancelled(true);
        }
        float pitch = mine ? 0.9F : 1.15F;
        mc.execute(() -> this.play(blocked, pitch));
    }

    private void play(boolean blocked, float pitch) {
        SoundEvent sound = blocked ? this.blockSound(this.blockSound.getCurrentValue()) : this.disableSound(this.disableSound.getCurrentValue());
        float volume = Math.max(0.0F, Math.min(1.0F, this.volume.getCurrentValue() / 100.0F));
        mc.getSoundManager().play(new SimpleSoundInstance(sound.location(), SoundSource.PLAYERS, volume, pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0.0, 0.0, 0.0, true));
    }

    private SoundEvent blockSound(String mode) {
        return switch (mode) {
            case "Anvil" -> SoundEvents.ANVIL_LAND;
            case "Bell" -> value(SoundEvents.NOTE_BLOCK_BELL);
            default -> value(SoundEvents.SHIELD_BLOCK);
        };
    }

    private SoundEvent disableSound(String mode) {
        return switch (mode) {
            case "Item Break" -> value(SoundEvents.ITEM_BREAK);
            case "Bass" -> value(SoundEvents.NOTE_BLOCK_BASS);
            default -> value(SoundEvents.SHIELD_BREAK);
        };
    }

    private static SoundEvent value(Holder<SoundEvent> holder) {
        return holder.value();
    }
}
