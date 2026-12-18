package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.compat.SoundCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * The ping sounds, Jello's own: a pop for a party ping, two higher pops for Danger, one lower pop for Help, and the
 * click for the player's own pings and On my way. Quieter with distance; the volume is Orbit › Pings' slider.
 */
public final class PingSounds {
    private static final Identifier POP = Identifier.fromNamespaceAndPath("sigma", "ui.pop");
    private static final Identifier CLICK = Identifier.fromNamespaceAndPath("sigma", "ui.click");
    /** The second Danger pop, a tick or two after the first. */
    private static long echoAt;
    private static float echoVolume;

    private PingSounds() {
    }

    /** A party member's ping, {@code distance} blocks away (negative: somewhere else). */
    public static void party(PingKind kind, double distance) {
        if (!PingOptions.sound()) {
            return;
        }

        float volume = volume(distance);
        switch (kind) {
            case DANGER -> {
                play(POP, 1.35F, volume);
                echoAt = System.currentTimeMillis() + 90L;
                echoVolume = volume;
            }
            case HELP -> play(POP, 0.75F, volume);
            case OMW -> play(CLICK, 1.0F, volume);
            default -> play(POP, 1.0F, volume);
        }
    }

    /** The player's own ping, update or take-back. */
    public static void own() {
        if (PingOptions.sound()) {
            play(CLICK, 1.0F, PingOptions.volume());
        }
    }

    /** Plays the second Danger pop when it is due; called every client tick. */
    public static void tick() {
        if (echoAt != 0 && System.currentTimeMillis() >= echoAt) {
            echoAt = 0;
            play(POP, 1.5F, echoVolume);
        }
    }

    /** Full volume up to 32 blocks, falling to 40% at 256 and beyond. */
    static float volume(double distance) {
        float k = distance < 0 ? 0.6F : (float) Math.max(0.4, 1.0 - Math.max(0.0, distance - 32.0) / 224.0 * 0.6);
        return PingOptions.volume() * k;
    }

    private static void play(Identifier id, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (volume <= 0.01F || mc.getSoundManager().getSoundEvent(id) == null) {
            return;
        }
        mc.getSoundManager().play(SoundCompat.ui(SoundEvent.createVariableRangeEvent(id), pitch, volume));
    }
}
