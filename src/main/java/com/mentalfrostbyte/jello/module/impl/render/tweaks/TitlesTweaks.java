package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;

/**
 * Scale and opacity of the title, subtitle and action-bar text, or hide them; the action bar can also be moved in the
 * HUD editor and aligned to either edge. Wraps the vanilla drawing in {@code mixin.pvptweaks.HudTweaksMixin}. Off:
 * vanilla.
 */
public class TitlesTweaks extends TweakModule {
    private static final String ALIGN = "Action bar align";
    private static final String ELEMENT = "sigma.tweaks.actionbar";
    /** Half the width of the action bar's place in the HUD editor, in GUI pixels. */
    private static final float HALF = 80.0F;

    private final ModuleHudElement actionBar = new ModuleHudElement(this, ELEMENT);

    public TitlesTweaks() {
        super(ModuleCategory.RENDER, "Titles", "Scales, fades or hides titles and the action bar");
        this.registerSetting(new NumberSetting<Float>("Title scale", "Size of the title and subtitle", 1.0F, 0.25F, 2.0F, 0.05F));
        this.registerSetting(new NumberSetting<Integer>("Title opacity", "Opacity of the title and subtitle, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Hide titles", "Hides titles and subtitles", false));
        this.registerSetting(new NumberSetting<Float>("Action bar scale", "Size of the action bar text", 1.0F, 0.25F, 2.0F, 0.05F));
        this.registerSetting(new NumberSetting<Integer>("Action bar opacity", "Opacity of the action bar text, in percent", 100.0F, 0.0F, 100.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Hide action bar", "Hides the action bar text", false));
        this.registerSetting(new ModeSetting(ALIGN, "Which edge of the action bar stays put as the text changes", 0, "Centre", "Left", "Right"));
        this.registerSetting(new ButtonSetting("Action bar position", "Drag the action bar in the HUD editor", "Move in editor",
                Ui6HudEditorScreen::open));
        this.registerSetting(new ButtonSetting("Reset position", "Put the action bar back where Minecraft draws it", "Reset", () -> {
            HudLayoutStore.reset(ELEMENT);
            HudLayoutStore.save();
        }));
        HudRegistry.register(this.actionBar);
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

    /** Draws the action bar through {@code vanilla}; {@code width} is its text's width, 0 when there is none. */
    public void drawActionBar(GuiGraphicsExtractor graphics, int width, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide action bar") || !this.actionBar.isShown()) {
            return;
        }
        float scale = this.getNumberValueBySettingName("Action bar scale");
        float pivotX = graphics.guiWidth() / 2.0F;
        float pivotY = graphics.guiHeight() - 68.0F;
        float shift = switch (this.getStringSettingValueByName(ALIGN)) {
            case "Left" -> width / 2.0F - HALF;
            case "Right" -> HALF - width / 2.0F;
            default -> 0.0F;
        };
        HudBox.push(graphics, this.actionBar, scale, pivotX, pivotY);
        graphics.pose().translate(shift, 0.0F);
        vanilla.run();
        graphics.pose().popMatrix();
        HudBox.track(graphics, this.actionBar, scale, pivotX, pivotY, pivotX - HALF, pivotY - 6.0F, pivotX + HALF, pivotY + 7.0F);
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
