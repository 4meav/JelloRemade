package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import org.newdawn.slick.TrueTypeFont;

/** The Jello fonts nearest a pixel size, and text cut to fit ("..."), for the Wardrobe and the emote wheel. */
final class WardrobeFonts {
    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};
    private static final int[] MEDIUM_SIZES = {20, 25, 40, 50};
    private static final TrueTypeFont[] MEDIUM = {ResourceRegistry.JelloMediumFont20, ResourceRegistry.JelloMediumFont25,
            ResourceRegistry.JelloMediumFont40, ResourceRegistry.JelloMediumFont50};

    private WardrobeFonts() {
    }

    static TrueTypeFont light(float size) {
        return nearest(LIGHT_SIZES, LIGHT, size);
    }

    static TrueTypeFont medium(float size) {
        return nearest(MEDIUM_SIZES, MEDIUM, size);
    }

    private static TrueTypeFont nearest(int[] sizes, TrueTypeFont[] fonts, float size) {
        int best = 0;
        for (int i = 1; i < sizes.length; i++) {
            if (Math.abs(sizes[i] - size) < Math.abs(sizes[best] - size)) {
                best = i;
            }
        }
        return fonts[best];
    }

    /** {@code text} cut to {@code width} with "..."; the same string when it fits. */
    static String fit(TrueTypeFont font, String text, float width) {
        if (font.getWidth(text) <= width) {
            return text;
        }
        int dots = font.getWidth("...");
        int end = text.length();
        while (end > 0 && font.getWidth(text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** {@code text} broken into lines no wider than {@code width} at spaces. */
    static java.util.List<String> wrap(TrueTypeFont font, String text, float width) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && font.getWidth(next) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
