package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;

/**
 * The Jello watermark in the HUD editor: it can be moved, resized and hidden like any other element. It does not draw
 * itself in the HUD pass; the UI 6 HUD (or {@link Watermark}, when that is off) draws it at the place saved here, see
 * {@link Watermark#place}.
 */
public final class WatermarkHudElement implements SigmaHudElement {
    public static final String ID = "sigma.watermark";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.element.watermark", "Watermark");
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_LEFT;
    }

    @Override
    public int defaultOffsetX() {
        return 0;
    }

    @Override
    public int defaultOffsetY() {
        return 0;
    }

    @Override
    public Size size() {
        return Ui6Hud.isEnabled() ? Ui6Hud.watermarkSize() : new Size(170, 104);
    }

    @Override
    public boolean isVisible() {
        Client client = Client.getInstance();
        return client.clientMode != null && client.clientMode.isJello();
    }

    @Override
    public void render(float partialTicks) {
    }

    @Override
    public void renderPreview(float partialTicks) {
        Size size = this.size();
        RenderUtil.drawImage(0.0F, 0.0F, size.width(), size.height(), Resources.jelloWatermarkPNG);
    }
}
