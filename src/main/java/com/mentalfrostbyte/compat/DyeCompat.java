package com.mentalfrostbyte.compat;

import net.minecraft.world.item.DyeColor;

/** 26.4 (CR-B5-MC) removed {@code DyeColor.getTextureDiffuseColor}; these are the vanilla values (ARGB, opaque). */
public final class DyeCompat {
    private static final int[] DIFFUSE = {
            0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
            0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21,
    };

    private DyeCompat() {
    }

    public static int textureDiffuse(DyeColor color) {
        return 0xFF000000 | DIFFUSE[color.getId()];
    }
}
