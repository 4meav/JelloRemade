package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of upstream {@code module/impl/gui/jello/Compass} (f07acc6b). Verbatim except 26.3 names
 * ({@code rotationYaw} → {@code getYRot()}) and the HUD-editor placement wrapper. The strip is 5 x 60 x 2 = 600 units
 * wide, centred on the window, labels from y = 30 (+60 with F3 open).
 */
public class Compass extends Module {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.compass");

    public Compass() {
        super(ModuleCategory.GUI, "Compass", "Fornite style directions");
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    @EventTarget
    public void onRender(EventRender2DOffset eventRender2DOffset) {
        if (this.isEnabled() && mc.player != null) {
            if (!HudState.isHudHidden() && this.hudElement.isShown()) {
                int var4 = 5;
                int var5 = 60;
                int var6 = !HudState.isDebugOpen() ? 0 : 60;
                List<Integer> var7 = this.method16660((int) this.method16662(mc.player.getYRot()), var4);
                int var8 = var7.get(var4);
                if (var8 == 0 && this.method16662(mc.player.getYRot()) > 345.0F) {
                    var8 = 360;
                }

                this.hudElement.track(HudState.width() / 2 - HudCanvas.sigma(var4 * var5), HudCanvas.sigma(30 + var6),
                        HudCanvas.sigma(var4 * var5 * 2), HudCanvas.sigma(60));
                this.hudElement.pushPlacement();

                float yaw = this.method16662(mc.player.getYRot());
                float var9 = 7.0F + yaw - (float) var8;
                double var10 = var9 / 15.0F * (float) var5;
                float centre = (HudState.width() / 2) / HudCanvas.k();
                HudCanvas.draw(c -> this.draw(c, var7, var10, centre, var6, yaw));
                this.hudElement.popPlacement();
            }
        }
    }

    /** The strip, in logical units. Jello 5: labels over a soft shadow; Jello 6: a glass strip with the heading chip. */
    private void draw(Ui6Canvas c, List<Integer> headings, double scroll, float centre, int debugShift, float yaw) {
        int var4 = 5;
        int var5 = 60;
        boolean six = HudLook.six();
        if (six) {
            HudLook.card(c, centre - var4 * var5, 30 + debugShift, var4 * var5 * 2, 56.0F);
        } else {
            HudLook.image(c, "assets/sigma/gui/alt/shadow.png", centre - (float) (var4 * var5) * 1.5F, -40.0F,
                    (float) (var4 * var5 * 2) * 1.5F, (float) (220 + debugShift), HudLook.alpha(0xFEFEFE, 0.25F));
        }

        int var12 = 0;
        for (int var14 : headings) {
            var12++;
            double var15 = Math.max(0.0, Math.min(((double) (var12 * var5) - scroll) / (double) ((float) (var5 * var4)), 1.0));
            double var17 = Math.max(0.0, Math.min(2.25 - ((double) (var12 * var5) - scroll) / (double) ((float) (var5 * var4)), 1.0));
            float var19 = (float) Math.min(var15, var17);
            float x = centre + var12 * var5 - (int) scroll - (var4 + 1) * var5 - 2;
            this.method16658(c, x, 30 + debugShift, var5, var14, var19 * 0.8F);
        }

        if (six) {
            // the heading under the strip, as the Jello 6 boards show it
            c.roundRect(centre - 1.0F, 30 + debugShift + 4, 2.0F, 6.0F, 1.0F, Ui6Theme.accent());
            Ui6Font font = HudLook.text();
            String chip = Math.round(yaw) % 360 + "\u00b0 " + direction(Math.round(yaw / 45.0F) * 45 % 360);
            float width = font.width(chip, 14) + 24.0F;
            HudLook.card(c, centre - width / 2.0F, 92 + debugShift, width, 24.0F);
            c.text(font, chip, centre, 92 + debugShift + 12 - font.lineHeight(14) / 2.0F, 14, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
        }
    }

    /** The label of a heading on the strip: a compass point at the eighths, otherwise the number (0 is south). */
    private static String direction(int heading) {
        return switch (heading) {
            case 0 -> "S";
            case 45 -> "SW";
            case 90 -> "W";
            case 135 -> "NW";
            case 180 -> "N";
            case 225 -> "NE";
            case 270 -> "E";
            case 315 -> "SE";
            default -> Integer.toString(heading);
        };
    }

    private void method16658(Ui6Canvas c, float var1, int var2, int var3, int var4, float var5) {
        String var8 = direction(var4);
        boolean six = HudLook.six();
        // labels sit inside the Jello 6 strip and fade less there, over its dark glass
        float alpha = six ? Math.min(1.0F, var5 * 1.2F) : var5;
        int color = HudLook.alpha(six ? 0xFFFFFF : 0xFEFEFE, alpha);
        float middle = var1 + var3 / 2.0F;
        if (!var8.matches(".*\\d+.*")) {
            if (var8.length() != 1) {
                c.text(HudLook.text(), var8, middle, var2 + (six ? 16 : 20), six ? 20 : 25, color, Ui6Canvas.Align.CENTER);
            } else {
                c.text(HudLook.strong(), var8, middle, var2 + (six ? 11 : 10), six ? 28 : 40, color, Ui6Canvas.Align.CENTER);
            }
        } else {
            c.rect(middle - 1.0F, var2 + (six ? 16 : 28), 2.0F, six ? 8.0F : 10.0F, HudLook.alpha(color, alpha * 0.5F));
            c.text(HudLook.text(), var8, middle, var2 + (six ? 28 : 40), six ? 15 : 18, color, Ui6Canvas.Align.CENTER);
        }
    }

    private int method16659(int var1, int var2) {
        int var5 = Math.abs(var2 - var1) % 360;
        return var5 <= 180 ? var5 : 360 - var5;
    }

    private ArrayList<Integer> method16660(int var1, int var2) {
        int var5 = this.method16661(var1);
        ArrayList<Integer> var6 = new ArrayList<>();

        for (int var7 = var5 - 15 * var2; var7 < var5; var7 += 15) {
            var6.add((int) this.method16662((float) var7));
        }

        for (int var8 = var5; var8 < var5 + 15 * (var2 + 1); var8 += 15) {
            var6.add((int) this.method16662((float) var8));
        }

        return var6;
    }

    private int method16661(int var1) {
        return (var1 + 7) / 15 * 15;
    }

    public float method16662(float var1) {
        var1 %= 360.0F;
        if (var1 < 0.0F) {
            var1 += 360.0F;
        }

        return var1;
    }
}
