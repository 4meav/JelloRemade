package com.mentalfrostbyte.jello.event.impl.game.action;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.core.BlockPos;

/**
 * A key or mouse-button press with no screen open (mouse buttons arrive as small key codes). Cancel returns before
 * vanilla handling, so key mappings do not see the press.
 */
public class EventKeyPress extends CancellableEvent {
    private final int key;
    private final boolean pressed;
    private final BlockPos blockPos;

    public EventKeyPress(int key, boolean pressed, BlockPos blockPos) {
        this.key = key;
        this.pressed = pressed;
        this.blockPos = blockPos;
    }

    public int getKey() {
        return this.key;
    }

    /**
     * True when this is a key <b>repeat</b> (the old GLFW_REPEAT action), not "is down".
     */
    public boolean isPressed() {
        return this.pressed;
    }

    /**
     * Only set by synthetic events (Nuker, MinerTracker); null for real input.
     */
    public BlockPos getBlockPos() {
        return this.blockPos;
    }
}
