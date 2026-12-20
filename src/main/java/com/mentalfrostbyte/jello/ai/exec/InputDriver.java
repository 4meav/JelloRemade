package com.mentalfrostbyte.jello.ai.exec;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;

/**
 * Presses the movement keys and turns the camera for Jello AI (plan 3.5), the same way AutoWalk and guide mode do:
 * through the key mappings, so movement is vanilla movement. The intent's world direction becomes W/A/S/D for the
 * current look. Toggle sneak, sprint and use are respected (setting such a key down flips it). Client thread only.
 */
public final class InputDriver {
    /** A driver holds the movement keys now: the key mappings are Jello AI's, not the player's (Freecam asks). */
    private static boolean moves;

    private boolean driving;
    private boolean shiftBefore;
    private boolean sprintBefore;
    private boolean useBefore;

    /** Turns to (yaw, pitch) and presses the keys for {@code intent}. */
    public void drive(LocalPlayer player, Intent intent, float yaw, float pitch) {
        Options o = this.take();
        moves = true;
        player.setYRot(yaw);
        player.setXRot(pitch);
        boolean forward = false;
        boolean back = false;
        boolean left = false;
        boolean right = false;
        if (intent.moving()) {
            float rel = Aim.wrap(intent.moveYaw - yaw);
            forward = Math.abs(rel) < 67.5f;
            back = Math.abs(rel) > 112.5f;
            left = rel < -22.5f && rel > -157.5f;
            right = rel > 22.5f && rel < 157.5f;
        }
        o.keyUp.setDown(forward);
        o.keyDown.setDown(back);
        o.keyLeft.setDown(left);
        o.keyRight.setDown(right);
        o.keyJump.setDown(intent.jump);
        set(o.keyShift, intent.sneak, o.toggleCrouch());
        set(o.keySprint, intent.sprint && forward && !back, o.toggleSprint());
    }

    /** In a boat: the keys turn and drive the boat, wherever the player looks. */
    public void row(LocalPlayer player, float yaw, float pitch, boolean forward, boolean left, boolean right) {
        Options o = this.take();
        moves = true;
        player.setYRot(yaw);
        player.setXRot(pitch);
        o.keyUp.setDown(forward);
        o.keyDown.setDown(false);
        o.keyLeft.setDown(left);
        o.keyRight.setDown(right);
        o.keyJump.setDown(false);
        set(o.keyShift, false, o.toggleCrouch());
        set(o.keySprint, false, o.toggleSprint());
    }

    /** The keys are Jello AI's from here on; remembers what the toggles were. */
    private Options take() {
        Options o = Minecraft.getInstance().options;
        if (!this.driving) {
            this.driving = true;
            this.shiftBefore = o.keyShift.isDown();
            this.sprintBefore = o.keySprint.isDown();
            this.useBefore = o.keyUse.isDown();
        }
        return o;
    }

    /** Holds or lets go of the use key (eating). */
    public void use(boolean down) {
        Options o = this.take();
        set(o.keyUse, down, o.toggleUse());
    }

    /** Lets go: every key goes back to what the player holds (toggles to what they were); up while a screen is open. */
    public void release() {
        if (!this.driving) {
            return;
        }
        this.driving = false;
        moves = false;
        Options o = Minecraft.getInstance().options;
        for (KeyMapping key : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump}) {
            key.setDown(MoveKeys.held(key));
        }
        set(o.keyShift, o.toggleCrouch().get() ? this.shiftBefore : MoveKeys.held(o.keyShift), o.toggleCrouch());
        set(o.keySprint, o.toggleSprint().get() ? this.sprintBefore : MoveKeys.held(o.keySprint), o.toggleSprint());
        set(o.keyUse, o.toggleUse().get() ? this.useBefore : MoveKeys.held(o.keyUse), o.toggleUse());
    }

    /** Jello AI holds the movement keys: what the key mappings say is its walk, not what the player presses. */
    public static boolean moves() {
        return moves;
    }

    public boolean driving() {
        return this.driving;
    }

    /** Sets a key that may be in toggle mode, where setting it down flips it and setting it up does nothing. */
    static void set(KeyMapping key, boolean down, OptionInstance<Boolean> toggle) {
        if (key.isDown() == down) {
            return;
        }
        key.setDown(toggle.get() || down);
    }
}
