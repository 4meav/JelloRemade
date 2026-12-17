package com.mentalfrostbyte.jello.module.impl.render.legit;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.player.LocalPlayer;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Locale;

/**
 * Low Health (Jello Legit visuals): a red edge on the screen once your hearts drop below "Below". It fades in at the
 * threshold and gets stronger as you drop; with "Pulse" it beats like a heart, faster near death. "Edge glow" tints
 * only the sides, so the crosshair, the target and the hotbar stay clear; "Full tint" also washes the middle lightly.
 * Jello 6 draws a soft glow, Jello 5 a thin border with a glow inside it. It reads only your own health.
 */
public class LowHealth extends Module {
    private static final String EDGE = "Edge glow";
    private static final String FULL = "Full tint";

    private final NumberSetting<Float> below;
    private final ModeSetting style;
    private final BooleanSetting pulse;
    private final NumberSetting<Float> strength;
    private final ColorSetting color;
    private final BooleanSetting absorption;
    private final BooleanSetting label;

    /** The strength drawn, eased toward the target so the edge fades in and out. */
    private float shown;
    private long last;

    public LowHealth() {
        super(ModuleCategory.RENDER, "Low Health", "A red edge on the screen when your health is low");
        this.registerSetting(this.below = new NumberSetting<Float>("Below", "Hearts at which the edge starts to show", 4.0F, 1.0F, 10.0F, 0.5F));
        this.registerSetting(this.style = new ModeSetting("Style", "Edge glow tints only the sides; Full tint also the middle", EDGE, EDGE, FULL));
        this.registerSetting(this.pulse = new BooleanSetting("Pulse", "Beats like a heart, faster near death", true));
        this.registerSetting(this.strength = new NumberSetting<Float>("Strength", "How strong the edge is, in percent", 60.0F, 10.0F, 100.0F, 5.0F));
        this.registerSetting(this.color = new ColorSetting("Colour", "The edge colour", 0xFFE5534B));
        this.registerSetting(this.absorption = new BooleanSetting("Count absorption", "Absorption hearts count as health", true));
        this.registerSetting(this.label = new BooleanSetting("Hearts label", "Your hearts as a number under the crosshair", false));
    }

    @Override
    public void onDisable() {
        this.shown = 0.0F;
        super.onDisable();
    }

    /** 0 at the threshold or above, rising as hearts drop; about 1 at two thirds of the way down. */
    private float target(LocalPlayer player) {
        if (player.isCreative() || player.isSpectator() || player.isDeadOrDying()) {
            return 0.0F;
        }
        float hearts = (player.getHealth() + (this.absorption.getCurrentValue() ? player.getAbsorptionAmount() : 0.0F)) / 2.0F;
        float threshold = this.below.getCurrentValue();
        if (hearts >= threshold) {
            return 0.0F;
        }
        float down = 1.0F - Math.max(0.0F, hearts) / threshold;
        return 0.25F + 1.25F * down;
    }

    @EventTarget
    public void onRender2D(EventRender2DCustom event) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        long now = SigmaClock.millis();
        float dt = this.last == 0L ? 0.0F : Math.min(0.25F, (now - this.last) / 1000.0F);
        this.last = now;
        float goal = this.target(player);
        // about 0.3 s to fade either way
        this.shown += (goal - this.shown) * Math.min(1.0F, dt * 8.0F);
        if (this.shown < 0.01F) {
            return;
        }

        float k = this.shown * this.strength.getCurrentValue() / 60.0F;
        if (this.pulse.getCurrentValue()) {
            // a beat every second at the threshold, every 0.45 s near death
            float period = 1.0F - 0.55F * Math.min(1.0F, Math.max(0.0F, (goal - 0.25F) / 1.25F));
            float phase = (now % (long) (period * 1000.0F)) / (period * 1000.0F);
            float beat = (float) Math.pow(Math.max(0.0, Math.sin(phase * Math.PI)), 3.0);
            k *= 0.72F + 0.28F * beat;
        }
        float kk = k;
        float hearts = (player.getHealth() + (this.absorption.getCurrentValue() ? player.getAbsorptionAmount() : 0.0F)) / 2.0F;
        HudUx.frame(() -> this.draw(HudUx.canvas(), kk, hearts));
    }

    private void draw(Ui6Canvas c, float k, float hearts) {
        float w = c.rootWidth();
        float h = c.rootHeight();
        int base = this.color.getCurrentValue() & 0xFFFFFF;
        boolean six = HudLook.six();
        float side = Math.min(w, h) * (six ? 0.24F : 0.16F);
        float outer = Math.min(1.0F, (six ? 0.62F : 0.5F) * k);
        int edge = HudUx.alpha(0xFF000000 | base, outer);
        int clear = base;
        // the four sides, each fading inward; the corners get two layers, which reads as a soft vignette
        c.gradientH(0.0F, 0.0F, side, h, 0.0F, edge, clear);
        c.gradientH(w - side, 0.0F, side, h, 0.0F, clear, edge);
        c.gradientV(0.0F, 0.0F, w, side * 0.75F, 0.0F, edge, clear);
        c.gradientV(0.0F, h - side * 0.75F, w, side * 0.75F, 0.0F, clear, edge);
        if (!six) {
            // Jello 5: a thin hard border on top of the glow
            int line = HudUx.alpha(0xFF000000 | base, Math.min(1.0F, 0.85F * k));
            float t = 6.0F;
            c.rect(0.0F, 0.0F, w, t, line);
            c.rect(0.0F, h - t, w, t, line);
            c.rect(0.0F, t, t, h - 2.0F * t, line);
            c.rect(w - t, t, t, h - 2.0F * t, line);
        }
        if (FULL.equals(this.style.getCurrentValue())) {
            c.rect(0.0F, 0.0F, w, h, HudUx.alpha(0xFF000000 | base, Math.min(0.3F, 0.12F * k)));
        }
        if (this.label.getCurrentValue()) {
            String text = String.format(Locale.ROOT, "%.1f ♥", Math.max(0.0F, hearts));
            CombatDraw.shadowed(c, CombatDraw.bold(), text, w / 2.0F, h / 2.0F + 44.0F, six ? 18.0F : 17.0F,
                    0xFF000000 | base, Ui6Canvas.Align.CENTER);
        }
    }
}
