package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.jspecify.annotations.Nullable;

/**
 * The emote the local player is playing, and the camera's swing out to the front view and back. It bends the local
 * model; when the player has joined Jello Network, the emote's name is also passed to it ({@link RemoteCosmetics}). Moving, jumping, sneaking, attacking, using, getting hurt or
 * pressing any key stops it ({@link #keyPressed}); timed emotes end by themselves. Times are real time, so an emote
 * plays smoothly whatever the tick rate.
 */
public final class EmotePlayer {
    /** Seconds the camera takes to swing round, either way. */
    private static final float SWING = 0.55F;
    private static final EmotePose POSE = new EmotePose();

    private static @Nullable Emote current;
    private static long startNanos;
    private static long stopNanos = -1L;
    private static int lastHurtTime;

    /** The camera type before the emote, while the emote owns the camera (null: it doesn't). */
    private static @Nullable CameraType previousCamera;
    private static long swingInNanos = -1L;
    private static long swingOutNanos = -1L;

    private EmotePlayer() {
    }

    private static float seconds(long sinceNanos) {
        return (System.nanoTime() - sinceNanos) / 1.0E9F;
    }

    public static @Nullable Emote current() {
        return current;
    }

    /** Playing and not stopping. */
    public static boolean playing() {
        return current != null && stopNanos < 0L;
    }

    public static void play(Emote emote) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        current = emote;
        startNanos = System.nanoTime();
        stopNanos = -1L;
        lastHurtTime = player.hurtTime;
        RemoteCosmetics.emoteStarted(emote);

        if (VisualsHooks.camera != null) {
            // Freecam or FreeLook owns the camera: the emote plays without the swing.
            return;
        }
        if (previousCamera == null) {
            CameraType type = mc.options.getCameraType();
            if (type != CameraType.THIRD_PERSON_FRONT) {
                previousCamera = type;
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                swingInNanos = System.nanoTime();
                swingOutNanos = -1L;
            }
        } else if (swingOutNanos >= 0L) {
            // Swinging back already: turn round from where the camera is.
            float at = cameraSwing();
            swingOutNanos = -1L;
            swingInNanos = System.nanoTime() - (long) (inverseSmooth(Math.max(0.0F, at)) * SWING * 1.0E9F);
        }
    }

    /** Starts the fade out (and then the camera's swing back). */
    public static void stop() {
        if (current != null && stopNanos < 0L) {
            stopNanos = System.nanoTime();
            RemoteCosmetics.emoteStopped();
        }
    }

    /** A key went down with no screen open: anything but F1, F2 and the wheel's own key stops the emote. */
    public static void keyPressed(String keyName) {
        if (current == null || "key.keyboard.f1".equals(keyName) || "key.keyboard.f2".equals(keyName) || EmoteWheel.isWheelKey(keyName)) {
            return;
        }
        stop();
    }

    /** Client tick: the stop rules, the end of the emote and of the camera's swing back. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            current = null;
            previousCamera = null;
            return;
        }

        if (current != null) {
            if (stopNanos < 0L) {
                Options o = mc.options;
                boolean input = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown()
                        || o.keyShift.isDown() || o.keyAttack.isDown() || o.keyUse.isDown();
                boolean hurt = player.hurtTime > lastHurtTime;
                if (input || hurt || !player.isAlive() || player.isSleeping() || player.isSpectator()
                        || !current.loops() && seconds(startNanos) >= current.seconds) {
                    // A timed emote already eased out by its end: no second fade.
                    if (!current.loops() && seconds(startNanos) >= current.seconds) {
                        finish();
                    } else {
                        stop();
                    }
                }
                lastHurtTime = player.hurtTime;
            }
            if (current != null && stopNanos >= 0L && seconds(stopNanos) >= Emote.FADE_OUT) {
                finish();
            }
        }

        if (previousCamera != null) {
            if (mc.options.getCameraType() != CameraType.THIRD_PERSON_FRONT || VisualsHooks.camera != null) {
                // The player changed the view (F5) or a camera module took over: theirs now.
                previousCamera = null;
                swingInNanos = swingOutNanos = -1L;
            } else if (swingOutNanos >= 0L && seconds(swingOutNanos) >= SWING) {
                mc.options.setCameraType(previousCamera);
                previousCamera = null;
                swingInNanos = swingOutNanos = -1L;
            }
        }
    }

    private static void finish() {
        current = null;
        stopNanos = -1L;
        if (previousCamera != null && swingOutNanos < 0L) {
            float at = cameraSwing();
            float from = at < 0.0F ? 1.0F : at;
            // Swing back from wherever the swing in got to.
            swingOutNanos = System.nanoTime() - (long) ((1.0F - inverseSmooth(from)) * SWING * 1.0E9F);
            swingInNanos = -1L;
        }
    }

    /**
     * Where the camera is between the old view (0) and the front view (1) while it swings, or -1 when vanilla's
     * front view (or nothing of ours) applies.
     */
    public static float cameraSwing() {
        if (previousCamera == null) {
            return -1.0F;
        }
        if (swingOutNanos >= 0L) {
            float u = seconds(swingOutNanos) / SWING;
            return u >= 1.0F ? 0.0F : 1.0F - Emote.smooth(u);
        }
        if (swingInNanos >= 0L) {
            float u = seconds(swingInNanos) / SWING;
            return u >= 1.0F ? -1.0F : Emote.smooth(u);
        }
        return -1.0F;
    }

    /** The view the camera swings from and back to. */
    public static @Nullable CameraType swingFrom() {
        return previousCamera;
    }

    /** The inverse of {@link Emote#smooth} on 0..1 (a few Newton steps). */
    private static float inverseSmooth(float y) {
        float x = y;
        for (int i = 0; i < 6; i++) {
            float f = x * x * (3.0F - 2.0F * x) - y;
            float d = 6.0F * x * (1.0F - x);
            if (d < 1.0E-4F) {
                break;
            }
            x = Math.clamp(x - f / d, 0.0F, 1.0F);
        }
        return x;
    }

    /**
     * After vanilla's {@code HumanoidModel.setupAnim}: bends the model into the emote's frame when the state is the
     * local player's, a preview's or another Jello user's (those two play their own).
     */
    public static void apply(HumanoidModel<?> model, HumanoidRenderState state) {
        if (!CosmeticsClient.active()) {
            return;
        }
        CosmeticView view = CosmeticView.of(state);
        if (view == null) {
            return;
        }
        Emote emote;
        float time;
        float weight;
        if (view != CosmeticView.PLAYER) {
            emote = view.emote;
            time = view.emoteTime;
            weight = view.emoteWeight;
        } else {
            emote = current;
            if (emote == null) {
                return;
            }
            time = seconds(startNanos);
            weight = emote.weight(time);
            if (stopNanos >= 0L) {
                weight *= 1.0F - Emote.smooth(seconds(stopNanos) / Emote.FADE_OUT);
            }
        }
        if (emote == null || weight <= 0.0F) {
            return;
        }
        emote.frame(POSE, time);
        POSE.applyTo(model, weight);
    }
}
