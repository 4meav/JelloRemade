package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ai.render.AiTripStrip;
import com.mentalfrostbyte.jello.atlas.hud.CompassMarks;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.mixin.pvptweaks.BossHealthOverlayAccessor;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of upstream {@code module/impl/gui/jello/Compass} (f07acc6b). Verbatim except 26.3 names
 * ({@code rotationYaw} → {@code getYRot()}) and the HUD-editor placement wrapper. The strip is 5 x 60 x 2 = 600 units
 * wide, centred on the window, labels from y = 30 (+60 with F3 open).
 * <p>
 * The 1.16 strip draws again for this module (user, 2026-12-17: the old compass, shorter than the Atlas strip that had
 * replaced it). New: while the status pill shows over it, the strip slides down under the pill, as the Atlas strip did,
 * and waypoints and party members show in a row under the labels ({@link CompassMarks}).
 * <p>
 * B5-AI (round 2 board r2-t1): the strip also moves down under boss bars, 19 GUI px a bar, on the same drop spring
 * (the two drops add); it hides while the player list shows and when the boss bars fill the top third of the screen.
 * Jello AI's Trip strip hangs under it ({@link AiTripStrip}); with the module off, the Trip strip draws this compass
 * itself while a trip runs ({@link #paint()}), so there is never a second one.
 */
public class Compass extends Module {
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.compass");
    /** How far the strip has slid down to clear the status pill (Sigma units). */
    private final Spring drop = new Spring(0.0F, Spring.SOFT_OMEGA);
    /** The strip's heights with nothing under the labels, with the marks row, and with the Trip strip (Sigma units). */
    private static final int LABELS = 60, MARKS = 104, TRIP = 168;
    private float @Nullable [] box;
    private long boxAt;

    public Compass() {
        super(ModuleCategory.GUI, "Compass", "Fornite style directions");
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    public ModuleHudElement hudElement() {
        return this.hudElement;
    }

    @EventTarget
    public void onRender(EventRender2DOffset eventRender2DOffset) {
        if (this.isEnabled()) {
            this.paint();
        }
    }

    /**
     * Draws the strip, its marks and, while a trip runs with the Trip strip on, the trip under it. Called by the module
     * when it is on, and by the Trip strip when it is off (B5-AI).
     */
    public void paint() {
        if (mc.player != null) {
            if (!HudState.isHudHidden() && this.hudElement.isShown() && !HudState.isPlayerListShown()) {
                int bars = bossBars();
                // vanilla stops drawing bars at a third of the screen: there the stack would reach the crosshair
                if (bars * 19.0 * HudState.guiScale() > HudState.height() / 3.0) {
                    return;
                }

                int var4 = 5;
                int var5 = 60;
                int dropped = Math.round(this.drop.get());
                int var6 = (!HudState.isDebugOpen() ? 0 : 60) + dropped;
                List<Integer> var7 = this.method16660((int) this.method16662(mc.player.getYRot()), var4);
                int var8 = var7.get(var4);
                if (var8 == 0 && this.method16662(mc.player.getYRot()) > 345.0F) {
                    var8 = 360;
                }

                int left = HudState.width() / 2 - var4 * var5;
                this.hudElement.track(left, 30 + var6, var4 * var5 * 2, 60);
                this.drop.target(this.underPill(left, 30 + var6 - dropped) + this.underBossBars(bars));
                this.hudElement.pushPlacement();

                float yaw = this.method16662(mc.player.getYRot());
                float var9 = 7.0F + yaw - (float) var8;
                double var10 = var9 / 15.0F * (float) var5;
                float centre = HudState.width() / 2;
                boolean trip = AiTripStrip.shows();
                float scale = this.hudElement.scale();
                float top = this.hudElement.screenY(30 + var6) + (this.drop.target() - dropped) * scale;
                this.box = new float[]{this.hudElement.screenX(left), top, this.hudElement.screenX(left + var4 * var5 * 2),
                        top + (trip ? TRIP : CompassMarks.any() ? MARKS : LABELS) * scale};
                this.boxAt = System.currentTimeMillis();
                HudCanvas.draw(c -> {
                    this.draw(c, var7, var10, centre, var6, yaw, trip);
                    if (trip) {
                        AiTripStrip.draw(c, centre, 30 + var6);
                    }
                });
                this.hudElement.popPlacement();
            }
        }
    }

    /**
     * The box {left, top, right, bottom} in Sigma units of the strip and the rows under it, where it slides to, while it
     * shows; else null. Look Info keeps clear of it.
     */
    public float @Nullable [] shownBox() {
        return System.currentTimeMillis() - this.boxAt < 250L ? this.box : null;
    }

    /** Boss bars on screen now. */
    private static int bossBars() {
        return ((BossHealthOverlayAccessor) mc.gui.hud.getBossOverlay()).sigmaTweaks$events().size();
    }

    /** How far the strip goes down to clear {@code bars} boss bars (Sigma units): 0 when moved or while the HUD editor is open. */
    private float underBossBars(int bars) {
        if (bars == 0 || this.hudElement.isMoved() || Ui6HudEditorScreen.isOpen()) {
            return 0.0F;
        }
        return (float) (bars * 19.0 * HudState.guiScale());
    }

    /**
     * How far the strip whose box starts at {@code left}, {@code top} (unmoved, Sigma units) goes down so the status pill
     * stays readable: 0 when the pill is hidden or elsewhere, when the strip was moved, or while the HUD editor is open.
     */
    private float underPill(int left, int top) {
        float[] pill = StatusPill.INSTANCE.shownBox();
        int right = left + 600;
        if (pill == null || this.hudElement.isMoved() || Ui6HudEditorScreen.isOpen()
                || pill[2] <= left || pill[0] >= right || pill[3] <= top || pill[1] >= top + 60) {
            return 0.0F;
        }
        return pill[3] + 4.0F - top;
    }

    /** The strip. The labels sit in the same places in both styles; only what is behind them differs. */
    private void draw(Ui6Canvas c, List<Integer> headings, double scroll, float centre, int debugShift, float yaw, boolean trip) {
        int var4 = 5;
        int var5 = 60;
        HudLook.image(c, "assets/sigma/gui/alt/shadow.png", centre - (float) (var4 * var5) * 1.5F, -40.0F,
                (float) (var4 * var5 * 2) * 1.5F, (float) (220 + debugShift), HudLook.alpha(0xFEFEFE, 0.25F));

        int var12 = 0;
        for (int var14 : headings) {
            var12++;
            double var15 = Math.max(0.0, Math.min(((double) (var12 * var5) - scroll) / (double) ((float) (var5 * var4)), 1.0));
            double var17 = Math.max(0.0, Math.min(2.25 - ((double) (var12 * var5) - scroll) / (double) ((float) (var5 * var4)), 1.0));
            float var19 = (float) Math.min(var15, var17);
            float x = centre + var12 * var5 - (int) scroll - (var4 + 1) * var5 - 2;
            this.method16658(c, x, 30 + debugShift, var5, var14, var19 * 0.8F);
        }
        CompassMarks.draw(c, centre, 30 + debugShift, yaw, trip ? AiTripStrip.marks() : null);
    }

    /** The label of a heading on the strip: a compass point at the eighths, otherwise the number (0 is south). */
    private static String direction(int heading) {
        return switch (heading) {
            case 0 -> JelloText.t("modtext.compass.south", "S");
            case 45 -> JelloText.t("modtext.compass.southwest", "SW");
            case 90 -> JelloText.t("modtext.compass.west", "W");
            case 135 -> JelloText.t("modtext.compass.northwest", "NW");
            case 180 -> JelloText.t("modtext.compass.north", "N");
            case 225 -> JelloText.t("modtext.compass.northeast", "NE");
            case 270 -> JelloText.t("modtext.compass.east", "E");
            case 315 -> JelloText.t("modtext.compass.southeast", "SE");
            default -> Integer.toString(heading);
        };
    }

    /**
     * {@code text.matches(".*\\d+.*")} without compiling the pattern every frame: an ASCII digit, and no line
     * terminator (which {@code .} does not match).
     */
    static boolean hasNumber(String text) {
        boolean digit = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\u0085' || ch == '\u2028' || ch == '\u2029') {
                return false;
            }
            digit |= ch >= '0' && ch <= '9';
        }
        return digit;
    }

    private void method16658(Ui6Canvas c, float var1, int var2, int var3, int var4, float var5) {
        String var8 = direction(var4);
        int color = HudLook.alpha(0xFEFEFE, var5);
        float middle = var1 + var3 / 2.0F;
        if (!hasNumber(var8)) {
            if (var8.length() != 1) {
                c.text(HudLook.text(), var8, middle, var2 + 20, 25, color, Ui6Canvas.Align.CENTER);
            } else {
                c.text(HudLook.strong(), var8, middle, var2 + 10, 40, color, Ui6Canvas.Align.CENTER);
            }
        } else {
            c.rect(middle - 1.0F, var2 + 28, 2.0F, 10.0F, HudLook.alpha(color, var5 * 0.5F));
            c.text(HudLook.text(), var8, middle, var2 + 40, 18, color, Ui6Canvas.Align.CENTER);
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
