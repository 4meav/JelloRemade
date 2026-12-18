package com.mentalfrostbyte.compat;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/**
 * 26.4 (CR-B5-MC): {@code SimpleSoundInstance.forUI} takes only a {@code Holder<SoundEvent>}. These keep the 26.3
 * overloads, with 26.3's default UI volume of 0.25. The MC 26.4.1 codemod ({@code tools/mc264/codemod.py}) points
 * {@code SimpleSoundInstance.forUI(...)} calls here.
 */
public final class SoundCompat {
    private static final float DEFAULT_VOLUME = 0.25F;

    private SoundCompat() {
    }

    public static SimpleSoundInstance ui(Holder<SoundEvent> sound, float pitch, float volume) {
        return SimpleSoundInstance.forUI(sound, pitch, volume);
    }

    public static SimpleSoundInstance ui(SoundEvent sound, float pitch, float volume) {
        return ui(Holder.direct(sound), pitch, volume);
    }

    public static SimpleSoundInstance ui(Holder<SoundEvent> sound, float pitch) {
        return ui(sound, pitch, DEFAULT_VOLUME);
    }

    public static SimpleSoundInstance ui(SoundEvent sound, float pitch) {
        return ui(sound, pitch, DEFAULT_VOLUME);
    }
}
