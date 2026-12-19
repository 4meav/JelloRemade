package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.module.impl.combat.util.PhysicalKeys;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * The movement keys the player really holds, and whether they are meant for the player character: not while a screen
 * takes the keyboard (typing W in chat) and not while they fly the Freecam camera. Client thread only.
 */
public final class MoveKeys {
    /** Keys held when a screen closed (or Freecam ended) were meant for it until they are let go. */
    private boolean leftOver;

    /** A movement, jump or sneak key is pressed to move the player. */
    public boolean moved() {
        return this.moved(anyDown(), taken());
    }

    /** @param taken a screen or the Freecam camera gets the keys now */
    boolean moved(boolean down, boolean taken) {
        if (taken) {
            this.leftOver = true;
            return false;
        }
        this.leftOver &= down;
        return down && !this.leftOver;
    }

    private static boolean anyDown() {
        Options o = Minecraft.getInstance().options;
        for (KeyMapping key : new KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift}) {
            if (PhysicalKeys.isDown(key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean taken() {
        CameraController camera = VisualsHooks.camera;
        return screenUp() || camera != null && camera.capturesMovement();
    }

    static boolean screenUp() {
        return Minecraft.getInstance().gui.screen() != null;
    }

    /** {@code key} is physically held and no screen has the keyboard: what the key mapping should say by itself. */
    static boolean held(KeyMapping key) {
        return !screenUp() && PhysicalKeys.isDown(key);
    }
}
