package com.mentalfrostbyte.jello.ui6.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.module.impl.gui.jello.Coords;
import com.mentalfrostbyte.jello.ui6.JelloUi;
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
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * The proof HUD element on UI 6: Jello's watermark and the coordinates line, as {@code Watermark} and the {@code Coords} module
 * draw them today, but in logical units (so they follow the GUI scale) and at the physical resolution (so they are sharp).
 *
 * <p>On while the player chose Jello UI 6 ({@link JelloUi#isUi6()}, default UI 5). {@code F9} in a dev environment flips it
 * (see {@code Ui6Dev}); {@code -Dsigma.ui6.hud=true|false} forces it at start. While it is on, the old watermark and
 * coordinates are not drawn ({@code Watermark.draw} and {@code Coords.onRender2D} check {@link #isEnabled()}), so the two
 * never overlap.
 *
 * <p>Same numbers as the old code: the watermark is 170 x 104 at the top left (centred when the debug overlay is open); the
 * coordinates are Helvetica Neue Light 18, centred at x = 85, the line's glyph centre at y = 110, 80% white with a soft shadow; while the
 * player moves they come up to full strength and size, and they fade back over about a second when the player stands still.
 */
public final class Ui6Hud {
    private static final String WATERMARK = "assets/sigma/gui/sigma/jello_watermark_2x.png";
    private static final Identifier ID = Identifier.fromNamespaceAndPath("sigma", "ui6_hud");
    private static final Spring.Params FADE_OUT = new Spring.Params(0.7F, 1.0F);
    private static final Spring.Params FADE_IN = new Spring.Params(0.18F, 1.0F);

    /** The dev override ({@code F9}, the capture runner, {@code -Dsigma.ui6.hud}); null follows the player's UI choice. */
    private static volatile @Nullable Boolean override = System.getProperty("sigma.ui6.hud") == null ? null : Boolean.getBoolean("sigma.ui6.hud");
    private static boolean registered;
    private static final Ui6Anim ANIM = new Ui6Anim();
    private static double lastX;
    private static double lastY;
    private static double lastZ;
    private static boolean hasLast;
    private static @Nullable Ui6Texture watermarkTexture;
    private static boolean watermarkTried;

    private Ui6Hud() {
    }

    /**
     * The watermark PNG with its baked-in faint dark halo (black, alpha up to 8%) removed: the old HUD never shows it (nearest
     * sampling and its blending drop it), and a mipmapped copy would show it as a grey smudge around the letters.
     */
    private static @Nullable Ui6Texture watermark() {
        if (!watermarkTried) {
            watermarkTried = true;
            try (InputStream in = Ui6Hud.class.getClassLoader().getResourceAsStream(WATERMARK)) {
                if (in != null) {
                    BufferedImage image = ImageIO.read(in);
                    BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            int p = image.getRGB(x, y);
                            boolean halo = (p >>> 24) <= 24 && (p & 0xFFFFFF) < 0x303030;
                            copy.setRGB(x, y, halo ? 0 : p);
                        }
                    }

                    watermarkTexture = Ui6Texture.of("jello watermark", copy);
                }
            } catch (IOException | RuntimeException e) {
                watermarkTexture = Ui6Texture.resource(WATERMARK);
            }
        }

        return watermarkTexture;
    }

    /** Registers the HUD element once. Drawing is a no-op while disabled. */
    public static void register() {
        if (!registered) {
            registered = true;
            HudElementRegistry.addLast(ID, Ui6Hud::extract);
        }
    }

    /** True when this HUD draws: the player chose UI 6 (in a Jello mode), or the dev override says so. */
    public static boolean isEnabled() {
        Boolean forced = override;
        if (forced != null) {
            return forced;
        }

        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello() && JelloUi.isUi6();
    }

    /** Sets the dev override. */
    public static void setEnabled(boolean value) {
        override = value;
    }

    /** Flips the HUD as a dev override ({@code F9}). */
    public static void toggle() {
        override = !isEnabled();
    }

    /** Goes back to following the player's UI choice. */
    public static void clearOverride() {
        override = null;
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!isEnabled() || mc.level == null || player == null) {
            return;
        }

        try (Ui6Canvas c = new Ui6Canvas(graphics)) {
            if (!c.isEnabled()) {
                return;
            }

            boolean debug = HudState.isDebugOpen();
            float watermarkX = debug ? c.rootWidth() * 0.5F - 85.0F : 0.0F;
            Ui6Texture watermark = watermark();
            if (watermark != null) {
                c.image(watermark, watermarkX, 0.0F, 170.0F, 104.0F, 0.0F, Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
            }

            if (debug || !coordinatesShown()) {
                return;
            }

            drawCoordinates(c, player);
        }
    }

    /** As on the old HUD: only while the Coords module is on and its HUD element is shown. */
    private static boolean coordinatesShown() {
        Coords coords = Client.getInstance().moduleManager.getModuleByClass(Coords.class);
        return coords != null && coords.isLineShown();
    }

    /** The coordinates line of {@code Coords}: centred at x = 85; the old line's digits span y = 104 to 116 at rest. */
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
        float centerY = 109.0F;
        float top = centerY - font.lineHeight(style.size()) * 0.5F;

        c.push();
        c.scaleAbout(fit * sizeScale, centerX, centerY);
        // The old text carries a blurred dark glow; there is no GPU text blur yet, so one faint offset copy stands in for it
        // (a full-strength hard copy makes thin light text look grey).
        c.text(font, text, centerX, top + 1.0F, style.size(), Ui6Color.withAlpha(0xFF000000, 0.15F * strength),
                Ui6Canvas.Align.CENTER);
        c.text(font, text, centerX, top, style.size(), Ui6Color.withAlpha(0xFFFEFEFE, 0.8F * strength),
                Ui6Canvas.Align.CENTER);
        c.pop();
    }
}
