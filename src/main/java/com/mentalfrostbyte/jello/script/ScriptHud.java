package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

/**
 * A script module's line on the HUD ({@code hud.text}), in the HUD's Jello 5 look: Helvetica Neue Light 18, the soft
 * shadow and the light grey-blue of Coords. Movable in the HUD editor like any element.
 */
final class ScriptHud implements SigmaHudElement {
    private final ScriptModule module;

    ScriptHud(ScriptModule module) {
        this.module = module;
    }

    static String id(String scriptId) {
        return "script." + scriptId;
    }

    @Override
    public String id() {
        return id(this.module.scriptId);
    }

    @Override
    public String displayName() {
        return this.module.getName();
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_RIGHT;
    }

    @Override
    public int defaultOffsetY() {
        return 10 + (this.module.slot % 8) * 22;
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled() && this.module.hudLine != null;
    }

    @Override
    public Size size() {
        String line = this.shown();
        return new Size(ResourceRegistry.JelloLightFont18.getWidth(line) + 2, ResourceRegistry.JelloLightFont18.getHeight() + 2);
    }

    private String shown() {
        String line = this.module.hudLine;
        return line != null ? line : this.module.getName();
    }

    @Override
    public void render(float partialTicks) {
        String line = this.shown();
        RenderUtil.drawString(ResourceRegistry.JelloLightFont18_1, 0.0F, 0.0F, line, RenderUtil2.applyAlpha(0xFF000000, 0.5F));
        RenderUtil.drawString(ResourceRegistry.JelloLightFont18, 0.0F, 0.0F, line, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F));
    }
}
