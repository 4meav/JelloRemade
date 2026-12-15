package com.mentalfrostbyte.jello.ui6.anim;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.ui6.Ui6Color;

import java.util.HashMap;
import java.util.Map;

/**
 * Springs on anything animatable, keyed by what they animate.
 *
 * <p>A widget asks {@code anim.value(id, slot, target, params)} every frame with the value it <b>should</b> have now; the
 * bag keeps one {@link Spring} per (id, slot), created already at the target (so a new widget does not animate in from
 * zero), moves its target when it changes, and returns the current value. Retargeting mid-flight keeps the velocity, so
 * hover in, hover out, hover in never jumps. {@code slot} tells apart several properties of one id (hover, press, ...).
 *
 * <p>Colours animate per channel ({@link #color}), so an accent change or a hover tint eases instead of cutting.
 */
public final class Ui6Anim {
    private record Key(Object id, int slot) {
    }

    private final Map<Key, Spring> springs = new HashMap<>();
    private final Map<Key, Spring[]> colors = new HashMap<>();

    /** A 0..1 style value (alpha, hover amount); may overshoot with a bouncy spring. */
    public float value(Object id, int slot, float target, Spring.Params params) {
        Spring spring = this.springs.computeIfAbsent(new Key(id, slot), k -> new Spring(params, target));
        spring.setTarget(target, params);
        return spring.get();
    }

    /** {@link #value} clamped to 0..1. */
    public float value01(Object id, int slot, float target, Spring.Params params) {
        return Math.max(0.0F, Math.min(1.0F, this.value(id, slot, target, params)));
    }

    /** 0 to 1 for something that appears and goes: unlike {@link #value}, its first call starts from 0. */
    public float appear(Object id, int slot, boolean shown, Spring.Params params) {
        Spring spring = this.springs.computeIfAbsent(new Key(id, slot), k -> new Spring(params, 0.0F));
        spring.setTarget(shown ? 1.0F : 0.0F, params);
        return Math.max(0.0F, Math.min(1.0F, spring.get()));
    }

    /** A length in logical units: settles to within a quarter of a unit (a settled spring costs nothing). */
    public float length(Object id, int slot, float target, Spring.Params params) {
        Spring spring = this.springs.computeIfAbsent(new Key(id, slot), k -> new Spring(params, target).precision(0.25F));
        spring.setTarget(target, params);
        return spring.get();
    }

    /** An ARGB colour, eased channel by channel. */
    public int color(Object id, int slot, int target, Spring.Params params) {
        Spring[] channels = this.colors.computeIfAbsent(new Key(id, slot), k -> new Spring[]{
                new Spring(params, Ui6Color.alpha(target)).precision(0.25F),
                new Spring(params, Ui6Color.red(target)).precision(0.25F),
                new Spring(params, Ui6Color.green(target)).precision(0.25F),
                new Spring(params, Ui6Color.blue(target)).precision(0.25F)});
        channels[0].setTarget(Ui6Color.alpha(target), params);
        channels[1].setTarget(Ui6Color.red(target), params);
        channels[2].setTarget(Ui6Color.green(target), params);
        channels[3].setTarget(Ui6Color.blue(target), params);
        return Ui6Color.argb(Math.round(channels[0].get()), Math.round(channels[1].get()),
                Math.round(channels[2].get()), Math.round(channels[3].get()));
    }

    /** True when every spring in the bag is at rest (nothing needs another frame for its animation). */
    public boolean isSettled() {
        for (Spring spring : this.springs.values()) {
            if (!spring.isSettled()) {
                return false;
            }
        }

        for (Spring[] channels : this.colors.values()) {
            for (Spring spring : channels) {
                if (!spring.isSettled()) {
                    return false;
                }
            }
        }

        return true;
    }

    /** Forgets every spring (a widget set that is gone). */
    public void clear() {
        this.springs.clear();
        this.colors.clear();
    }
}
