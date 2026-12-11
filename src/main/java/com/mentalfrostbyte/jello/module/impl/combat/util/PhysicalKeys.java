package com.mentalfrostbyte.jello.module.impl.combat.util;

import com.mentalfrostbyte.mixin.combat.KeyMappingAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;

/**
 * Whether a key mapping's bound key is physically held, for modules that press a key for a tick and then hand it back
 * (upstream: {@code InputMappings.isKeyDown(window, keyCode)}).
 * <p>
 * 26.x reads input through SDL: keyboard values are SDL scancodes ({@code InputConstants.isKeyDown} indexes
 * {@code SDL_GetKeyboardState}, as {@code KeyMapping.setAll} does); mouse values are SDL button numbers
 * (left = 1). The mouse branch is unverified.
 */
public final class PhysicalKeys {
    private PhysicalKeys() {
    }

    public static boolean isDown(KeyMapping mapping) {
        InputConstants.Key key = ((KeyMappingAccessor) mapping).sigmaCombat$getKey();
        int value = key.getValue();
        if (value < 0) {
            return false;
        }
        return switch (key.getType()) {
            case KEYBOARD -> InputConstants.isKeyDown(value);
            case MOUSE -> value > 0 && value <= 32
                    && (SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null) & (1 << (value - 1))) != 0;
        };
    }
}
