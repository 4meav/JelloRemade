package com.mentalfrostbyte.jello.cosmetics;

/**
 * The three ways cosmetic geometry is drawn, one render type each over {@link CosmeticAtlas}: opaque with cut-out edges,
 * see-through, and glow (see-through and lit by nothing, so it shows the same by day and by night).
 */
enum CosmeticPass {
    CUTOUT,
    TRANSLUCENT,
    GLOW
}
