package com.mentalfrostbyte.compat;

import com.mentalfrostbyte.mixin.core.MouseHandlerPosAccessor;
import net.minecraft.client.MouseHandler;

/**
 * 26.4 (CR-B5-MC): {@code MouseHandler.xpos()/ypos()} became private fields. Same values as before: the cursor in
 * window pixels. The MC 26.4.1 codemod points {@code mouseHandler.xpos()} here.
 */
public final class MouseCompat {
    private MouseCompat() {
    }

    public static double xpos(MouseHandler handler) {
        return ((MouseHandlerPosAccessor) handler).sigma$xpos();
    }

    public static double ypos(MouseHandler handler) {
        return ((MouseHandlerPosAccessor) handler).sigma$ypos();
    }
}
