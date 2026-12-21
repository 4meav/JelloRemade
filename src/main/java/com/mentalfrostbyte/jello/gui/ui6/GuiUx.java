package com.mentalfrostbyte.jello.gui.ui6;

import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.compat.gl.GuiBridge;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * UI 6 drawing for Jello's widget tree (the ClickGUI and the screens built from the same elements). The widgets keep
 * their layout, input and animation code; their draw methods call these where they called {@code RenderUtil}, with the
 * same numbers: Sigma units (window pixels) under the frame's current transform and scissor.
 *
 * <p>Jello 5 draws the old shapes and faces. Jello 6 gets SF text from {@link #text} everywhere, and each widget draws
 * its own surfaces where {@link #six()} is true, from the values here.
 */
public final class GuiUx {
    private record Face(int weight, int size) {
    }

    /** How strong and how wide the old blurred shadow fonts' halo is (their glyphs were blurred 18 px: faint). */
    private static final float SHADOW_STRENGTH = 0.35F;
    private static final float SHADOW_BLUR = 18.0F;

    private static final int LIGHT = 0;
    private static final int STRONG = 1;
    private static final int UI_REGULAR = 2;

    private static Map<TrueTypeFont, Face> faces;

    private GuiUx() {
    }

    // ---- style ------------------------------------------------------------------------------------------------------

    /** True in the Jello 6 style. */
    public static boolean six() {
        return JelloUi.isUi6() && !classic();
    }

    /**
     * Whether the widgets are on a Classic screen. Classic is not Jello: it has one look in both styles, and fonts UI 6
     * has no face for (the 1.16 pixel font, SF), so its text stays the old renderer's.
     */
    private static boolean classic() {
        return Client.getInstance().clientMode == ClientMode.CLASSIC;
    }

    /** The accent, opaque: the old blue in Jello 5, the player's pick in Jello 6. */
    public static int accent() {
        return 0xFF000000 | Ui6Theme.accent();
    }

    /** The colours of a light surface in the active style. */
    public static Ui6Palette palette() {
        return Ui6Palette.light();
    }

    public static float radius(String name) {
        return Ui6Tokens.radius(name);
    }

    /** {@code color} with its alpha replaced. */
    public static int alpha(int color, float alpha) {
        return HudLook.alpha(color, alpha);
    }

    // ---- shapes -----------------------------------------------------------------------------------------------------

    /** Runs {@code painter} on a canvas placed and clipped like the frame: for what has no call here. */
    public static void draw(Consumer<Ui6Canvas> painter) {
        HudCanvas.draw(painter);
    }

    /** A rectangle between two corners. */
    public static void rect(float x0, float y0, float x1, float y1, int color) {
        // the old renderer cut the lower corner to whole pixels
        float left = (int) Math.min(x0, x1);
        float top = (int) Math.min(y0, y1);
        box(left, top, Math.max(x0, x1) - left, Math.max(y0, y1) - top, color);
    }

    /** A rectangle from its corner and size. */
    public static void box(float x, float y, float w, float h, int color) {
        if (invisible(color)) {
            return;
        }
        HudCanvas.draw(GuiUx::rectShape, x, y, w, h, 0.0F, color);
    }

    public static void round(float x, float y, float w, float h, float r, int color) {
        if (invisible(color)) {
            return;
        }
        HudCanvas.draw(GuiUx::roundShape, x, y, w, h, r, color);
    }

    // HudCanvas.Shape painters: method references that capture nothing, so box, round and circle allocate no lambda.
    private static void rectShape(Ui6Canvas c, float x, float y, float w, float h, float r, int color) {
        c.rect(x, y, w, h, color);
    }

    private static void roundShape(Ui6Canvas c, float x, float y, float w, float h, float r, int color) {
        c.roundRect(x, y, w, h, r, color);
    }

    private static void circleShape(Ui6Canvas c, float cx, float cy, float diameter, float unused, float unused2, int color) {
        c.circle(cx, cy, diameter / 2.0F, color);
    }

    /** A circle by its centre and diameter. */
    public static void circle(float cx, float cy, float diameter, int color) {
        if (invisible(color)) {
            return;
        }
        HudCanvas.draw(GuiUx::circleShape, cx, cy, diameter, 0.0F, 0.0F, color);
    }

    /** A one pixel frame along the inside of the rectangle between two corners. */
    public static void frame(float x0, float y0, float x1, float y1, int color) {
        if (invisible(color)) {
            return;
        }
        draw(c -> {
            c.rect(x0, y1 - 1.0F, x1 - x0 - 1.0F, 1.0F, color);
            c.rect(x0, y0, x1 - x0 - 1.0F, 1.0F, color);
            c.rect(x0, y0 + 1.0F, 1.0F, y1 - y0 - 2.0F, color);
            c.rect(x1 - 1.0F, y0, 1.0F, y1 - y0, color);
        });
    }

    /** A frame {@code t} thick along the inside of the rectangle between two corners. */
    public static void outline(float x0, float y0, float x1, float y1, float t, int color) {
        rect(x0, y1 - t, x1 - t, y1, color);
        rect(x0, y0, x1 - t, y0 + t, color);
        rect(x0, y0 + t, x0 + t, y1 - t, color);
        rect(x1 - t, y0, x1, y1, color);
    }

    /** The old renderer's soft shadow around a box, {@code size} wide. */
    public static void shadow(float x, float y, float w, float h, float size, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        draw(c -> HudLook.softShadow(c, x, y, w, h, size, alpha));
    }

    /** A token shadow ({@code card}, {@code popover}, {@code glass}, {@code accent}, {@code knob}) under a rounded box. */
    public static void shadow(float x, float y, float w, float h, float r, String token, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        ShadowStyle style = Ui6Tokens.shadow(token);
        draw(c -> {
            c.opacity(Math.min(1.0F, alpha));
            c.shadow(x, y, w, h, r, style);
        });
    }

    /** A frosted pane over the world ({@code panel}, {@code default}, {@code dark}), with its own border and shadow. */
    public static void glass(float x, float y, float w, float h, float r, String sheet, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        draw(c -> {
            c.opacity(Math.min(1.0F, alpha));
            c.glass(x, y, w, h, r, Ui6Tokens.glass(sheet));
        });
    }

    /** The inward shadow of a pressed tile, {@code size} wide along each edge. */
    public static void innerShadow(float x, float y, float w, float h, float size, float alpha) {
        int tint = alpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha);
        image(x, y, size, h, Resources.shadowRightPNG, tint);
        image(x + w - size, y, size, h, Resources.shadowLeftPNG, tint);
        image(x, y, w, size, Resources.shadowBottomPNG, tint);
        image(x, y + h - size, w, size, Resources.shadowTopPNG, tint);
    }

    public static void triangle(float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        if (invisible(color)) {
            return;
        }
        draw(c -> c.triangle(x0, y0, x1, y1, x2, y2, 0.0F, color));
    }

    /** A colour per corner: top left, top right, bottom right, bottom left. */
    public static void gradient(float x, float y, float w, float h, float radius, int topLeft, int topRight,
                                int bottomRight, int bottomLeft) {
        draw(c -> c.gradient(x, y, w, h, radius, topLeft, topRight, bottomRight, bottomLeft));
    }

    /**
     * The white floating panel dialogs sit on, with its wide faint shadow; rounder, over a popover shadow, in Jello 6.
     */
    public static void floatingPanel(float x, float y, float w, float h, int color) {
        if (invisible(color)) {
            return;
        }
        float alpha = (color >>> 24) / 255.0F;
        if (six()) {
            float r = radius("glass");
            shadow(x, y, w, h, r, "popover", alpha);
            round(x, y, w, h, r, color);
            return;
        }
        draw(c -> {
            c.shadow(x, y, w, h, 10.0F, new ShadowStyle(0.0F, 0.0F, 22.0F, 0.0F, alpha(0, 0.1F * alpha)));
            c.roundRect(x, y, w, h, 10.0F, color);
        });
    }

    /** The twelve-spoke spinner filling the box, its brightest spoke {@code step} twelfths round from the top. */
    public static void spinner(float x, float y, float size, int step, int color) {
        if (invisible(color)) {
            return;
        }
        // the old image: spoke strengths clockwise from the top, spokes from 0.45 to 1 of the radius
        int[] strength = {250, 31, 39, 63, 77, 83, 93, 121, 152, 172, 201, 230};
        float cx = x + size / 2.0F;
        float cy = y + size / 2.0F;
        float unit = size / 60.0F;
        draw(c -> {
            for (int i = 0; i < 12; i++) {
                double angle = Math.toRadians((i + step) * 30);
                float dx = (float) Math.sin(angle);
                float dy = (float) -Math.cos(angle);
                int alpha = (color >>> 24) * strength[i] / 255;
                c.line(cx + dx * 16.0F * unit, cy + dy * 16.0F * unit, cx + dx * 27.5F * unit, cy + dy * 27.5F * unit,
                        5.0F * unit, alpha << 24 | color & 0xFFFFFF);
            }
        });
    }

    /** A chevron pointing right, turned {@code degrees} clockwise about its centre. */
    public static void chevron(float cx, float cy, float halfWidth, float halfHeight, float stroke, float degrees, int color) {
        if (invisible(color)) {
            return;
        }
        float cos = (float) Math.cos(Math.toRadians(degrees));
        float sin = (float) Math.sin(Math.toRadians(degrees));
        float[] shape = {-halfWidth, -halfHeight, halfWidth, 0.0F, -halfWidth, halfHeight};
        float[] points = new float[shape.length];
        for (int i = 0; i < shape.length; i += 2) {
            points[i] = cx + shape[i] * cos - shape[i + 1] * sin;
            points[i + 1] = cy + shape[i] * sin + shape[i + 1] * cos;
        }
        draw(c -> c.polyline(points, stroke, 0.0F, 0.0F, color));
    }

    /** An item's model in a square. It cannot fade: hidden under half opacity. */
    public static void item(ItemStack stack, float x, float y, float size) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        ItemStack shown = stack.getCount() == 0 ? new ItemStack(stack.getItem()) : stack;
        boolean flat = !six();
        draw(c -> c.item(shown, x, y, size, true, flat));
    }

    /** A line one framebuffer pixel thick. */
    public static void hairline(float x, float y, float w, int color) {
        box(x, y, w, 1.0F / Math.max(0.5F, SigmaFrame.scaleFactor), color);
    }

    /** A connected line through pairs of x, y. */
    public static void polyline(float[] points, float width, int color) {
        if (invisible(color)) {
            return;
        }
        draw(c -> c.polyline(points, width, 0.0F, 0.0F, color));
    }

    /** A black shadow {@code blur} wide, dropped {@code dy} under a rounded box, at {@code alpha} at the box's edge. */
    public static void dropShadow(float x, float y, float w, float h, float r, float blur, float dy, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        draw(c -> c.shadow(x, y, w, h, r, new ShadowStyle(0.0F, dy, blur, 0.0F, alpha(0xFF000000, alpha))));
    }

    // ---- images -----------------------------------------------------------------------------------------------------

    /** A texture the old renderer loaded, stretched over the box and tinted. */
    public static void image(float x, float y, float w, float h, Texture texture, int color) {
        if (texture == null || invisible(color)) {
            return;
        }
        draw(c -> HudLook.image(c, texture, Math.round(x), Math.round(y), Math.round(w), Math.round(h), 0.0F, color));
    }

    public static void image(float x, float y, float w, float h, Texture texture, float alpha) {
        image(x, y, w, h, texture, alpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
    }

    public static void image(float x, float y, float w, float h, Texture texture) {
        image(x, y, w, h, texture, -1);
    }

    /** Pixel art (player heads, server icons), sampled to the nearest pixel as the old renderer did. */
    public static void pixels(float x, float y, float w, float h, Texture texture, int color) {
        if (texture == null || invisible(color)) {
            return;
        }
        GpuTextureView view = GuiBridge.view(texture.getTextureID());
        if (view == null) {
            return;
        }
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        draw(c -> c.texture(view, nearest, 0.0F, 0.0F, texture.getWidth(), texture.getHeight(),
                Math.round(x), Math.round(y), Math.round(w), Math.round(h), 0.0F, color));
    }

    /**
     * The part {@code (u, v, uw, vh)}, in the image's own pixels, of pixel art, stretched over the box: to the nearest
     * pixel, or smoothed where the old screen smoothed it.
     */
    public static void pixels(float x, float y, float w, float h, Texture texture, float u, float v, float uw, float vh,
                              boolean smooth, int color) {
        if (texture == null || invisible(color)) {
            return;
        }
        GpuTextureView view = GuiBridge.view(texture.getTextureID());
        if (view == null) {
            return;
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(smooth ? FilterMode.LINEAR : FilterMode.NEAREST);
        float su = texture.getWidth() / texture.getImageWidth();
        float sv = texture.getHeight() / texture.getImageHeight();
        draw(c -> c.texture(view, sampler, u * su, v * sv, (u + uw) * su, (v + vh) * sv,
                Math.round(x), Math.round(y), Math.round(w), Math.round(h), 0.0F, color));
    }

    /** An image with rounded corners. */
    public static void rounded(float x, float y, float w, float h, float r, Texture texture, int color) {
        if (texture == null || invisible(color)) {
            return;
        }
        draw(c -> HudLook.image(c, texture, x, y, w, h, r, color));
    }

    /**
     * The part {@code (x, y, w, h)} of a rounded box {@code (bx, by, bw, bh)}: a strip or column of a rounded panel that
     * keeps the panel's outer corners.
     */
    public static void slice(float x, float y, float w, float h, float bx, float by, float bw, float bh, float r, int color) {
        if (w <= 0.0F || h <= 0.0F || invisible(color)) {
            return;
        }
        draw(c -> {
            c.clip(x, y, w, h);
            c.roundRect(bx, by, bw, bh, r, color);
        });
    }

    /** {@link #slice} of an image stretched over the box. */
    public static void slice(float x, float y, float w, float h, float bx, float by, float bw, float bh, float r,
                             Texture texture, int color) {
        if (w <= 0.0F || h <= 0.0F || texture == null || invisible(color)) {
            return;
        }
        draw(c -> {
            c.clip(x, y, w, h);
            HudLook.image(c, texture, bx, by, bw, bh, r, color);
        });
    }

    // ---- text -------------------------------------------------------------------------------------------------------

    public static void text(TrueTypeFont font, float x, float y, String text, int color) {
        text(font, x, y, text, color, FontSizeAdjust.field14488, FontSizeAdjust.field14489);
    }

    /** Text as {@code RenderUtil.drawString} placed it, with its horizontal and vertical adjustments. */
    public static void text(TrueTypeFont font, float x, float y, String text, int color,
                            FontSizeAdjust widthAdjust, FontSizeAdjust heightAdjust) {
        if (text == null || text.isEmpty() || invisible(color)) {
            return;
        }
        if (classic()) {
            RenderUtil.drawString(font, x, y, text, color, widthAdjust, heightAdjust, false);
            return;
        }
        float dx = switch (widthAdjust) {
            case NEGATE_AND_DIVIDE_BY_2 -> -width(font, text) / 2;
            case WIDTH_NEGATE -> -width(font, text);
            default -> 0;
        };
        float dy = switch (heightAdjust) {
            case NEGATE_AND_DIVIDE_BY_2 -> -font.getHeight(text) / 2;
            case HEIGHT_NEGATE -> -font.getHeight(text);
            default -> 0;
        };
        Face face = face(font);
        float left = Math.round(x + dx);
        float top = Math.round(y + dy);
        if (shadowFont(font)) {
            // The old blurred "shadow fonts" (glyphs blurred 18 px) were a faint smudge behind the text, never a
            // second sharp copy: a soft glow over the text's box, no letter shapes to line up.
            int halo = Ui6Color.withAlpha(color, (color >>> 24) / 255.0F * SHADOW_STRENGTH);
            float w = face(face).width(text, face.size());
            float size = face.size();
            draw(c -> c.glow(left, top + size * 0.2F, w, size * 0.8F, size * 0.4F, SHADOW_BLUR, halo));
            return;
        }
        draw(c -> c.text(face(face), text, left, top, face.size(), color));
    }

    /** The width {@link #text} gives {@code text}, for layout that places things after it. */
    public static int width(TrueTypeFont font, String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        if (classic()) {
            return font.getWidth(text);
        }
        Face face = face(font);
        return (int) Math.ceil(face(face).width(text, face.size(), HudLook.unit()) - 0.01F);
    }

    /**
     * Where a screen's subtitle starts, from the left of its "Jello" title: the old renderer's place in Jello 5, after
     * Jello 6's wider word.
     */
    public static int afterJello(TrueTypeFont titleFont) {
        return six() ? width(titleFont, "Jello") + 10 : 87;
    }

    /** {@code text} cut to {@code maxWidth}, ending in an ellipsis when cut. */
    public static String fit(TrueTypeFont font, String text, float maxWidth) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        Face face = face(font);
        return face(face).fit(text, face.size(), maxWidth, HudLook.unit());
    }

    private static Ui6Font face(Face face) {
        return switch (face.weight()) {
            case STRONG -> HudLook.strong();
            case UI_REGULAR -> Ui6Font.get("uiRegular");
            default -> HudLook.text();
        };
    }

    private static Face face(TrueTypeFont font) {
        if (faces == null) {
            Map<TrueTypeFont, Face> map = new IdentityHashMap<>();
            map.put(ResourceRegistry.JelloLightFont12, new Face(LIGHT, 12));
            map.put(ResourceRegistry.JelloLightFont14, new Face(LIGHT, 14));
            map.put(ResourceRegistry.JelloLightFont18, new Face(LIGHT, 18));
            map.put(ResourceRegistry.JelloLightFont18_1, new Face(LIGHT, 18));
            map.put(ResourceRegistry.JelloLightFont20, new Face(LIGHT, 20));
            map.put(ResourceRegistry.JelloLightFont22, new Face(LIGHT, 22));
            map.put(ResourceRegistry.JelloLightFont24, new Face(LIGHT, 24));
            map.put(ResourceRegistry.JelloLightFont25, new Face(LIGHT, 25));
            map.put(ResourceRegistry.JelloLightFont28, new Face(LIGHT, 28));
            map.put(ResourceRegistry.JelloLightFont36, new Face(LIGHT, 36));
            map.put(ResourceRegistry.JelloLightFont40, new Face(LIGHT, 40));
            map.put(ResourceRegistry.JelloLightFont50, new Face(LIGHT, 50));
            map.put(ResourceRegistry.JelloMediumFont20, new Face(STRONG, 20));
            map.put(ResourceRegistry.JelloMediumFont20_1, new Face(STRONG, 20));
            map.put(ResourceRegistry.JelloMediumFont25, new Face(STRONG, 25));
            map.put(ResourceRegistry.JelloMediumFont40, new Face(STRONG, 40));
            map.put(ResourceRegistry.JelloMediumFont50, new Face(STRONG, 50));
            // Helvetica regular has no UI 6 face; its one job here is to stand out from the light one
            map.put(ResourceRegistry.RegularFont20, new Face(STRONG, 20));
            map.put(Resources.regular25, new Face(UI_REGULAR, 25));
            map.put(Resources.regular28, new Face(UI_REGULAR, 28));
            faces = map;
        }
        Face face = faces.get(font);
        // a font not listed: the light face at about its size
        return face != null ? face : new Face(LIGHT, Math.round(font.getHeight() * 0.8F));
    }

    /** The fonts built with blurred glyphs ({@code ResourceRegistry.getFont2}): shadows, drawn as a halo. */
    private static boolean shadowFont(TrueTypeFont font) {
        return font == ResourceRegistry.JelloLightFont18_1 || font == ResourceRegistry.JelloMediumFont20_1;
    }

    private static boolean invisible(int color) {
        return (color >>> 24) == 0;
    }
}
