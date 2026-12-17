package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

/**
 * Port of upstream {@code module/impl/gui/jello/Coords} (f07acc6b). Verbatim except 26.3 names and the HUD-editor
 * placement wrapper. The text is centred on x = 85 (FontSizeAdjust NEGATE_AND_DIVIDE_BY_2), so the tracked rect is
 * centred there too.
 */
public class Coords extends Module {
    private final Animation coordinateAnimation = new Animation(1500, 1500, Animation.Direction.BACKWARDS);
    private double playerX, playerY, playerZ;
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.coords");

    public Coords() {
        super(ModuleCategory.GUI, "Coords", "Displays coordinates");
        HudRegistry.register(this.hudElement);
    }

    @EventTarget
    public void onPlayerTick(EventUpdate event) {
        if (this.isEnabled()) {
            boolean hasMoved = playerX != mc.player.getX() || playerY != mc.player.getY() || playerZ != mc.player.getZ();

            playerX = mc.player.getX();
            playerY = mc.player.getY();
            playerZ = mc.player.getZ();

            boolean shouldAnimate = hasMoved || (!mc.player.onGround()) || mc.player.isShiftKeyDown();
            if (!shouldAnimate) {
                if (this.coordinateAnimation.calcPercent() == 1.0F && this.coordinateAnimation.getDirection() == Animation.Direction.FORWARDS) {
                    this.coordinateAnimation.changeDirection(Animation.Direction.BACKWARDS);
                }
            } else {
                this.coordinateAnimation.changeDirection(Animation.Direction.FORWARDS);
            }
        }
    }

    @EventTarget
    @LowestPriority
    public void onRender2D(EventRender2DOffset event) {
        if (this.isEnabled() && mc.player != null && !(HudState.isDebugOpen() || HudState.isHudHidden()) && this.hudElement.isShown()) {
            if (Ui6Hud.isEnabled()) {
                // The UI 6 HUD draws the line; this only works out where: the stack slot, or where the HUD editor put it.
                Ui6Hud.Box box = Ui6Hud.coordsBox(mc.player, event.getYOffset());
                this.hudElement.track(box.x(), box.y(), box.width(), box.height());
                if (!this.hudElement.isMoved()) {
                    HudColumn.reserve(box.y() + Math.round(box.height() * this.hudElement.scale()));
                }
                Ui6Hud.showCoords(this.hudElement.currentX(), this.hudElement.currentY(), this.hudElement.scale());
                return;
            }

            float animationScale = Math.min(1.0F, 0.6F + this.coordinateAnimation.calcPercent() * 2.0F);
            String coordinatesText = String.format("%.0f %.0f %.0f", mc.player.getX(), mc.player.getY(), mc.player.getZ());

            float textX = 85;
            int textY = event.getYOffset();
            float maxTextWidth = 150;
            float textWidth = (float) ResourceRegistry.JelloLightFont18.getWidth(coordinatesText);
            float scaleFactor = Math.min(1.0F, maxTextWidth / textWidth);

            if (this.coordinateAnimation.getDirection() != Animation.Direction.FORWARDS) {
                scaleFactor *= 0.9F + QuadraticEasing.easeInQuad(Math.min(1.0F, this.coordinateAnimation.calcPercent() * 8.0F), 0.0F, 1.0F, 1.0F) * 0.1F;
            } else {
                scaleFactor *= 0.9F + EasingFunctions.easeOutBack(Math.min(1.0F, this.coordinateAnimation.calcPercent() * 7.0F), 0.0F, 1.0F, 1.0F) * 0.1F;
            }

            int boxWidth = (int) Math.min(textWidth, maxTextWidth);
            int boxHeight = ResourceRegistry.JelloLightFont18.getHeight();
            this.hudElement.track((int) textX - boxWidth / 2, textY - boxHeight / 2, boxWidth, boxHeight);
            if (!this.hudElement.isMoved()) {
                HudColumn.reserve(textY + boxHeight);
            }
            this.hudElement.pushPlacement();

            GL11.glPushMatrix();
            GL11.glTranslatef(textX, (float) (textY + 10), 0.0F);
            GL11.glScalef(scaleFactor, scaleFactor, 1.0F);
            GL11.glTranslatef(-textX, (float) (-textY - 10), 0.0F);

            RenderUtil.drawString(
                    ResourceRegistry.JelloLightFont18_1,
                    textX,
                    (float) textY,
                    coordinatesText,
                    RenderUtil2.applyAlpha(-16777216, 0.5F * animationScale),
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                    FontSizeAdjust.field14488
            );

            RenderUtil.drawString(
                    ResourceRegistry.JelloLightFont18,
                    textX,
                    (float) textY,
                    coordinatesText,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F * animationScale),
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                    FontSizeAdjust.field14488
            );

            GL11.glPopMatrix();
            this.hudElement.popPlacement();
        }
    }
}
