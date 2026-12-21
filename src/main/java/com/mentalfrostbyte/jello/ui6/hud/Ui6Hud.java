package com.mentalfrostbyte.jello.ui6.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.Watermark;
import com.mentalfrostbyte.jello.hud.WatermarkHudElement;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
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
import com.mentalfrostbyte.compat.HudCompat;

/**
 * The proof HUD element on UI 6: Jello's watermark and the coordinates line, as {@code Watermark} and the {@code Coords} module
 * draw them today, at the physical resolution (so they are sharp).
 *
 * <p><b>Size.</b> These two share a stack with HUD elements the old renderer draws, which are sized in Sigma units (window
 * pixels) whatever the GUI scale. So they are too: their canvas has one unit per window pixel ({@link #density}), not the
 * GUI-scale-following logical unit of UI 6 screens. Anything that sits in that stack should draw with the same density.
 *
 * <p>Always on in a Jello mode, in both styles, with the one HUD look: the Jello 5 one (its {@code hud} tokens). While it is on, the old
 * watermark and coordinates are not drawn ({@code Watermark.draw} and {@code Coords.onRender2D} check {@link #isEnabled()}).
 * {@code F9} in a dev environment flips it off to compare with them (see {@code Ui6Dev}), and
 * {@code -Dsigma.ui6.hud=true|false} forces it at start.
 *
 * <p>Placement follows the HUD editor. The watermark is where {@link Watermark#place} says. For the coordinates, the
 * {@code Coords} module works out the place each frame (its slot in the module stack, or where the user put it) from
 * {@link #coordsBox} and hands it to {@link #showCoords}. Both are in Sigma units (window pixels), which is what the HUD
 * editor works in.
 */
public final class Ui6Hud {
    private static final String WATERMARK = "assets/sigma/gui/sigma/jello_watermark_2x.png";
    private static final Identifier ID = Identifier.fromNamespaceAndPath("sigma", "ui6_hud");
    private static final Spring.Params FADE_OUT = new Spring.Params(0.7F, 1.0F);
    private static final Spring.Params FADE_IN = new Spring.Params(0.18F, 1.0F);
    /** Where the module stack starts ({@code EventRender2DOffset}). */
    private static final float STACK_TOP = 99.0F;
    private static volatile @Nullable Place coordsPlace;

    /** The dev override ({@code F9}, the capture runner, {@code -Dsigma.ui6.hud}); null is the normal state: on. */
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
            HudCompat.addLast(ID, Ui6Hud::extract);
        }
    }

    /** True when this HUD draws: in a Jello mode, unless the dev override says otherwise. */
    public static boolean isEnabled() {
        Boolean forced = override;
        if (forced != null) {
            return forced;
        }

        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello();
    }

    /** Sets the dev override. */
    public static void setEnabled(boolean value) {
        override = value;
    }

    /** Flips the HUD as a dev override ({@code F9}). */
    public static void toggle() {
        override = !isEnabled();
    }

    /** A box in Sigma units (window pixels). */
    public record Box(int x, int y, int width, int height) {
    }

    /** Where Coords last said the line goes. */
    private record Place(int x, int y, float scale, long millis) {
    }

    /** What Coords adds to its line: the other dimension after it or under it. */
    private record Extra(String after, String under, boolean dot, int dotColour, boolean whole) {
    }

    private static final Extra NO_EXTRA = new Extra(null, null, false, 0, true);
    private static final float UNDER_SIZE = 14.0F;
    private static final float UNDER_HEIGHT = 18.0F;
    private static Extra extra = NO_EXTRA;

    /** Coords: what goes with the line this frame. Call before {@link #coordsBox}. */
    public static void setCoordsExtra(String after, String under, boolean dot, int dotColour, boolean whole) {
        extra = new Extra(after, under, dot, dotColour, whole);
    }

    private static float underWidth() {
        if (extra.under() == null) {
            return 0.0F;
        }
        Ui6Font font = Ui6Font.get(Ui6Tokens.string("hud.coords.font", "body"));
        return font.width(extra.under(), UNDER_SIZE, Ui6Scale.pixelRatio()) + (extra.dot() ? 13.0F : 0.0F);
    }

    // The last coordinates text: it is made twice a frame, and again only when a part of it changes.
    private static long textX = Long.MIN_VALUE;
    private static long textY;
    private static long textZ;
    private static @Nullable String textNumber;
    private static @Nullable String textFormat;
    private static @Nullable String textAfter;
    private static java.util.@Nullable Locale textLocale;
    private static String text = "";

    /** The format token with x, y and z filled in, then Coords' text after it. */
    private static String coordsText(String number, double x, double y, double z) {
        String format = Ui6Tokens.string("hud.coords.format", "{x} {y} {z}");
        String after = extra.after();
        java.util.Locale locale = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
        long bx = Double.doubleToRawLongBits(x);
        long by = Double.doubleToRawLongBits(y);
        long bz = Double.doubleToRawLongBits(z);
        if (bx == textX && by == textY && bz == textZ && number.equals(textNumber) && format.equals(textFormat)
                && java.util.Objects.equals(after, textAfter) && locale.equals(textLocale)) {
            return text;
        }
        String made = format
                .replace("{x}", String.format(number, x))
                .replace("{y}", String.format(number, y))
                .replace("{z}", String.format(number, z));
        if (after != null) {
            made += "  (" + after + ")";
        }
        textX = bx;
        textY = by;
        textZ = bz;
        textNumber = number;
        textFormat = format;
        textAfter = after;
        textLocale = locale;
        text = made;
        return made;
    }

    /** The coordinates line, in logical units. */
    private record Line(String text, Ui6Font font, float size, float width, float height) {
        static Line of(LocalPlayer player) {
            String number = extra.whole() ? "%.0f" : "%.1f";
            String text = coordsText(number, player.getX(), player.getY(), player.getZ());
            Ui6Font font = Ui6Font.get(Ui6Tokens.string("hud.coords.font", "body"));
            float size = Ui6Tokens.number("hud.coords.size", 18.0F);
            float unit = Ui6Scale.pixelRatio(); // physical px per Sigma unit
            float natural = font.width(text, size, unit);
            float most = Ui6Tokens.number("hud.coords.maxWidth", 150.0F) + (extra.after() == null ? 0.0F : 110.0F);
            float fit = Math.min(1.0F, most / Math.max(natural, 1.0F));
            float padding = Ui6Tokens.number("hud.coords.padding", 0.0F);
            return new Line(text, font, size * fit, natural * fit + padding * 2.0F, font.lineHeight(size, unit));
        }
    }

    /**
     * The {@code Ui6Canvas} density that makes one canvas unit one Sigma unit (a window pixel), the old HUD's unit:
     * {@code new Ui6Canvas(graphics, Ui6Hud.density())}. It is 1 at 1920x1080 with GUI scale 2 or Auto.
     */
    public static float density() {
        return Ui6Scale.pixelRatio() / Ui6Scale.get();
    }

    /** Sigma units (window pixels) per logical unit, to convert between the two. */
    public static float windowPxPerUnit() {
        return Ui6Scale.get() / Ui6Scale.pixelRatio();
    }

    /** The watermark's size in Sigma units at HUD editor size 1. */
    public static SigmaHudElement.Size watermarkSize() {
        return new SigmaHudElement.Size(Math.round(Ui6Tokens.number("hud.watermark.width", 170.0F)),
                Math.round(Ui6Tokens.number("hud.watermark.height", 104.0F)));
    }

    /**
     * The box of the coordinates line when the user has not moved it. {@code stackY} is its slot in the module stack
     * ({@code EventRender2DOffset}, 99 when nothing is above it); {@code hud.coords.centerY} is the line's middle for that
     * first slot.
     */
    public static Box coordsBox(LocalPlayer player, int stackY) {
        Line line = Line.of(player);
        int width = Math.round(Math.max(line.width(), underWidth() + 24.0F));
        int height = Math.round(line.height() + (extra.under() == null ? 0.0F : UNDER_HEIGHT));
        int x = Math.round(Ui6Tokens.number("hud.coords.centerX", 85.0F) - width * 0.5F);
        if (extra.after() != null) {
            x = Math.max(8, x); // a long line grows to the right, not off the screen
        }

        float centerY = stackY + Ui6Tokens.number("hud.coords.centerY", 109.0F) - STACK_TOP;
        return new Box(x, Math.round(centerY - line.height() * 0.5F), width, height);
    }

    /** Coords: draw the line with its top left here (Sigma units), at the HUD editor's size. Call every frame it shows. */
    public static void showCoords(int x, int y, float scale) {
        coordsPlace = new Place(x, y, scale, SigmaClock.millis());
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!isEnabled() || mc.level == null || player == null) {
            return;
        }

        try (Ui6Canvas c = new Ui6Canvas(graphics, density())) {
            if (!c.isEnabled()) {
                return;
            }

            drawWatermark(c);
            Place place = coordsPlace;
            // Coords stops reporting when the line is off, hidden in the editor, or the debug overlay is open.
            if (place != null && SigmaClock.millis() - place.millis() < 250L && !HudState.isDebugOpen()) {
                drawCoordinates(c, player, place);
            }
        }
    }

    private static void drawWatermark(Ui6Canvas c) {
        float width = Ui6Tokens.number("hud.watermark.width", 170.0F);
        float height = Ui6Tokens.number("hud.watermark.height", 104.0F);
        SigmaHudElement.Size size = watermarkSize();
        int[] at = Watermark.place(size.width(), size.height(), Math.round(Ui6Tokens.number("hud.watermark.x", 0.0F)),
                Math.round(Ui6Tokens.number("hud.watermark.y", 0.0F)));
        Ui6Texture watermark = watermark();
        if (at != null && watermark != null) {
            float scale = HudLayoutStore.scaleOf(WatermarkHudElement.ID);
            c.image(watermark, at[0], at[1], width * scale, height * scale, 0.0F, Ui6Canvas.Fit.STRETCH,
                    Ui6Color.withAlpha(0xFFFFFFFF, Ui6Tokens.number("hud.watermark.alpha", 1.0F)));
        }
    }

    private static void drawCoordinates(Ui6Canvas c, LocalPlayer player, Place place) {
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

        Line line = Line.of(player);
        float left = place.x();
        float top = place.y();
        float boxWidth = Math.max(line.width(), underWidth() + 24.0F);
        float centerX = left + boxWidth * 0.5F;
        float centerY = top + line.height() * 0.5F;
        float textTop = centerY - c.lineHeight(line.font(), line.size()) * 0.5F;
        int color = Ui6Color.mulAlpha(Ui6Tokens.color("hud.coords.color", 0xCCFEFEFE), strength);

        c.push();
        c.scaleAbout(place.scale(), left, top);
        c.scaleAbout(sizeScale, centerX, centerY);
        int shadow = Ui6Color.mulAlpha(Ui6Tokens.color("hud.coords.shadow", 0x26000000), strength);
        float blur = Ui6Tokens.number("hud.coords.shadowBlur", 0.0F);
        if (blur > 0.0F) {
            c.textGlow(line.font(), line.text(), centerX, textTop, line.size(), shadow, blur, Ui6Canvas.Align.CENTER);
        } else if (Ui6Color.alpha(shadow) > 0) {
            c.text(line.font(), line.text(), centerX, textTop + 1.0F, line.size(), shadow, Ui6Canvas.Align.CENTER);
        }

        c.text(line.font(), line.text(), centerX, textTop, line.size(), color, Ui6Canvas.Align.CENTER);
        if (extra.under() != null) {
            float underTop = top + line.height() - 3.0F;
            float underLeft = centerX - underWidth() * 0.5F;
            if (extra.dot()) {
                float middle = underTop + c.lineHeight(line.font(), UNDER_SIZE) * 0.5F;
                c.roundRect(underLeft, middle - 3.5F, 7.0F, 7.0F, 3.5F, Ui6Color.mulAlpha(extra.dotColour(), strength));
                underLeft += 13.0F;
            }
            c.text(line.font(), extra.under(), underLeft, underTop, UNDER_SIZE, Ui6Color.mulAlpha(color, 0.8F), Ui6Canvas.Align.LEFT);
        }
        c.pop();
    }
}
