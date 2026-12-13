package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What the round-2 HUD elements (Look info, Mini Inventory, Scoreboard Restyle, Titles Restyle) share: the Jello UI
 * scale, glass and card surfaces, the glyphs the Latin-1 Jello fonts lack (check mark, heart), and server text as
 * coloured runs.
 * <p>Nothing here touches fonts or GL in a static initializer, so the modules can be built without a window (unit
 * tests build every module).
 */
final class InfoStyle {
    /** Glass: Jello's dark card, translucent, for live info. */
    static final int GLASS = 0xFF1C1F24;

    private InfoStyle() {
    }

    /**
     * The Jello UI scale these elements draw at. Lane F2 is building a client-wide setting; until it lands this is the
     * one place to hook it.
     */
    static float scale() {
        return 1.0F;
    }

    /** Starts drawing at {@link #scale()}; pair with {@link #pop()}. */
    static void push(float scale) {
        GL11.glPushMatrix();
        GL11.glScalef(scale, scale, 1.0F);
    }

    static void pop() {
        GL11.glPopMatrix();
    }

    /** True while {@code module} is on and is the instance the current client mode uses (not a stale one). */
    static boolean live(Module module) {
        Client client = Client.getInstance();
        return module.isEnabled() && client != null && client.getModule(module.getClass()) == module;
    }

    /** True while the HUD editor is open: elements with nothing to show draw a sample so they can be placed. */
    static boolean editorOpen() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null && host.getRoot() instanceof HudEditorScreen;
    }

    /** A glass surface: soft shadow, then a dark translucent rounded rectangle. */
    static void glass(float x, float y, float w, float h, float r, float alpha) {
        UxRender.shadow(x, y, w, h, r, 14.0F, 3.0F, 0.16F * alpha);
        UxRender.round(x, y, w, h, r, UxRender.alpha(GLASS, 0.62F * alpha));
    }

    /** A white card for things you inspect (UxRender's Jello panel). */
    static void card(float x, float y, float w, float h, float r, float alpha) {
        UxRender.panel(x, y, w, h, r, alpha);
    }

    /** A check mark in a {@code size} square whose top-left is (x, y). */
    static void check(float x, float y, float size, float thickness, int color) {
        UxRender.polyline(new float[]{x + size * 0.12F, y + size * 0.55F, x + size * 0.4F, y + size * 0.82F, x + size * 0.9F, y + size * 0.2F},
                thickness, color);
    }

    /** A heart in a {@code size} square whose top-left is (x, y). */
    static void heart(float x, float y, float size, int color) {
        float r = size * 0.27F;
        UxRender.circle(x + size * 0.28F, y + size * 0.34F, r, color);
        UxRender.circle(x + size * 0.72F, y + size * 0.34F, r, color);
        UxRender.convex(new float[]{x + size * 0.03F, y + size * 0.42F, x + size * 0.97F, y + size * 0.42F, x + size * 0.5F, y + size * 0.95F}, color);
    }

    /** Seconds with one decimal, "0.8 s". */
    static String seconds(float seconds) {
        return String.format(java.util.Locale.ROOT, "%.1f s", Math.max(0.0F, seconds));
    }

    // ---- server text ----------------------------------------------------------------------------------------------

    /** A run of text in one colour (ARGB, opaque). */
    record Run(String text, int color) {
    }

    /**
     * The visible text of {@code component} as runs of one colour each: the component's own colours, and legacy
     * section-sign codes inside its strings. Text with no colour gets {@code fallback}. Formatting codes (bold,
     * obfuscated, ...) are dropped: the Jello type is thin by design.
     */
    static List<Run> runs(Component component, int fallback) {
        List<Run> runs = new ArrayList<>();
        if (component == null) {
            return runs;
        }
        component.visit((style, text) -> {
            int color = colorOf(style, fallback);
            StringBuilder current = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '§' && i + 1 < text.length()) {
                    ChatFormatting code = ChatFormatting.getByCode(text.charAt(++i));
                    TextColor legacy = code == null ? null : TextColor.fromLegacyFormat(code);
                    if (legacy != null || code == ChatFormatting.RESET) {
                        add(runs, current.toString(), color);
                        current.setLength(0);
                        color = legacy != null ? 0xFF000000 | legacy.getValue() : colorOf(style, fallback);
                    }
                    continue;
                }
                current.append(c);
            }
            add(runs, current.toString(), color);
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    private static int colorOf(Style style, int fallback) {
        TextColor color = style.getColor();
        return color != null ? 0xFF000000 | color.getValue() : fallback;
    }

    private static void add(List<Run> runs, String text, int color) {
        if (text.isEmpty()) {
            return;
        }
        if (!runs.isEmpty() && runs.get(runs.size() - 1).color() == color) {
            Run last = runs.remove(runs.size() - 1);
            runs.add(new Run(last.text() + text, color));
        } else {
            runs.add(new Run(text, color));
        }
    }

    static String plain(List<Run> runs) {
        StringBuilder out = new StringBuilder();
        for (Run run : runs) {
            out.append(run.text());
        }
        return out.toString();
    }

    /** Runs from character {@code from} (inclusive) to {@code to} (exclusive) of their plain text. */
    static List<Run> slice(List<Run> runs, int from, int to) {
        List<Run> out = new ArrayList<>();
        int at = 0;
        for (Run run : runs) {
            int start = Math.max(from, at);
            int end = Math.min(to, at + run.text().length());
            if (start < end) {
                out.add(new Run(run.text().substring(start - at, end - at), run.color()));
            }
            at += run.text().length();
        }
        return out;
    }

    /** Leading and trailing spaces off the runs' plain text. */
    static List<Run> trim(List<Run> runs) {
        String text = plain(runs);
        int from = 0;
        int to = text.length();
        while (from < to && Character.isWhitespace(text.charAt(from))) {
            from++;
        }
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) {
            to--;
        }
        return slice(runs, from, to);
    }

    static int width(UxRender.Font font, List<Run> runs) {
        return UxRender.width(font, plain(runs));
    }

    /**
     * Draws runs from (x, y). With {@code keepColors} each run keeps its colour, softened toward white a little so
     * dark server colours stay readable on glass; without, everything is {@code color}. {@code alpha} fades it all.
     */
    static void drawRuns(UxRender.Font font, float x, float y, List<Run> runs, boolean keepColors, int color, float alpha) {
        float at = x;
        for (Run run : runs) {
            int c = keepColors ? UxRender.mix(run.color(), 0xFFFFFFFF, 0.12F) : color;
            UxRender.text(font, at, y, run.text(), UxRender.alpha(c, ((color >>> 24) & 0xFF) / 255.0F * alpha));
            at += UxRender.width(font, run.text());
        }
    }

    /** Fonts these elements use beyond UxRender's set; loaded on first use. */
    static final class Fonts {
        static final UxRender.Font LIGHT40 = new UxRender.Font(ResourceRegistry.JelloLightFont40);
        static final UxRender.Font LIGHT50 = new UxRender.Font(ResourceRegistry.JelloLightFont50);

        private Fonts() {
        }
    }
}
