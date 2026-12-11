package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.system.render.ScreenDimension;
import net.minecraft.world.phys.Vec2;
import team.sdhq.eventBus.annotations.EventTarget;

import java.awt.Color;

/**
 * Port of upstream {@code module/impl/render/DVDSimulator} (f07acc6b), verbatim except the window size, which is
 * {@link HudState#width()}/{@link HudState#height()} (Sigma units, the 1.16 window pixels), and {@code Vector2f} →
 * {@code Vec2}. It moves 2 units per frame, as in 1.16.
 */
public class DVDSimulator extends Module {
    public Vec2 dvdPosition = new Vec2(1.0F, 1.0F);
    public float dvdX;
    public float dvdY = 0.0F;
    public float xDirection = 1.0F;
    public float yDirection = 1.0F;
    public ScreenDimension dvdDimensions = new ScreenDimension(201, 90);
    public int dvdColor = 0;

    public DVDSimulator() {
        super(ModuleCategory.RENDER, "DVD Simulator", "wtf");
        this.changeColor();
    }

    @Override
    public void onEnable() {
        this.dvdX = (float) ((double) (HudState.width() - this.dvdDimensions.width) * Math.random());
        this.dvdY = (float) ((double) (HudState.height() - this.dvdDimensions.height) * Math.random());
        this.changeColor();
    }

    @EventTarget
    public void onRender(EventRender2DOffset event) {
        if (mc.player != null && mc.level != null) {
            int windowHeight = HudState.height();
            int windowWidth = HudState.width();
            float speed = 2;

            if (!(this.dvdY <= speed)) {
                if (this.dvdY + (float) this.dvdDimensions.height > (float) windowHeight) {
                    this.yDirection = -1.0F;
                    this.changeColor();
                }
            } else {
                this.yDirection = 1.0F;
                this.changeColor();
            }

            if (!(this.dvdX <= speed)) {
                if (this.dvdX + (float) this.dvdDimensions.width > (float) windowWidth) {
                    this.xDirection = -1.0F;
                    this.changeColor();
                }
            } else {
                this.xDirection = 1.0F;
                this.changeColor();
            }

            this.dvdX += this.xDirection * speed;
            this.dvdY += this.yDirection * speed;

            RenderUtil.drawImage(
                    this.dvdX,
                    this.dvdY,
                    (float) this.dvdDimensions.width,
                    (float) this.dvdDimensions.height,
                    Resources.dvdPNG,
                    RenderUtil.applyAlpha(this.dvdColor, 0.8F)
            );
        }
    }

    public void changeColor() {
        this.dvdColor = Color.getHSBColor((float) Math.random(), 0.6F, 1.0F).getRGB();
    }
}
