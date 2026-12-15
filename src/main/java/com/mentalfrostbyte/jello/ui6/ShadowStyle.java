package com.mentalfrostbyte.jello.ui6;

/**
 * A soft drop shadow, as the CSS box-shadow the launcher's mocks use: offset, blur radius (the Gaussian sigma is half of
 * it) and spread, in logical units.
 */
public record ShadowStyle(float dx, float dy, float blur, float spread, int color) {
    public ShadowStyle withColor(int newColor) {
        return new ShadowStyle(this.dx, this.dy, this.blur, this.spread, newColor);
    }

    public ShadowStyle withAlphaScale(float k) {
        return new ShadowStyle(this.dx, this.dy, this.blur, this.spread, Ui6Color.mulAlpha(this.color, k));
    }
}
