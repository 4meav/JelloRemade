package com.mentalfrostbyte.jello.ui6;

import org.jspecify.annotations.Nullable;

/**
 * Look of a glass card: the blurred backdrop with its saturation raised, a tint over it, a lit edge and a soft shadow.
 * The tint colour's alpha is ignored; {@code tintStrength} is how far the backdrop is mixed toward the tint (0 clear
 * glass, 1 solid tint).
 *
 * <p>{@code dimBright} pulls bright backdrops (snow, sky) down so light text on the glass stays readable; Jello 5 glass
 * leaves them as the old panels did. Turning it off only works for glass without a border.
 *
 * <p>This is what the "Glass Tinted" option selects between: {@code tinted} is the {@code glass.tinted} token, tinted by
 * the accent.
 */
public record GlassStyle(int tint, float tintStrength, float saturation, float borderWidth, float borderAlpha,
                         @Nullable ShadowStyle shadow, boolean dimBright) {
    public GlassStyle(int tint, float tintStrength, float saturation, float borderWidth, float borderAlpha,
                      @Nullable ShadowStyle shadow) {
        this(tint, tintStrength, saturation, borderWidth, borderAlpha, shadow, true);
    }

    public GlassStyle withTint(int newTint) {
        return new GlassStyle(newTint, this.tintStrength, this.saturation, this.borderWidth, this.borderAlpha, this.shadow,
                this.dimBright);
    }

    public GlassStyle withTintStrength(float strength) {
        return new GlassStyle(this.tint, strength, this.saturation, this.borderWidth, this.borderAlpha, this.shadow,
                this.dimBright);
    }

    public GlassStyle withShadow(@Nullable ShadowStyle newShadow) {
        return new GlassStyle(this.tint, this.tintStrength, this.saturation, this.borderWidth, this.borderAlpha, newShadow,
                this.dimBright);
    }
}
