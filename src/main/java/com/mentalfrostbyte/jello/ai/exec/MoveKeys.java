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
    /** Who gets the movement keys while Freecam may be on. */
    public enum Share {
        /** No Freecam camera takes them: the key mappings move the player, whoever presses them. */
        PLAYER,
        /** Freecam alone: the key mappings fly the camera and the player stands still. */
        CAMERA,
        /** Freecam while Jello AI walks: the mappings walk the player, the keys really held fly the camera. */
        BOTH
    }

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
        return screenUp() || share() != Share.PLAYER;
    }

    /** Who gets the movement keys now. */
    public static Share share() {
        CameraController camera = VisualsHooks.camera;
        return share(camera != null && camera.capturesMovement(), InputDriver.moves());
    }

    static Share share(boolean cameraFlies, boolean aiWalks) {
        return !cameraFlies ? Share.PLAYER : aiWalks ? Share.BOTH : Share.CAMERA;
    }

    static boolean screenUp() {
        return Minecraft.getInstance().gui.screen() != null;
    }

    /**
     * Flies the Freecam camera for one tick with the keys the player holds, while the key mappings walk the player for
     * Jello AI. A screen keeps the keys, as it does for Freecam alone.
     */
    public static void fly(CameraController camera) {
        Options o = Minecraft.getInstance().options;
        camera.tick(held(o.keyUp), held(o.keyDown), held(o.keyLeft), held(o.keyRight), held(o.keyJump), held(o.keyShift));
    }

    /** {@code key} is physically held and no screen has the keyboard: what the key mapping should say by itself. */
    static boolean held(KeyMapping key) {
        return !screenUp() && PhysicalKeys.isDown(key);
    }
}
