package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Boss bar options: move it in the HUD editor, scale it, or hide it. The wrap is around the whole boss overlay, so
 * BossBarStack (which replaces what the overlay draws) keeps working underneath. Off: vanilla.
 */
public class BossBarTweaks extends TweakModule {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.tweaks.bossbar");
    /** How many bars were drawn last, for the editor's frame. */
    private int bars = 1;

    public BossBarTweaks() {
        super(ModuleCategory.RENDER, "BossBar", "Moves and scales the boss bars");
        this.registerSetting(new NumberSetting<Float>("Scale", "Size of the boss bars", 1.0F, 0.5F, 2.0F, 0.05F));
        this.registerSetting(new BooleanSetting("Hide", "Hides the boss bars", false));
        HudRegistry.register(this.hudElement);
    }

    @Override
    protected void publish(boolean on) {
        if (on) {
            TweakHooks.bossBar = this;
        } else if (TweakHooks.bossBar == this) {
            TweakHooks.bossBar = null;
        }
    }

    /** Draws the boss overlay through {@code vanilla}, placed and scaled; {@code count} is how many bars exist. */
    public void draw(GuiGraphicsExtractor graphics, int count, Runnable vanilla) {
        if (this.getBooleanValueFromSettingName("Hide") || !this.hudElement.isShown()) {
            return;
        }
        if (count > 0) {
            this.bars = count;
        }

        float scale = this.getNumberValueBySettingName("Scale");
        // Vanilla: 182 wide bars centred at the top, 19 apart, starting at y 3 (the name sits above the bar at y 12).
        float pivotX = graphics.guiWidth() / 2.0F;
        float height = Math.min(this.bars * 19.0F, graphics.guiHeight() / 3.0F);
        HudBox.push(graphics, this.hudElement, scale, pivotX, 0.0F);
        vanilla.run();
        graphics.pose().popMatrix();
        HudBox.track(graphics, this.hudElement, scale, pivotX, 0.0F, pivotX - 91.0F, 3.0F, pivotX + 91.0F, 3.0F + height);
    }
}
