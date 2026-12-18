package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.Panels;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import net.minecraft.world.level.Level;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

/**
 * Port of upstream {@code module/impl/gui/jello/Coords} (f07acc6b). Verbatim except 26.3 names and the HUD-editor
 * placement wrapper. The text is centred on x = 85 (FontSizeAdjust NEGATE_AND_DIVIDE_BY_2), so the tracked rect is
 * centred there too.
 * <p>
 * New: the matching Overworld or Nether position, on a second line or after the coordinates.
 */
public class Coords extends Module {
    private final Animation coordinateAnimation = new Animation(1500, 1500, Animation.Direction.BACKWARDS);
    private double playerX, playerY, playerZ;
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.coords");

    /** How much taller the line's box is with the other dimension's line under it (window pixels). */
    private static final int OTHER_LINE = 22;
    private static final float OTHER_TEXT = 14.0F;

    public Coords() {
        super(ModuleCategory.GUI, "Coords", "Displays coordinates");
        this.registerSetting(new BooleanSetting("Other dimension", "Also shows the matching Overworld or Nether position", true));
        this.registerSetting(new ModeSetting("Layout", "Where the other dimension goes", 0, "Two lines", "One line"));
        this.registerSetting(new BooleanSetting("Colour dot", "A dot in the other dimension's colour", true));
        this.registerSetting(new BooleanSetting("Round to blocks", "Whole numbers; off shows one decimal", true));
        HudRegistry.register(this.hudElement);
    }

    /** The matching position in the other dimension, or null where there is none (the End, custom dimensions). */
    private String otherPosition() {
        if (mc.player == null || mc.level == null || !this.getBooleanValueFromSettingName("Other dimension")) {
            return null;
        }
        boolean nether = mc.level.dimension() == Level.NETHER;
        if (!nether && mc.level.dimension() != Level.OVERWORLD) {
            return null;
        }
        double factor = nether ? 8.0 : 0.125;
        return (nether ? JelloText.t("modtext.coords.overworld", "Overworld  ") : JelloText.t("modtext.coords.nether", "Nether  "))
                + this.position(mc.player.getX() * factor, mc.player.getY(), mc.player.getZ() * factor);
    }

    private String position(double x, double y, double z) {
        String number = this.getBooleanValueFromSettingName("Round to blocks") ? "%.0f" : "%.1f";
        return String.format(number + " " + number + " " + number, x, y, z);
    }

    private boolean oneLine() {
        return "One line".equals(this.getStringSettingValueByName("Layout"));
    }

    /** What the second line adds to the stack below, for ServerInfo and Biome: 0 when there is none or Coords was moved. */
    public int extraHeight() {
        if (!this.isEnabled() || !this.hudElement.isShown() || this.hudElement.isMoved() || this.oneLine()
                || this.otherPosition() == null) {
            return 0;
        }
        return OTHER_LINE;
    }

    /** The other dimension's line under the coordinates, centred on {@code centre}, with its dot. */
    private void drawOther(float centre, float y, String other, float alpha) {
        boolean dot = this.getBooleanValueFromSettingName("Colour dot");
        int dotColour = mc.level.dimension() == Level.NETHER ? 0xFF6DCE27 : 0xFFE5534B;
        HudUx.frame(() -> {
            float width = Panels.width(other, OTHER_TEXT) + (dot ? 13.0F : 0.0F);
            float x = centre - width / 2.0F;
            if (dot) {
                HudUx.round(x, y + (Panels.lineHeight(OTHER_TEXT) - 7.0F) / 2.0F, 7.0F, 7.0F, 3.5F,
                        HudLook.alpha(dotColour, alpha));
                x += 13.0F;
            }
            Panels.text(x, y, other, OTHER_TEXT, Panels.white(0.75F * alpha));
        });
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
                String other = this.otherPosition();
                boolean joined = other != null && this.oneLine();
                Ui6Hud.setCoordsExtra(joined ? other : null, joined || other == null ? null : other,
                        this.getBooleanValueFromSettingName("Colour dot"),
                        mc.level.dimension() == Level.NETHER ? 0xFF6DCE27 : 0xFFE5534B,
                        this.getBooleanValueFromSettingName("Round to blocks"));
                Ui6Hud.Box box = Ui6Hud.coordsBox(mc.player, event.getYOffset());
                this.hudElement.track(box.x(), box.y(), box.width(), box.height());
                if (!this.hudElement.isMoved()) {
                    HudColumn.reserve(box.y() + Math.round(box.height() * this.hudElement.scale()));
                }
                Ui6Hud.showCoords(this.hudElement.currentX(), this.hudElement.currentY(), this.hudElement.scale());
                return;
            }

            float animationScale = Math.min(1.0F, 0.6F + this.coordinateAnimation.calcPercent() * 2.0F);
            String other = this.otherPosition();
            boolean joined = other != null && this.oneLine();
            String coordinatesText = this.position(mc.player.getX(), mc.player.getY(), mc.player.getZ())
                    + (joined ? "  (" + other + ")" : "");

            float textX = 85.0F;
            int textY = event.getYOffset();
            float maxTextWidth = joined ? 260 : 150;
            if (joined) {
                textX = 8 + Math.min(maxTextWidth, (float) ResourceRegistry.JelloLightFont18.getWidth(coordinatesText)) / 2.0F;
            }
            float textWidth = (float) ResourceRegistry.JelloLightFont18.getWidth(coordinatesText);
            float scaleFactor = Math.min(1.0F, maxTextWidth / textWidth);

            if (this.coordinateAnimation.getDirection() != Animation.Direction.FORWARDS) {
                scaleFactor *= 0.9F + QuadraticEasing.easeInQuad(Math.min(1.0F, this.coordinateAnimation.calcPercent() * 8.0F), 0.0F, 1.0F, 1.0F) * 0.1F;
            } else {
                scaleFactor *= 0.9F + EasingFunctions.easeOutBack(Math.min(1.0F, this.coordinateAnimation.calcPercent() * 7.0F), 0.0F, 1.0F, 1.0F) * 0.1F;
            }

            int boxWidth = (int) Math.min(textWidth, maxTextWidth);
            int boxHeight = ResourceRegistry.JelloLightFont18.getHeight();
            int trackWidth = boxWidth;
            int trackHeight = boxHeight;
            if (other != null && !joined) {
                trackWidth = Math.max(boxWidth, 150);
                trackHeight += OTHER_LINE;
            }
            this.hudElement.track((int) textX - trackWidth / 2, textY - boxHeight / 2, trackWidth, trackHeight);
            if (!this.hudElement.isMoved()) {
                HudColumn.reserve(textY + trackHeight);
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
            if (other != null && !joined) {
                this.drawOther(textX, textY + 21.0F, other, animationScale);
            }
            this.hudElement.popPlacement();
        }
    }
}
