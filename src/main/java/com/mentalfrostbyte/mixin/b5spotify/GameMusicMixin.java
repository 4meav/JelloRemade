package com.mentalfrostbyte.mixin.b5spotify;

import com.mentalfrostbyte.jello.music.spotify.client.GameMusicGuard;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.sounds.Music;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Holds Minecraft's own music (the menu and game soundtrack) while Spotify plays ({@link GameMusicGuard}). Only the
 * game's {@code MusicManager} is held: jukeboxes, note blocks and every other sound play as usual. Once Spotify pauses
 * or stops, the game picks its next song by its own timing.
 */
@Mixin(MusicManager.class)
public abstract class GameMusicMixin {
    @Shadow
    private SoundInstance currentMusic;

    @Shadow
    public abstract void stopPlaying();

    @Inject(method = "tick()V", at = @At("HEAD"), cancellable = true)
    private void sigma$holdForSpotify(CallbackInfo ci) {
        if (GameMusicGuard.holdGameMusic()) {
            if (this.currentMusic != null) {
                this.stopPlaying(); // once: stopping again each tick would keep pushing the next song back
            }
            ci.cancel();
        }
    }

    @Inject(method = "startPlaying(Lnet/minecraft/sounds/Music;)V", at = @At("HEAD"), cancellable = true)
    private void sigma$noStartForSpotify(Music music, CallbackInfo ci) {
        if (GameMusicGuard.holdGameMusic()) {
            ci.cancel();
        }
    }
}
