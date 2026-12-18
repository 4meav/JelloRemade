package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The pictures of the tour: the blurred main-menu panorama behind it and the small drawings on its steps. The drawings
 * that show a style (the two look cards) or a fixed thing (a HUD, a head) keep their own colours, so they look the same
 * whichever style is on.
 */
public final class WelcomeArt {
    private static final String PANORAMA = "/assets/sigma/gui/background/panorama5.png";
    private static final int WHITE = 0xFFFFFFFF;
    private static final int PILL = 0x9E0E141E;
    private static final int PILL_EDGE = 0x29FFFFFF;
    private static final int NEW_EDGE = 0xFF7CC0FF;

    private static final Map<String, Ui6Texture> TEXTURES = new HashMap<>();
    private static @Nullable BufferedImage panorama;

    private WelcomeArt() {
    }

    // ------------------------------------------------------------------------------------------------ pictures

    /** The panorama's middle, blurred, over the whole screen, then darkened towards the bottom. */
    public static void background(Ui6Context ui) {
        Ui6Canvas c = ui.canvas();
        float w = ui.width();
        float h = ui.height();
        int blur = Math.round(Ui6Tokens.number("welcome.blur", 12.0F) / 4.0F);
        Ui6Texture texture = picture("back" + blur, 480, 270, 0.0F, 0.0F, 1.0F, blur);
        c.rect(0.0F, 0.0F, w, h, 0xFF0B1424);
        if (texture != null) {
            c.image(texture, -w * 0.03F, -h * 0.03F, w * 1.06F, h * 1.06F, 0.0F, Ui6Canvas.Fit.COVER, WHITE);
        }

        c.gradientV(0.0F, 0.0F, w, h, 0.0F, WelcomeKit.color("backTop"), WelcomeKit.color("backBottom"));
    }

    /** A part of the world picture: {@code fx}, {@code fy} and {@code part} are fractions of it. */
    static void world(Ui6Context ui, String key, float x, float y, float w, float h, float radius,
                      float fx, float fy, float part) {
        Ui6Texture texture = picture(key, Math.round(w * 1.5F), Math.round(h * 1.5F), fx, fy, part, 0);
        if (texture != null) {
            ui.canvas().image(texture, x, y, w, h, radius, Ui6Canvas.Fit.COVER, WHITE);
        } else {
            ui.canvas().roundRect(x, y, w, h, radius, 0xFF5B86B8);
        }
    }

    /**
     * The panorama's central 16:9 view, or the part of it that starts at {@code fx}, {@code fy} and spans {@code part} of
     * its width, cropped to {@code w} by {@code h} and box-blurred by {@code blur}.
     */
    private static @Nullable Ui6Texture picture(String key, int w, int h, float fx, float fy, float part, int blur) {
        Ui6Texture cached = TEXTURES.get(key);
        if (cached != null) {
            return cached;
        }

        BufferedImage source = panorama();
        if (source == null) {
            return null;
        }

        int viewW = Math.min(source.getWidth(), source.getHeight() * 16 / 9);
        int viewX = (source.getWidth() - viewW) / 2;
        int cropW = Math.max(1, Math.round(viewW * part));
        int cropH = Math.max(1, Math.min(source.getHeight(), Math.round(cropW * (float) h / w)));
        int cropX = viewX + Math.min(viewW - cropW, Math.round(viewW * fx));
        int cropY = Math.min(source.getHeight() - cropH, Math.round(source.getHeight() * fy));

        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, w, h, cropX, cropY, cropX + cropW, cropY + cropH, null);
        g.dispose();
        if (blur > 0) {
            for (int pass = 0; pass < 3; pass++) {
                blur(out, blur);
            }
        }

        Ui6Texture texture = Ui6Texture.of("welcome/" + key, out);
        TEXTURES.put(key, texture);
        return texture;
    }

    private static @Nullable BufferedImage panorama() {
        if (panorama == null) {
            try (InputStream in = WelcomeArt.class.getResourceAsStream(PANORAMA)) {
                panorama = in == null ? null : ImageIO.read(in);
            } catch (IOException e) {
                LogUtils.getLogger().warn("Welcome: could not read the panorama", e);
            }
        }

        return panorama;
    }

    /** One box blur, across then down, edges repeated. */
    private static void blur(BufferedImage image, int radius) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        int[] across = new int[pixels.length];
        line(pixels, across, w, h, 1, w, radius);
        line(across, pixels, h, w, w, 1, radius);
        image.setRGB(0, 0, w, h, pixels, 0, w);
    }

    private static void line(int[] from, int[] to, int length, int lines, int step, int stride, int radius) {
        int size = radius * 2 + 1;
        for (int row = 0; row < lines; row++) {
            int start = row * stride;
            for (int i = 0; i < length; i++) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int k = -radius; k <= radius; k++) {
                    int p = from[start + Math.max(0, Math.min(length - 1, i + k)) * step];
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                }

                to[start + i * step] = 0xFF000000 | r / size << 16 | g / size << 8 | b / size;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ step icons

    static void palette(Ui6Canvas c, float cx, float cy, int color) {
        c.ring(cx, cy, 13.0F, 2.6F, color);
        c.circle(cx - 6.0F, cy - 2.0F, 2.4F, color);
        c.circle(cx - 1.0F, cy - 6.5F, 2.4F, color);
        c.circle(cx + 5.5F, cy - 4.0F, 2.4F, color);
        c.circle(cx + 4.0F, cy + 6.0F, 3.4F, color);
    }

    static void keyboard(Ui6Canvas c, float cx, float cy, int color) {
        c.roundRect(cx - 15.0F, cy - 10.0F, 30.0F, 20.0F, 4.0F, 0, 2.4F, color);
        for (int i = 0; i < 4; i++) {
            c.circle(cx - 8.4F + i * 5.6F, cy - 3.4F, 1.6F, color);
        }

        c.line(cx - 7.0F, cy + 4.0F, cx + 7.0F, cy + 4.0F, 2.6F, color);
    }

    static void replay(Ui6Canvas c, float cx, float cy, int color) {
        c.arc(cx, cy, 12.0F, 2.6F, 320.0F, 300.0F, color);
        c.triangle(cx - 12.0F, cy - 13.0F, cx - 12.0F, cy - 4.0F, cx - 3.0F, cy - 6.0F, 1.0F, color);
        c.triangle(cx - 3.0F, cy - 5.0F, cx - 3.0F, cy + 5.0F, cx + 5.0F, cy, 1.0F, color);
    }

    // ------------------------------------------------------------------------------------------------ the four cards
    // Each is drawn h + r high with corners r, under a clip of h, so only the card's top corners are round.

    static void atlas(Ui6Context ui, float x, float y, float w, float h, float r) {
        world(ui, "atlas", x, y, w, h + r, r, 0.05F, 0.3F, 0.8F);
        Ui6Canvas c = ui.canvas();
        float cx = x + 72.0F;
        float cy = y + h * 0.5F;
        c.circle(cx, cy, 50.0F, 0xE6283C5A);
        c.circle(cx - 12.0F, cy + 10.0F, 17.0F, 0xFF3F7A4A);
        c.circle(cx + 18.0F, cy - 14.0F, 14.0F, 0xFF3D6FA8);
        c.ring(cx, cy, 50.0F, 3.0F, WHITE);
        c.triangle(cx - 7.0F, cy + 8.0F, cx + 7.0F, cy + 8.0F, cx, cy - 10.0F, 1.0F, 0xFF3D99F6);
        marker(ui, x + w - 172.0F, y + 34.0F, "Home 47 m", 0xFF3D99F6);
    }

    static void network(Ui6Context ui, float x, float y, float w, float h, float r) {
        Ui6Canvas c = ui.canvas();
        c.gradientV(x, y, w, h + r, r, 0xFFDCEBFB, 0xFFEEF4FC);
        int[][] heads = {{0xF0CFA8, 0xB5532A, 0x2E7D4F}, {0xE0B48A, 0x1F1F24, 0x5A3A22}, {0xC99A74, 0x2F6F8F, 0x3B5BDB},
                {0xA56F4B, 0xD9A441, 0x2E7D4F}};
        float at = x + (w - 226.0F) * 0.5F;
        for (int[] head : heads) {
            float top = y + (h - 64.0F) * 0.5F;
            c.shadow(at, top, 64.0F, 64.0F, 18.0F, new ShadowStyle(0.0F, 2.0F, 8.0F, 0.0F, 0x2E001E3C));
            c.roundRect(at, top, 64.0F, 64.0F, 18.0F, WHITE);
            head(c, at + 8.0F, top + 8.0F, 48.0F, head[0], head[1], head[2]);
            at += 54.0F;
        }
    }

    static void studio(Ui6Context ui, float x, float y, float w, float h, float r) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h + r, r, 0xFF171B23);
        float top = y + (h - 70.0F) * 0.5F;
        float thumb = (w - 48.0F - 24.0F) / 5.0F;
        for (int i = 0; i < 5; i++) {
            world(ui, "thumb" + i, x + 24.0F + i * (thumb + 6.0F), top, thumb, 34.0F, 6.0F, 0.02F + i * 0.17F, 0.35F, 0.3F);
        }

        float row = top + 57.0F;
        c.circle(x + 37.0F, row, 13.0F, 0xFFF5B14A);
        c.triangle(x + 33.0F, row - 6.0F, x + 33.0F, row + 6.0F, x + 43.0F, row, 1.0F, 0xFF04111F);
        float bar = w - 24.0F - 36.0F - 24.0F - 40.0F;
        c.roundRect(x + 60.0F, row - 2.0F, bar, 4.0F, 2.0F, 0x38FFFFFF);
        c.roundRect(x + 60.0F, row - 2.0F, bar * 0.38F, 4.0F, 2.0F, 0xFFF5B14A);
        ui.textMiddle(WelcomeKit.body(), "0:24", x + w - 24.0F, row, 12.0F, 0xBFFFFFFF, Ui6Canvas.Align.RIGHT);
    }

    static void looks(Ui6Context ui, float x, float y, float w, float h, float r) {
        Ui6Canvas c = ui.canvas();
        float half = w * 0.5F;
        c.roundRect(x, y, w, h + r, r, 0xFFE6E6E6);
        c.push();
        c.clip(x + half, y, half, h);
        c.gradientV(x, y, w, h + r, r, 0xFFBBD8F7, 0xFFE6EFFB);
        c.pop();
        float top = y + (h - 62.0F) * 0.5F;
        float left = x + (half - 96.0F) * 0.5F;
        c.shadow(left, top, 96.0F, 62.0F, 0.0F, new ShadowStyle(0.0F, 0.0F, 12.0F, 0.0F, 0x40000000));
        c.rect(left, top, 96.0F, 62.0F, 0xFFFEFEFE);
        c.rect(left + 8.0F, top + 8.0F, 50.0F, 7.0F, 0xCC010101);
        c.circle(left + 14.0F, top + 30.0F, 6.0F, 0xFF3B99FD);
        c.rect(left + 26.0F, top + 28.0F, 40.0F, 5.0F, 0xFFAAAAAA);
        float right = x + half + (half - 96.0F) * 0.5F;
        c.shadow(right, top, 96.0F, 62.0F, 16.0F, new ShadowStyle(0.0F, 8.0F, 20.0F, 0.0F, 0x40001E46));
        c.roundRect(right, top, 96.0F, 62.0F, 16.0F, 0xD9FFFFFF);
        c.roundRect(right + 8.0F, top + 8.0F, 50.0F, 7.0F, 3.5F, 0xCC1B1E23);
        c.roundRect(right + 8.0F, top + 23.0F, 26.0F, 14.0F, 7.0F, 0xFF3D99F6);
        c.circle(right + 27.0F, top + 30.0F, 5.0F, WHITE);
        c.roundRect(right + 40.0F, top + 28.0F, 32.0F, 5.0F, 2.5F, 0xFFAAAAAA);
    }

    /** A blocky head, eight pixels square. */
    static void head(Ui6Canvas c, float x, float y, float size, int skin, int hair, int eye) {
        float p = size / 8.0F;
        c.roundRect(x, y, size, size, p * 0.6F, 0xFF000000 | skin);
        c.rect(x, y, size, p * 2.0F, 0xFF000000 | hair);
        c.rect(x, y + p * 2.0F, p, p * 2.0F, 0xFF000000 | hair);
        c.rect(x + p * 7.0F, y + p * 2.0F, p, p, 0xFF000000 | hair);
        c.rect(x + p, y + p * 4.0F, p, p, WHITE);
        c.rect(x + p * 2.0F, y + p * 4.0F, p, p, 0xFF000000 | eye);
        c.rect(x + p * 5.0F, y + p * 4.0F, p, p, 0xFF000000 | eye);
        c.rect(x + p * 6.0F, y + p * 4.0F, p, p, WHITE);
        c.rect(x + p * 3.0F, y + p * 6.0F, p * 2.0F, p, 0x66401C10);
    }

    // ------------------------------------------------------------------------------------------------ the look cards

    /** The same HUD and panel in one style: {@code six} for Jello 6, else Jello 5. 350 high. */
    static void look(Ui6Context ui, boolean six, float x, float y, float w) {
        float h = 350.0F;
        float radius = six ? 12.0F : 0.0F;
        Ui6Canvas c = ui.canvas();
        world(ui, "look", x, y, w, h, radius, 0.3F, 0.1F, 0.55F);
        c.roundRect(x, y, w, h, radius, 0x1F000A18);
        ui.text(WelcomeKit.light(), "Jello", x + 16.0F, y + 10.0F, 30.0F, 0xFFFEFEFE);

        List<String> mods = List.of("Sprint", "Zoom", "Fullbright", "Keystrokes");
        float at = y + 12.0F;
        for (String mod : mods) {
            if (six) {
                float pill = ui.textWidth(WelcomeKit.body(), mod, 12.0F) + 20.0F;
                c.roundRect(x + w - 14.0F - pill, at, pill, 22.0F, 11.0F, PILL, 1.0F, PILL_EDGE);
                ui.textMiddle(WelcomeKit.body(), mod, x + w - 24.0F, at + 11.0F, 12.0F, WHITE, Ui6Canvas.Align.RIGHT);
                at += 26.0F;
            } else {
                ui.textMiddle(WelcomeKit.light(), mod, x + w - 14.0F, at + 10.0F, 15.0F, 0xFFFEFEFE,
                        Ui6Canvas.Align.RIGHT);
                at += 20.0F;
            }
        }

        float cw = 262.0F;
        float ch = 170.0F;
        float cx = x + 16.0F;
        float cy = y + h - 18.0F - ch;
        if (six) {
            c.shadow(cx, cy, cw, ch, 18.0F, new ShadowStyle(0.0F, 8.0F, 26.0F, 0.0F, 0x4D001428));
            c.gradientV(cx, cy, cw, ch, 18.0F, 0xD9FFFFFF, 0xB3FFFFFF);
            c.roundRect(cx, cy, cw, ch, 18.0F, 0, 1.0F, 0x99FFFFFF);
        } else {
            c.shadow(cx, cy, cw, ch, 0.0F, new ShadowStyle(0.0F, 0.0F, 18.0F, 0.0F, 0x59000000));
            c.rect(cx, cy, cw, ch, 0xE0FEFEFE);
        }

        int ink = six ? 0xFF1B1E23 : 0xFF010101;
        Ui6Font small = six ? WelcomeKit.body() : WelcomeKit.light();
        float left = cx + 16.0F;
        float right = cx + cw - 16.0F;
        ui.textMiddle(WelcomeKit.title(), JelloText.t("welcome.art.quickSettings", "Quick settings"), left, cy + 23.0F, 14.0F, ink);
        ui.textMiddle(small, "Sprint", left, cy + 51.0F, 13.0F, ink);
        ui.textMiddle(small, "Zoom", left, cy + 79.0F, 13.0F, ink);
        if (six) {
            c.roundRect(right - 34.0F, cy + 41.0F, 34.0F, 20.0F, 10.0F, 0xFF3D99F6);
            c.circle(right - 10.0F, cy + 51.0F, 6.0F, WHITE);
            c.roundRect(right - 34.0F, cy + 69.0F, 34.0F, 20.0F, 10.0F, 0xFFB9BEC7);
            c.circle(right - 24.0F, cy + 79.0F, 6.0F, WHITE);
        } else {
            c.circle(right - 9.0F, cy + 51.0F, 9.0F, 0xFF1D75D8);
            Ui6Icon.CHECK.draw(c, right - 9.0F, cy + 51.0F, 13.0F, WHITE);
            c.ring(right - 9.0F, cy + 79.0F, 7.5F, 1.5F, 0xFF9AA1AC);
        }

        ui.textMiddle(small, "FOV", left, cy + 107.0F, 13.0F, ink);
        float track = left + 36.0F;
        float length = right - track;
        c.roundRect(track, cy + 105.0F, length, 4.0F, six ? 2.0F : 0.0F, 0x33000000);
        c.roundRect(track, cy + 105.0F, length * 0.62F, 4.0F, six ? 2.0F : 0.0F, six ? 0xFF3D99F6 : 0xFF3B99FD);
        float knob = six ? 7.0F : 6.0F;
        c.shadow(track + length * 0.62F - knob, cy + 107.0F - knob, knob * 2.0F, knob * 2.0F, knob,
                new ShadowStyle(0.0F, 1.0F, 4.0F, 0.0F, 0x66000000));
        c.circle(track + length * 0.62F, cy + 107.0F, knob, WHITE);
        c.roundRect(left, cy + 128.0F, 84.0F, 28.0F, six ? 14.0F : 8.0F, six ? 0xFF1B6FD1 : 0xFF1D75D8);
        ui.textMiddle(WelcomeKit.body(), JelloText.t("welcome.art.done", "Done"), left + 42.0F, cy + 142.0F, 13.0F, WHITE, Ui6Canvas.Align.CENTER);
    }

    // ------------------------------------------------------------------------------------------------ the HUD preview

    /**
     * A small screen with the classic HUD and the five new pieces, those turned on numbered. 552 by 311.
     *
     * @param party names for the party card, or null for blank rows
     */
    static void hud(Ui6Context ui, float x, float y, boolean miniMap, boolean compass, boolean markers,
                    boolean partyPanel, boolean pill, String saveKey, @Nullable List<String> party) {
        Ui6Canvas c = ui.canvas();
        Ui6Font text = WelcomeKit.body();
        c.shadow(x, y, 552.0F, 311.0F, 14.0F, new ShadowStyle(0.0F, 6.0F, 20.0F, 0.0F, 0x33001428));
        world(ui, "hud", x, y, 552.0F, 311.0F, 14.0F, 0.0F, 0.0F, 1.0F);
        c.roundRect(x, y, 552.0F, 311.0F, 14.0F, 0x24000A18);
        ui.text(WelcomeKit.light(), "Jello", x + 13.0F, y + 7.0F, 26.0F, WHITE);
        ui.text(text, "120  64  -38", x + 13.0F, y + 46.0F, 11.0F, WHITE);

        // the classic pieces
        c.roundRect(x + 13.0F, y + 156.0F, 92.0F, 74.0F, 0.0F, PILL, 1.0F, PILL_EDGE);
        c.rect(x + 14.0F, y + 161.0F, 90.0F, 16.0F, 0x47FFFFFF);
        List<String> tabs = List.of("Combat", "Movement", "Player", "Render");
        for (int i = 0; i < tabs.size(); i++) {
            ui.textMiddle(text, tabs.get(i), x + 21.0F, y + 169.0F + i * 16.0F, 11.0F, WHITE);
        }

        List<String> mods = List.of("Sprint", "Zoom", "Fullbright", "Keystrokes");
        for (int i = 0; i < mods.size(); i++) {
            ui.textMiddle(text, mods.get(i), x + 541.0F, y + 16.0F + i * 15.5F, 11.0F, WHITE, Ui6Canvas.Align.RIGHT);
        }

        key(ui, "W", x + 34.0F, y + 248.0F);
        key(ui, "A", x + 13.0F, y + 269.0F);
        key(ui, "S", x + 34.0F, y + 269.0F);
        key(ui, "D", x + 55.0F, y + 269.0F);

        if (!markers) {
            // nothing in the world
        } else {
            float home = marker(ui, x + 217.0F, y + 103.0F, "Home 47 m", 0xFF3D99F6);
            dashed(c, x + 214.0F, y + 100.0F, home + 6.0F, 28.0F);
            marker(ui, x + 267.0F, y + 175.0F, "Lake Camp 178 m", 0xFF14998A);
        }

        if (miniMap) {
            float cx = x + 49.0F;
            float cy = y + 100.0F;
            c.circle(cx, cy, 34.0F, 0xBF283C5A);
            c.ring(cx, cy, 34.0F, 2.0F, WHITE);
            c.triangle(cx - 5.0F, cy + 5.0F, cx + 5.0F, cy + 5.0F, cx, cy - 7.0F, 1.0F, 0xFF3D99F6);
            for (int i = 0; i < 12; i++) {
                c.arc(cx, cy, 39.0F, 2.0F, i * 30.0F, 17.0F, NEW_EDGE);
            }

            number(ui, "1", x + 17.0F, y + 68.0F);
        }

        if (compass) {
            c.roundRect(x + 184.0F, y + 7.0F, 193.0F, 22.0F, 8.0F, PILL, 1.0F, PILL_EDGE);
            List<String> headings = List.of("W", "NW", "N", "NE", "E");
            for (int i = 0; i < headings.size(); i++) {
                ui.textMiddle(i == 2 ? WelcomeKit.title() : text, headings.get(i), x + 204.0F + i * 38.5F, y + 18.0F,
                        10.0F, WHITE, Ui6Canvas.Align.CENTER);
            }

            dashed(c, x + 181.0F, y + 4.0F, 199.0F, 28.0F);
            number(ui, "2", x + 184.0F, y + 7.0F);
        }

        if (markers) {
            number(ui, "3", x + 217.0F, y + 103.0F);
        }

        if (partyPanel) {
            c.roundRect(x + 432.0F, y + 96.0F, 109.0F, 73.0F, 10.0F, PILL, 1.0F, PILL_EDGE);
            ui.textMiddle(text, JelloText.t("welcome.art.party", "Party"), x + 441.0F, y + 109.0F, 10.5F, 0xCCFFFFFF);
            for (int i = 0; i < 3; i++) {
                float row = y + 124.0F + i * 15.0F;
                if (party != null && i < party.size()) {
                    ui.textMiddle(text, party.get(i), x + 441.0F, row, 10.5F, WHITE);
                } else {
                    c.roundRect(x + 441.0F, row - 4.0F, 8.0F, 8.0F, 2.0F, 0xCCFFFFFF);
                    c.roundRect(x + 454.0F, row - 2.5F, 46.0F - i * 6.0F, 5.0F, 2.5F, 0x99FFFFFF);
                }
            }

            dashed(c, x + 429.0F, y + 93.0F, 115.0F, 79.0F);
            number(ui, "4", x + 432.0F, y + 96.0F);
        }

        if (pill) {
            String label = JelloText.t("welcome.art.replay", "Replay · {0}", saveKey);
            float width = ui.textWidth(text, label, 10.5F) + 30.0F;
            c.roundRect(x + 85.0F, y + 11.0F, width, 20.0F, 10.0F, PILL, 1.0F, PILL_EDGE);
            c.circle(x + 97.0F, y + 21.0F, 3.5F, 0xFF3D99F6);
            ui.textMiddle(text, label, x + 105.0F, y + 21.0F, 10.5F, WHITE);
            dashed(c, x + 82.0F, y + 8.0F, width + 6.0F, 26.0F);
            number(ui, "5", x + 85.0F, y + 11.0F);
        }
    }

    /** A waypoint tag; returns its width. */
    private static float marker(Ui6Context ui, float x, float y, String label, int dot) {
        Ui6Canvas c = ui.canvas();
        float w = ui.textWidth(WelcomeKit.body(), label, 11.0F) + 35.0F;
        c.roundRect(x, y, w, 22.0F, 11.0F, PILL, 1.0F, PILL_EDGE);
        c.circle(x + 14.5F, y + 11.0F, 4.5F, dot);
        ui.textMiddle(WelcomeKit.body(), label, x + 25.0F, y + 11.0F, 11.0F, WHITE);
        return w;
    }

    private static void key(Ui6Context ui, String letter, float x, float y) {
        ui.canvas().roundRect(x, y, 18.0F, 18.0F, 3.0F, PILL, 1.0F, PILL_EDGE);
        ui.textMiddle(WelcomeKit.body(), letter, x + 9.0F, y + 9.0F, 9.0F, WHITE, Ui6Canvas.Align.CENTER);
    }

    private static void dashed(Ui6Canvas c, float x, float y, float w, float h) {
        c.polyline(new float[]{x, y, x + w, y, x + w, y + h, x, y + h, x, y}, 2.0F, 6.0F, 4.0F, NEW_EDGE);
    }

    private static void number(Ui6Context ui, String number, float cx, float cy) {
        Ui6Canvas c = ui.canvas();
        c.shadow(cx - 9.0F, cy - 9.0F, 18.0F, 18.0F, 9.0F, new ShadowStyle(0.0F, 1.0F, 3.0F, 0.0F, 0x66000000));
        c.circle(cx, cy, 9.0F, 0xFF1B6FD1);
        ui.textMiddle(WelcomeKit.title(), number, cx, cy, 11.0F, WHITE, Ui6Canvas.Align.CENTER);
    }
}
