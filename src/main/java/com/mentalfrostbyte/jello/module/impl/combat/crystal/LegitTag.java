package com.mentalfrostbyte.jello.module.impl.combat.crystal;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.JelloHudElement;
import com.mentalfrostbyte.jello.ui6.JelloUi;

/**
 * The HUD tag of the legit-allow boards (15 and 16): while a Jello-only module runs in Jello Legit, "Surround · allowed
 * on smp.example.net" stays on screen so it is never on without you knowing. Jello 6: a round dark pill with a round
 * orange dot; Jello 5: a square one with a square dot. Movable in the HUD editor (id {@code jello.legit-allowed}).
 */
final class LegitTag extends JelloHudElement {
    private static final float H6 = 34.0F;
    private static final float H5 = 28.0F;
    private static final int PILL = 0xE61B2129;
    private static final int EDGE = 0x40FFFFFF;

    LegitTag(Module module) {
        super(module, "jello.legit-allowed", "Allowed-here tag", 600L);
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public int defaultOffsetX() {
        return 0;
    }

    @Override
    public int defaultOffsetY() {
        return 6;
    }

    @Override
    public boolean isVisible() {
        return LegitAllowance.jelloOnly(this.module) && this.module.isEnabled();
    }

    @Override
    protected boolean relevant(float partialTicks) {
        return this.isVisible();
    }

    private String text(boolean preview) {
        String server = preview ? "smp.example.net" : LegitAllowance.display(LegitAllowance.server());
        return JelloText.t("modtext.legittag.allowedOn", "{0} · allowed on {1}", this.module.getName(), server);
    }

    private static HudUx.Font font() {
        return JelloUi.isUi6() ? HudUx.MEDIUM20 : HudUx.LIGHT18;
    }

    @Override
    protected float designWidth() {
        return 40.0F + HudUx.width(font(), this.text(false));
    }

    @Override
    protected float designHeight() {
        return JelloUi.isUi6() ? H6 : H5;
    }

    @Override
    protected void draw(float alpha, boolean preview, float partialTicks) {
        boolean six = JelloUi.isUi6();
        String text = this.text(preview);
        HudUx.Font font = font();
        float h = six ? H6 : H5;
        float w = 40.0F + HudUx.width(font, text);
        if (six) {
            HudUx.round(0.0F, 0.0F, w, h, h / 2.0F, HudUx.alpha(PILL, alpha));
            HudUx.roundStroke(0.0F, 0.0F, w, h, h / 2.0F, 1.0F, HudUx.alpha(EDGE, alpha));
            HudUx.canvas().circle(17.0F, h / 2.0F, 4.0F, HudUx.alpha(HudUx.ORANGE, alpha));
        } else {
            HudUx.rect(0.0F, 0.0F, w, h, HudUx.alpha(PILL, alpha));
            HudUx.rect(13.0F, h / 2.0F - 3.5F, 7.0F, 7.0F, HudUx.alpha(HudUx.ORANGE, alpha));
        }
        HudUx.text(font, 28.0F, (h - HudUx.height(font)) / 2.0F, text, HudUx.alpha(HudUx.WHITE, alpha));
    }
}
