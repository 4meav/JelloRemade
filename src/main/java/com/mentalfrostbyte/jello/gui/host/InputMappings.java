package com.mentalfrostbyte.jello.gui.host;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * 1.16 {@code net.minecraft.client.util.InputMappings.isKeyDown(handle, glfwKey)} for ported GUI
 * code. The key is a GLFW key code; it is translated to the SDL scancode 26.3 polls.
 */
public final class InputMappings {
    private InputMappings() {
    }

    public static boolean isKeyDown(long window, int glfwKey) {
        int sdl = GLFW.toSdlKey(glfwKey);
        return sdl >= 0 && InputConstants.isKeyDown(sdl);
    }
}
