package com.mentalfrostbyte.jello.ui6.hud;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;

/**
 * The proof HUD element on UI 6: Jello's watermark and the coordinates line, as {@code Watermark} and the {@code Coords} module
 * draw them today, but in logical units (so they follow the GUI scale) and at the physical resolution (so they are sharp).
 *
 * <p>Off by default. {@code F9} in a dev environment toggles it (see {@code Ui6Dev}); {@code -Dsigma.ui6.hud=true} starts it on.
 * While it is on, the old watermark and coordinates are not drawn ({@code Watermark.draw} and {@code Coords.onRender2D} check
 * {@link #isEnabled()}), so the two never overlap.
 *
 * <p>Same numbers as the old code: the watermark is 170 x 104 at the top left (centred when the debug overlay is open); the
 * coordinates are Helvetica Neue Light 18, centred at x = 85, the line's centre at y = 99, 80% white with a soft shadow; while the
 * player moves they come up to full strength and size, and they fade back over about a second when the player stands still.
 */
public final class Ui6Hud {
    private static final String WATERMARK = "assets/sigma/gui/sigma/jello_watermark_2x.png";
    private static final Identifier ID = Identifier.fromNamespaceAndPath("sigma", "ui6_hud");
    private static final Spring.Params FADE_OUT = new Spring.Params(0.7F, 1.0F);
    private static final Spring.Params FADE_IN = new Spring.Params(0.18F, 1.0F);

    private static volatile boolean enabled = Boolean.getBoolean("sigma.ui6.hud");
    private static boolean registered;
    private static final Ui6Anim ANIM = new Ui6Anim();
    private static double lastX;
    private static double lastY;
    private static double lastZ;
    private static boolean hasLast;

    private Ui6Hud() {
    }

    /** Registers the HUD element once. Drawing is a no-op while disabled. */
    public static void register() {
        if (!registered) {
            registered = true;
            HudElementRegistry.addLast(ID, Ui6Hud::extract);
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static void toggle() {
        enabled = !enabled;
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!enabled || mc.level == null || player == null) {
            return;
        }

        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (!c.isEnabled()) {
                return;
            }

            boolean debug = HudState.isDebugOpen();
            float watermarkX = debug ? c.rootWidth() * 0.5F - 85.0F : 0.0F;
            Ui6Texture watermark = Ui6Texture.resource(WATERMARK);
            if (watermark != null) {
                c.image(watermark, watermarkX, 0.0F, 170.0F, 104.0F, 0.0F, Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
            }

            if (debug) {
                return;
            }

            drawCoordinates(c, player);
        }
    }

    /** The coordinates line of {@code Coords}: centred at x = 85, vertical centre at y = 99. */
    private static void drawCoordinates(Ui6Canvas c, LocalPlayer player) {
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        boolean moved = hasLast && (x != lastX || y != lastY || z != lastZ);
        lastX = x;
        lastY = y;
        lastZ = z;
        hasLast = true;
        boolean active = moved || !player.onGround() || player.isShiftKeyDown();

        // 0 at rest, 1 while moving; quick up, slow down (the old animation ran 1.5 s backwards).
        float p = ANIM.value01("coords", 0, active ? 1.0F : 0.0F, active ? FADE_IN : FADE_OUT);
        float strength = 0.6F + 0.4F * Math.min(1.0F, p * 5.0F);
        float sizeScale = 0.9F + 0.1F * Math.min(1.0F, p * 7.0F);

        String text = String.format("%.0f %.0f %.0f", x, y, z);
        Ui6Tokens.TypeStyle style = Ui6Tokens.type("bodyLarge");
        Ui6Font font = Ui6Font.of(style);
        float width = font.width(text, style.size());
        float fit = Math.min(1.0F, 150.0F / Math.max(width, 1.0F));
        float centerX = 85.0F;
        float centerY = 99.0F;
        float top = centerY - font.lineHeight(style.size()) * 0.5F;

        c.push();
        c.scaleAbout(fit * sizeScale, centerX, centerY);
        c.text(font, text, centerX, top + 1.0F, style.size(), Ui6Color.withAlpha(0xFF000000, 0.5F * strength),
                Ui6Canvas.Align.CENTER);
        c.text(font, text, centerX, top, style.size(), Ui6Color.withAlpha(0xFFFEFEFE, 0.8F * strength),
                Ui6Canvas.Align.CENTER);
        c.pop();
    }
}
