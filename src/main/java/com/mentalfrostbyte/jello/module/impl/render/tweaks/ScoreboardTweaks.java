package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/**
 * Lunar/Badlion style scoreboard options: move it in the HUD editor, scale, hide the red numbers, background opacity,
 * text shadow, or hide it. Drawing goes through {@code mixin.pvptweaks.HudTweaksMixin}, which wraps the vanilla
 * sidebar: nothing is redrawn here, so every server's scoreboard keeps working. Off: vanilla.
 */
public class ScoreboardTweaks extends TweakModule {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.tweaks.scoreboard");
    /** Which of the two background fills the sidebar draws next (header, then body). */
    private int fill;
    private float left;
    private float top;
    private float right;
    private float bottom;

    public ScoreboardTweaks() {
        super(ModuleCategory.RENDER, "Scoreboard", "Moves, scales and restyles the sidebar scoreboard");
        this.registerSetting(new NumberSetting<Float>("Scale", "Size of the scoreboard", 1.0F, 0.5F, 2.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Hide numbers", "Hides the red score numbers", false));
        this.registerSetting(new NumberSetting<Integer>("Background opacity", "How much of the vanilla background shows, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Text shadow", "Draws the text with a shadow", false));
        this.registerSetting(new BooleanSetting("Hide scoreboard", "Hides the scoreboard", false));
        HudRegistry.register(this.hudElement);
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.scoreboard = this;
        } else if (TweakHooks.scoreboard == this) {
            TweakHooks.scoreboard = null;
        }
    }

    public boolean hidesNumbers() {
        return this.getBooleanValueFromSettingName("Hide numbers");
    }

    public boolean textShadow(boolean vanilla) {
        return vanilla || this.getBooleanValueFromSettingName("Text shadow");
    }

    /** Draws the sidebar through {@code vanilla}, placed and scaled. */
    public void draw(GuiGraphicsExtractor graphics, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide scoreboard") || !this.hudElement.isShown()) {
            return;
        }

        float scale = this.getNumberValueBySettingName("Scale");
        // The sidebar hugs the right edge and is centred vertically.
        float pivotX = graphics.guiWidth() - 1;
        float pivotY = graphics.guiHeight() / 2.0F;
        this.fill = 0;
        HudBox.push(graphics, this.hudElement, scale, pivotX, pivotY);
        vanilla.run();
        graphics.pose().popMatrix();
        if (this.fill >= 2) {
            HudBox.track(graphics, this.hudElement, scale, pivotX, pivotY, this.left, this.top, this.right, this.bottom);
        }
    }

    /** The colour of the sidebar's next background fill; also records the sidebar's rectangle. */
    public int fill(int x0, int y0, int x1, int y1, int color) {
        if (this.fill == 0) {
            this.left = x0;
            this.top = y0;
            this.right = x1;
        } else {
            this.bottom = y1;
        }
        this.fill++;

        float opacity = this.getNumberValueBySettingName("Background opacity") / 100.0F;
        return ARGB.color(Math.round(ARGB.alpha(color) * opacity), color);
    }
}
