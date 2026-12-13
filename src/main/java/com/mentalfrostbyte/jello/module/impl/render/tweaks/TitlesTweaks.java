package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/**
 * Scale and opacity of the title, subtitle and action-bar text, or hide them. Wraps the vanilla drawing in
 * {@code mixin.pvptweaks.HudTweaksMixin}. Off: vanilla.
 */
public class TitlesTweaks extends TweakModule {
    public TitlesTweaks() {
        super(ModuleCategory.RENDER, "Titles", "Scales, fades or hides titles and the action bar");
        this.registerSetting(new NumberSetting<Float>("Title scale", "Size of the title and subtitle", 1.0F, 0.25F, 2.0F, 0.05F));
        this.registerSetting(new NumberSetting<Integer>("Title opacity", "Opacity of the title and subtitle, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Hide titles", "Hides titles and subtitles", false));
        this.registerSetting(new NumberSetting<Float>("Action bar scale", "Size of the action bar text", 1.0F, 0.25F, 2.0F, 0.05F));
        this.registerSetting(new NumberSetting<Integer>("Action bar opacity", "Opacity of the action bar text, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Hide action bar", "Hides the action bar text", false));
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.titles = this;
        } else if (TweakHooks.titles == this) {
            TweakHooks.titles = null;
        }
    }

    /** Draws the title and subtitle through {@code vanilla}. */
    public void drawTitle(GuiGraphicsExtractor graphics, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide titles")) {
            return;
        }
        this.scaled(graphics, this.getNumberValueBySettingName("Title scale"), graphics.guiHeight() / 2.0F, vanilla);
    }

    /** Draws the action bar through {@code vanilla}. */
    public void drawActionBar(GuiGraphicsExtractor graphics, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide action bar")) {
            return;
        }
        this.scaled(graphics, this.getNumberValueBySettingName("Action bar scale"), graphics.guiHeight() - 68.0F, vanilla);
    }

    private void scaled(GuiGraphicsExtractor graphics, float scale, float pivotY, Runnable vanilla) {
        float pivotX = graphics.guiWidth() / 2.0F;
        graphics.pose().pushMatrix();
        graphics.pose().translate(pivotX, pivotY);
        graphics.pose().scale(scale, scale);
        graphics.pose().translate(-pivotX, -pivotY);
        vanilla.run();
        graphics.pose().popMatrix();
    }

    public int titleColor(int color) {
        return fade(color, this.getNumberValueBySettingName("Title opacity"));
    }

    public int actionBarColor(int color) {
        return fade(color, this.getNumberValueBySettingName("Action bar opacity"));
    }

    private static int fade(int color, float percent) {
        return ARGB.color(Math.round(ARGB.alpha(color) * percent / 100.0F), color);
    }
}
