package com.mentalfrostbyte.jello.module.impl.movement.util;

import com.mentalfrostbyte.mixin.movement.KeyMappingAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Key-state helpers shared by lane M2 modules (upstream {@code KeyBinding.setPressed} / raw {@code glfwGetKey}).
 */
public final class MovementKeys {
    private MovementKeys() {
    }

    /**
     * The physical state of a mapping's bound key, ignoring what modules set. Mirrors vanilla {@code KeyMapping.setAll}.
     * Mouse-bound mappings read false.
     */
    public static boolean isPhysicallyDown(KeyMapping key) {
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
        return bound.getType() == InputConstants.Type.KEYBOARD && bound != InputConstants.UNKNOWN && InputConstants.isKeyDown(bound.getValue());
    }

    /** Sets the down state without {@code ToggleKeyMapping}'s toggle flip (upstream {@code setPressed}). */
    public static void setDown(KeyMapping key, boolean down) {
        ((KeyMappingAccessor) key).sigma$setDownRaw(down);
    }

    /** Gives the key back to the keyboard (onDisable of modules that held it). */
    public static void release(KeyMapping key) {
        setDown(key, isPhysicallyDown(key));
    }
}
