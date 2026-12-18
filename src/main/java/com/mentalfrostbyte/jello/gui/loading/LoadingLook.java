package com.mentalfrostbyte.jello.gui.loading;

import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the loading screens' one layout (lane b5-splash, boards L1–L6): the hero (an icon in a field of dots, one dot per
 * chunk), small caps context, the title, one or two lines of facts, one status bar, fact chips, a quiet line and the
 * buttons, always at the same places. Positions and sizes are the boards' (1920 x 1080), scaled to the window.
 *
 * <p>Cheap on purpose: no world is drawn behind; the backdrop is one picture or gradient; about 450 small dots; a little
 * motion that only moves or fades shapes.
 */
final class LoadingLook {
    static final int WHITE = 0xFFFEFEFE;
    static final int ACCENT = 0xFF3D99F6;
    static final int AMBER = 0xFFF5B14A;
    /** b5-proxy's board 06: a join that failed at its proxy. */
    static final int RED = 0xFFE5534B;
    static final int GREEN = 0xFF34C759;

    private static final float BOARD_W = 1920.0F;
    private static final float BOARD_H = 1080.0F;
    private static final float HERO_X = 960.0F;
    private static final float HERO_Y = 350.0F;
    private static final float R_MAX = 150.0F;
    private static final int I0 = 70;
    private static final double GOLDEN = Math.toRadians(137.508);
    private static final float BAR_W = 600.0F;

    /** The backdrop and its moving layer. */
    enum Place { MENU, WORLD, NETHER, END, OVERWORLD }

    /** Dot colours: ready, working (being built), pending. */
    enum Palette {
        MENU(0xEBFEFEFE, ACCENT, 0x26FEFEFE),
        NETHER(0xFFFFB46E, 0xFFFF6A2B, 0x29FF9664),
        END(0xFFE8DEFF, 0xFFB08AFF, 0x21E1CDFF),
        OVERWORLD(0xFFDDF5CF, 0xFF8FD16A, 0x26DCFFD2),
        OFF(0x40FEFEFE, 0x40FEFEFE, 0x17FEFEFE);

        final int ready;
        final int working;
        final int pending;

        Palette(int ready, int working, int pending) {
            this.ready = ready;
            this.working = working;
            this.pending = pending;
        }
    }

    /** Part of a line: plain (light), bold (medium, full white), or in its own colour (a MOTD). */
    record Run(String text, boolean bold, int color) {
        static Run plain(String text) {
            return new Run(text, false, 0);
        }

        static Run bold(String text) {
            return new Run(text, true, 0);
        }
    }

    /**
     * A chip: its runs, after a coloured dot when {@code dot} is not 0, or after the proxy icon ({@code relay}); an
     * {@code accent} chip is tinted blue (b5-proxy's "via" chip).
     */
    record Chip(List<Run> runs, int dot, boolean relay, boolean accent) {
        static Chip of(Run... runs) {
            return new Chip(List.of(runs), 0, false, false);
        }

        static Chip dot(int color, Run... runs) {
            return new Chip(List.of(runs), color, false, false);
        }

        static Chip proxy(boolean accent, Run... runs) {
            return new Chip(List.of(runs), 0, true, accent);
        }
    }

    /** A vanilla button drawn and placed by the layout; it keeps its own behaviour, focus and narration. */
    record Button(AbstractWidget widget, String label, boolean primary) {
    }

    /** The status bar: steps (names) or one bar; {@code current} is the step under way. */
    record Status(String @Nullable [] names, int current, float fill, String left, String right, boolean indeterminate,
                  int color) {
        static Status steps(String[] names, int current, float fill, String left, String right) {
            return new Status(names, current, fill, left, right, false, ACCENT);
        }

        static Status single(float fill, String left, String right, int color) {
            return new Status(null, 0, fill, left, right, false, color);
        }

        static Status waiting(String left, String right, int color) {
            return new Status(null, 0, 0.0F, left, right, true, color);
        }
    }

    /** Everything one frame shows. */
    static final class View {
        Place place = Place.MENU;
        /** The menu art behind; otherwise the last world frame (taken near {@link #since}), or {@link #base}. */
        boolean menuArt = true;
        long since;
        int base = 0xFF2E4656;
        Palette palette = Palette.MENU;
        @Nullable Ui6Texture icon;
        float iconSize = 72.0F;
        /** Draw {@link #icon} faded (it is the greyed copy). */
        boolean grey;
        boolean badge;
        int badgeColor = AMBER;
        /** No bar (board 06): chips, buttons and the quiet line move up, the quiet line under the buttons. */
        boolean compact;
        Dots dots = Dots.EMPTY;
        String eyebrow = "";
        String title = "";
        List<List<Run>> sub = new ArrayList<>();
        @Nullable Status status;
        List<Chip> chips = new ArrayList<>();
        String quiet = "";
        List<Button> buttons = new ArrayList<>();
        String esc = "";
    }

    /** One state per dot, nearest chunk first: 0 pending, 1 working, 2 ready, 3 not yet (saving). */
    static final class Dots {
        static final Dots EMPTY = new Dots(441);
        final int count;
        final byte[] state;
        final long[] readyAt;
        long sampledAt;

        Dots(int count) {
            this.count = count;
            this.state = new byte[count];
            this.readyAt = new long[count];
        }

        /** Sets dot {@code i}; a dot turning ready fades in. */
        void set(int i, int value) {
            if (value == 2 && this.state[i] != 2) {
                this.readyAt[i] = Util.getMillis();
            }
            this.state[i] = (byte) value;
        }

        /** Fills by fraction: dots before {@code progress} ready, a thin band working (the boards' look). */
        void fraction(float progress, boolean saving) {
            for (int i = 0; i < this.count; i++) {
                float u = (float) i / this.count + jitter(i);
                int value;
                if (progress <= 0.0F) {
                    value = saving ? 3 : 0; // nothing done yet: the jitter must not light a dot
                } else if (saving) {
                    value = u < progress ? 2 : 3;
                } else if (u < progress - 0.035F) {
                    value = 2;
                } else if (u < progress + 0.045F) {
                    value = 1;
                } else {
                    value = 0;
                }
                this.set(i, value);
            }
        }

        /** True a few times a second: sample the chunks then, not every frame. */
        boolean due() {
            long now = Util.getMillis();
            if (now - this.sampledAt < 250L) {
                return false;
            }
            this.sampledAt = now;
            return true;
        }

        private static float jitter(int i) {
            int h = i * 0x9E3779B1;
            h ^= h >>> 15;
            return ((h & 0xFFFF) / 65535.0F - 0.5F) * 0.09F;
        }
    }

    private LoadingLook() {
    }

    // ------------------------------------------------------------------------------------------------ scale

    /** Window pixels per board pixel: the board fits the window; small windows keep text readable. */
    static float scale() {
        Window window = Minecraft.getInstance().getWindow();
        float w = window.getWidth();
        float h = window.getHeight();
        float fit = Math.min(w / BOARD_W, h / BOARD_H);
        return fit >= 0.75F ? fit : Math.min(0.75F, Math.min(h / 760.0F, w / 1100.0F));
    }

    // ------------------------------------------------------------------------------------------------ draw

    /** Draws {@code view} over the whole screen; false when UI 6 cannot draw (vanilla then draws its own). */
    static boolean draw(GuiGraphicsExtractor graphics, View view) {
        float scale = scale();
        float density = scale / Math.max(0.01F, Ui6Scale.get());
        try (Ui6Canvas c = new Ui6Canvas(graphics, density)) {
            if (!c.isEnabled()) {
                return false;
            }
            float rootW = c.rootWidth();
            float rootH = c.rootHeight();
            float ox = (rootW - BOARD_W) / 2.0F;
            float oy = (rootH - BOARD_H) / 2.0F;
            long now = Util.getMillis();

            backdrop(c, view, rootW, rootH, now);
            c.text(HudLook.text(), "Jello", 24.0F, 20.0F, 46.0F, WHITE, Ui6Canvas.Align.LEFT);
            if (!view.esc.isEmpty()) {
                c.text(HudLook.text(), view.esc, rootW - 46.0F, 34.0F, 24.0F, alpha(0.85F), Ui6Canvas.Align.RIGHT);
            }

            c.push();
            c.translate(ox, oy);
            hero(c, view, now);
            if (!view.eyebrow.isEmpty()) {
                spaced(c, HudLook.strong(), view.eyebrow, HERO_X, 518.0F, 12.5F, 1.0F, alpha(0.6F));
            }
            String title = c.fit(HudLook.text(), view.title, 40.0F, Math.min(1500.0F, rootW - 80.0F));
            c.text(HudLook.text(), title, HERO_X, 540.0F, 40.0F, WHITE, Ui6Canvas.Align.CENTER);
            float y = 598.0F;
            for (List<Run> line : view.sub) {
                runs(c, line, HERO_X, y, 17.5F, alpha(0.8F), 880.0F);
                y += 26.0F;
            }
            if (view.status != null) {
                status(c, view.status, now);
            }
            boolean compact = view.compact && view.status == null;
            chips(c, view.chips, compact ? 690.0F : 760.0F);
            if (!view.quiet.isEmpty()) {
                c.text(HudLook.text(), view.quiet, HERO_X, compact ? 826.0F : 804.0F, 14.0F, alpha(0.55F),
                        Ui6Canvas.Align.CENTER);
            }
            buttons(c, graphics, view.buttons, ox, oy, compact ? 760.0F : 838.0F);
            c.pop();
        }
        return true;
    }

    private static int alpha(float a) {
        return GuiUx.alpha(WHITE, a);
    }

    private static int argb(int a, int r, int g, int b) {
        return a << 24 | r << 16 | g << 8 | b;
    }

    // ---- backdrop and its layer

    private static void backdrop(Ui6Canvas c, View view, float w, float h, long now) {
        Ui6Texture art = view.menuArt ? LoadingArt.menu() : null;
        GpuTextureView world = view.menuArt ? null : LoadingBackdrop.view(view.since);
        if (art != null) {
            c.image(art, 0.0F, 0.0F, w, h, 0.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
        } else if (world != null) {
            c.texture(world, LoadingBackdrop.sampler(), 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, w, h, 0.0F, 0xFFFFFFFF);
        } else {
            c.rect(0.0F, 0.0F, w, h, view.menuArt ? 0xFF16364E : view.base);
        }
        Ui6Texture shade = LoadingArt.shade(view.place);
        if (shade != null) {
            c.image(shade, 0.0F, 0.0F, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
        }
        switch (view.place) {
            case NETHER -> embers(c, w, h, now);
            case END -> stars(c, w, h, now);
            // a warm haze from the ground up, the bottom 420 of 1080
            case OVERWORLD -> c.gradientV(0.0F, h * 0.611F, w, h * 0.389F, 0.0F, argb(0, 255, 214, 160), argb(26, 255, 214, 160));
            default -> {
            }
        }
    }

    /** 16 embers rising slowly and flickering. */
    private static void embers(Ui6Canvas c, float w, float h, long now) {
        float t = now / 1000.0F;
        for (int i = 0; i < 16; i++) {
            float x0 = w * (0.29F + 0.42F * rand(i, 1));
            float speed = 18.0F + 22.0F * rand(i, 2);
            float span = h * 0.8F;
            float y = h * 0.92F - ((rand(i, 3) * span + t * speed) % span);
            float x = x0 + (float) Math.sin(t * 0.7F + i) * 10.0F;
            float d = 2.0F + 3.0F * rand(i, 4);
            float a = 0.35F + 0.55F * (0.5F + 0.5F * (float) Math.sin(t * (1.3F + rand(i, 5)) + i * 2.1F));
            c.glow(x - d, y - d, d * 2.0F, d * 2.0F, d, 8.0F, GuiUx.alpha(0xFFFF7828, a * 0.5F));
            c.circle(x, y, d / 2.0F, GuiUx.alpha(0xFFFFB46E, a));
        }
    }

    /** 70 specks twinkling in place. */
    private static void stars(Ui6Canvas c, float w, float h, long now) {
        float t = now / 1000.0F;
        for (int i = 0; i < 70; i++) {
            float x = w * rand(i, 6);
            float y = h * rand(i, 7);
            float d = 1.0F + rand(i, 8);
            float a = 0.2F + 0.6F * (0.5F + 0.5F * (float) Math.sin(t * (0.6F + rand(i, 9)) + i));
            c.circle(x, y, d / 2.0F, GuiUx.alpha(0xFFEFE8FF, a));
        }
    }

    /** A fixed pseudo-random number in [0, 1) per (i, salt). */
    private static float rand(int i, int salt) {
        int h = i * 0x27D4EB2D + salt * 0x165667B1;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    // ---- the hero

    private static void hero(Ui6Canvas c, View view, long now) {
        Dots dots = view.dots;
        Palette palette = view.palette;
        int n = dots.count;
        float k = (float) (R_MAX / Math.sqrt(n + I0));
        // dot size follows the spacing, so any chunk count fills the same circle
        float big = 2.9F * k / (float) (R_MAX / Math.sqrt(441 + I0));
        float small = big * 0.76F;
        for (int i = 0; i < n; i++) {
            double r = k * Math.sqrt(i + I0);
            double a = (i + I0) * GOLDEN;
            float x = HERO_X + (float) (r * Math.cos(a));
            float y = HERO_Y + (float) (r * Math.sin(a));
            switch (dots.state[i]) {
                case 2 -> {
                    float fade = Math.min(1.0F, (now - dots.readyAt[i]) / 150.0F);
                    int color = fade >= 1.0F ? palette.ready : mix(palette.working, palette.ready, fade);
                    c.circle(x, y, big, color);
                }
                case 1 -> c.circle(x, y, big, palette.working);
                case 3 -> c.circle(x, y, small, 0x1FFEFEFE);
                default -> c.circle(x, y, small, palette.pending);
            }
        }

        float size = view.iconSize;
        float half = size / 2.0F;
        float radius = GuiUx.six() ? 14.0F * size / 72.0F : 0.0F;
        c.roundRect(HERO_X - half - 1.0F, HERO_Y - half - 1.0F, size + 2.0F, size + 2.0F, radius + 1.0F, 0x59000000);
        if (view.icon != null) {
            // a greyed icon (Disconnected) is already desaturated; it is drawn at .75 as on the board
            int tint = view.grey ? 0xBFFFFFFF : 0xFFFFFFFF;
            c.image(view.icon, HERO_X - half, HERO_Y - half, size, size, radius, Ui6Canvas.Fit.COVER, tint);
        }
        if (view.badge) {
            // the board's 8 px amber dot with a 3 px dark stroke
            c.circle(HERO_X + half - 4.0F, HERO_Y + half - 4.0F, 9.5F, 0xD90A0E16);
            c.circle(HERO_X + half - 4.0F, HERO_Y + half - 4.0F, 6.5F, view.badgeColor);
        }
    }

    private static int mix(int from, int to, float t) {
        int a = (int) (((from >>> 24) & 0xFF) + (((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * t);
        int r = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return argb(a, r, g, b);
    }

    // ---- text

    /** Small caps with letter spacing, centred on {@code cx}. */
    private static void spaced(Ui6Canvas c, Ui6Font font, String text, float cx, float y, float size, float spacing, int color) {
        float width = -spacing;
        for (int i = 0; i < text.length(); i++) {
            width += c.textWidth(font, String.valueOf(text.charAt(i)), size) + spacing;
        }
        float x = cx - width / 2.0F;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            x += c.text(font, ch, x, y, size, color, Ui6Canvas.Align.LEFT) + spacing;
        }
    }

    /** A centred line of runs, cut to {@code max} wide. */
    private static void runs(Ui6Canvas c, List<Run> line, float cx, float y, float size, int color, float max) {
        float width = 0.0F;
        for (Run run : line) {
            width += c.textWidth(run.bold() ? HudLook.strong() : HudLook.text(), run.text(), size);
        }
        float x = cx - Math.min(width, max) / 2.0F;
        float end = x + max;
        for (Run run : line) {
            Ui6Font font = run.bold() ? HudLook.strong() : HudLook.text();
            String text = c.fit(font, run.text(), size, Math.max(0.0F, end - x));
            if (text.isEmpty()) {
                break;
            }
            int col = run.color() != 0 ? run.color() : run.bold() ? WHITE : color;
            x += c.text(font, text, x, y, size, col, Ui6Canvas.Align.LEFT);
        }
    }

    // ---- status

    private static void status(Ui6Canvas c, Status s, long now) {
        float left = HERO_X - BAR_W / 2.0F;
        float top = 676.0F;
        c.text(HudLook.text(), s.left(), left, top, 16.0F, alpha(0.96F), Ui6Canvas.Align.LEFT);
        c.text(HudLook.text(), s.right(), left + BAR_W, top + 2.0F, 14.0F, alpha(0.62F), Ui6Canvas.Align.RIGHT);
        float barY = top + 30.0F;
        float rb = GuiUx.six() ? 2.0F : 0.0F;
        int track = 0x29FEFEFE;
        if (s.names() == null) {
            c.roundRect(left, barY, BAR_W, 4.0F, rb, track);
            if (s.indeterminate()) {
                // a third of the bar gliding across
                float phase = (now % 1600L) / 1600.0F;
                float w = BAR_W * 0.3F;
                float x = left - w + (BAR_W + w) * phase;
                float x0 = Math.max(left, x);
                float x1 = Math.min(left + BAR_W, x + w);
                if (x1 > x0) {
                    c.roundRect(x0, barY, x1 - x0, 4.0F, rb, s.color());
                }
            } else {
                float w = BAR_W * clamp(s.fill());
                if (w > 0.5F) {
                    c.roundRect(left, barY, w, 4.0F, rb, s.color());
                    sheen(c, left, barY, w, now);
                }
            }
            return;
        }

        String[] names = s.names();
        int n = names.length;
        float gap = 8.0F;
        float w = (BAR_W - (n - 1) * gap) / n;
        for (int i = 0; i < n; i++) {
            float x = left + i * (w + gap);
            c.roundRect(x, barY, w, 4.0F, rb, track);
            int label;
            String name = names[i];
            if (i < s.current()) {
                c.roundRect(x, barY, w, 4.0F, rb, s.color());
                label = alpha(0.55F);
                name = "✓ " + name;
            } else if (i == s.current()) {
                float fw = w * clamp(s.fill());
                if (fw > 0.5F) {
                    c.roundRect(x, barY, fw, 4.0F, rb, s.color());
                    sheen(c, x, barY, fw, now);
                }
                label = alpha(0.96F);
            } else {
                label = alpha(0.34F);
            }
            c.text(HudLook.strong(), c.fit(HudLook.strong(), name, 12.0F, w + gap), x + w / 2.0F, top + 42.0F, 12.0F, label,
                    Ui6Canvas.Align.CENTER);
        }
    }

    /** A soft light sliding along the filled part, once a second and a half. */
    private static void sheen(Ui6Canvas c, float x, float y, float w, long now) {
        float phase = (now % 1500L) / 1500.0F;
        float sw = Math.min(26.0F, w);
        float sx = x + (w - sw) * phase;
        c.gradientH(sx, y, sw / 2.0F, 4.0F, 0.0F, 0x00FFFFFF, 0x99FFFFFF);
        c.gradientH(sx + sw / 2.0F, y, sw / 2.0F, 4.0F, 0.0F, 0x99FFFFFF, 0x00FFFFFF);
    }

    private static float clamp(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    // ---- chips

    private static void chips(Ui6Canvas c, List<Chip> chips, float top) {
        if (chips.isEmpty()) {
            return;
        }
        float size = 13.5F;
        float pad = 13.0F;
        float gap = 8.0F;
        float[] widths = new float[chips.size()];
        float total = -gap;
        int shown = 0;
        for (Chip chip : chips) {
            float w = pad * 2.0F + (chip.dot() != 0 ? 15.0F : 0.0F) + (chip.relay() ? 23.0F : 0.0F);
            for (Run run : chip.runs()) {
                w += c.textWidth(run.bold() ? HudLook.strong() : HudLook.text(), run.text(), size);
            }
            if (total + gap + w > 1400.0F) {
                break;
            }
            widths[shown++] = w;
            total += gap + w;
        }
        float x = HERO_X - total / 2.0F;
        float radius = GuiUx.six() ? 15.0F : 2.0F;
        for (int i = 0; i < shown; i++) {
            Chip chip = chips.get(i);
            if (chip.accent()) {
                c.roundRect(x, top, widths[i], 30.0F, radius, 0x4D3D99F6, 1.0F, 0x8C78BEFF);
            } else {
                c.roundRect(x, top, widths[i], 30.0F, radius, 0x1FFEFEFE);
            }
            float tx = x + pad;
            if (chip.dot() != 0) {
                c.circle(tx + 4.0F, top + 15.0F, 4.0F, chip.dot());
                tx += 15.0F;
            }
            if (chip.relay()) {
                relay(c, tx, top + 7.0F, 16.0F, 0xFFCFE6FF);
                tx += 23.0F;
            }
            for (Run run : chip.runs()) {
                Ui6Font font = run.bold() ? HudLook.strong() : HudLook.text();
                int color = run.color() != 0 ? run.color() : run.bold() ? WHITE : alpha(0.88F);
                tx += c.text(font, run.text(), tx, top + 7.0F, size, color, Ui6Canvas.Align.LEFT);
            }
            x += widths[i] + gap;
        }
    }

    /**
     * b5-proxy's proxy icon (its boards' "relay"): your PC, the relay in the middle, the server; a 24-unit outline icon
     * drawn {@code size} wide from its top left corner.
     */
    private static void relay(Ui6Canvas c, float x, float y, float size, int color) {
        float u = size / 24.0F;
        float stroke = 1.7F * u;
        float ring = 2.2F * u + stroke / 2.0F;
        c.roundRect(x + 4.5F * u - ring, y + 12.0F * u - ring, ring * 2.0F, ring * 2.0F, ring, 0, stroke, color);
        c.roundRect(x + 19.5F * u - ring, y + 12.0F * u - ring, ring * 2.0F, ring * 2.0F, ring, 0, stroke, color);
        c.roundRect(x + 9.0F * u - stroke / 2.0F, y + 8.5F * u - stroke / 2.0F, 6.0F * u + stroke, 7.0F * u + stroke,
                1.6F * u + stroke / 2.0F, 0, stroke, color);
        c.rect(x + 6.7F * u, y + 12.0F * u - stroke / 2.0F, 2.3F * u, stroke, color);
        c.rect(x + 15.0F * u, y + 12.0F * u - stroke / 2.0F, 2.3F * u, stroke, color);
    }

    // ---- buttons

    /**
     * Draws the buttons in a centred row and moves each vanilla widget onto its drawn place (GUI units), so the
     * pointer, Tab and Enter work on what is shown.
     */
    private static void buttons(Ui6Canvas c, GuiGraphicsExtractor graphics, List<Button> buttons, float ox, float oy,
                                float top) {
        if (buttons.isEmpty()) {
            return;
        }
        float size = 15.0F;
        float pad = 24.0F;
        float gap = 12.0F;
        float height = 42.0F;
        float[] widths = new float[buttons.size()];
        float total = -gap;
        for (int i = 0; i < buttons.size(); i++) {
            widths[i] = c.textWidth(HudLook.strong(), buttons.get(i).label(), size) + pad * 2.0F;
            total += widths[i] + gap;
        }
        Window window = Minecraft.getInstance().getWindow();
        float toGui = c.unit() / ((float) window.getWidth() / Math.max(1, window.getGuiScaledWidth()));
        float mouseX = graphics.mouseX() / toGui - ox;
        float mouseY = graphics.mouseY() / toGui - oy;
        float x = HERO_X - total / 2.0F;
        float radius = GuiUx.six() ? 10.0F : 0.0F;
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i);
            AbstractWidget widget = button.widget();
            float w = widths[i];
            widget.setX(Math.round((ox + x) * toGui));
            widget.setY(Math.round((oy + top) * toGui));
            widget.setWidth(Math.max(1, Math.round(w * toGui)));
            widget.setHeight(Math.max(1, Math.round(height * toGui)));
            boolean hot = widget.active && (mouseX >= x && mouseX < x + w && mouseY >= top && mouseY < top + height
                    || widget.isFocused());
            c.push();
            c.opacity(widget.active ? 1.0F : 0.45F);
            if (button.primary()) {
                c.roundRect(x, top, w, height, radius, hot ? mix(ACCENT, 0xFFFFFFFF, 0.16F) : ACCENT);
            } else {
                c.roundRect(x, top, w, height, radius, hot ? 0x33FEFEFE : 0x1FFEFEFE, 1.0F, hot ? 0x59FEFEFE : 0x3DFEFEFE);
            }
            c.text(HudLook.strong(), button.label(), x + w / 2.0F, top + 12.0F, size, WHITE, Ui6Canvas.Align.CENTER);
            c.pop();
            x += w + gap;
        }
    }
}
