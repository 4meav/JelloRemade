package com.mentalfrostbyte.jello.optivisuals;

import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FluidState;

/**
 * Visuals, Clear water (lane M3): the water surface is more see-through and the fog under water ends further away.
 * Water's light opacity stays vanilla's (the server's light data would fight a client-side change), so deep water is
 * as dark as before; only the surface and the fog change.
 */
public final class ClearWater {
    /** The surface's alpha: vanilla's water tint is opaque (the texture itself is about 70% opaque). */
    private static final int SURFACE_ALPHA = 0x8C;
    /** How much further the fog under water ends. */
    private static final float FOG_SCALE = 2.5F;

    private ClearWater() {
    }

    /** Water's tint with a lower alpha while Clear water is on; any other fluid's unchanged. */
    public static int tint(int tint, FluidState fluid) {
        if (!VisualsPrefs.clearWater || !fluid.getType().is(FluidTags.WATER)) {
            return tint;
        }
        int alpha = (tint >>> 24) * SURFACE_ALPHA / 0xFF;
        return (alpha << 24) | (tint & 0x00FFFFFF);
    }

    public static void fog(FogData fog) {
        if (VisualsPrefs.clearWater) {
            fog.environmentalEnd *= FOG_SCALE;
            fog.skyEnd = fog.environmentalEnd;
            fog.cloudEnd = fog.environmentalEnd;
        }
    }
}
