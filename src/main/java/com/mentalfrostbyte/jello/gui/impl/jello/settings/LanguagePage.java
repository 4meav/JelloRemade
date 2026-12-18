package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.i18n.LanguageFonts;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * The language choice (lane b5-settings, board S03): Interface's "Change" opens it inside the card, "‹ Interface" or Esc
 * goes back. "Same as Minecraft" first, then each language in its own words with its name in the player's language
 * beside it, and how far each is, as in the launcher: "Not translated yet" without a file, "N% done" (greyed) under
 * 90%, then "Draft · N% reviewed" until a native speaker has checked it. A click picks one; it is saved at once.
 *
 * <p>Names in Cyrillic and CJK the Jello face lacks draw through {@code FallbackFonts} (the language's downloaded font,
 * the system's closest font, or Minecraft's own unifont), so they always draw. While the language in use downloads its
 * font, its row says so in place of its progress.
 */
final class LanguagePage implements SettingsPage {
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = 0xFF757575;
    private static final int ACCENT = UxRender.ACCENT;
    private static final int HAIRLINE = 0xFFEFEFEF;
    private static final int RING = 0xFFC9CCD1;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};

    private record Hit(int x1, int y1, int x2, int y2, Runnable run) {
        boolean contains(int x, int y) {
            return x >= this.x1 && x < this.x2 && y >= this.y1 && y < this.y2;
        }
    }

    private final Runnable back;
    private final Consumer<@Nullable JelloLanguage> choose;
    private final List<Hit> hits = new ArrayList<>();

    // Sizes for this window (measure()).
    private float k;
    private int width;
    private TrueTypeFont backFont;
    private TrueTypeFont headingFont;
    private TrueTypeFont descFont;
    private TrueTypeFont labelFont;
    private TrueTypeFont nativeFont;
    private TrueTypeFont smallFont;
    private int backY;
    private int backSize;
    private int headingY;
    private int descY;
    private int listTop;
    private int sameH;
    private int sameLabelY;
    private int sameSubY;
    private int sameCheckY;
    private int rowH;
    private int nameY;
    private int statusY;
    private int checkY;
    private int check;
    private int gap;
    private int noteGap;
    /** The note under the list, wrapped to the page: some languages need two lines. */
    private List<String> note = List.of();

    /** {@code back}: close the page; {@code choose}: the player picked a language (null: Same as Minecraft). */
    LanguagePage(Runnable back, Consumer<@Nullable JelloLanguage> choose) {
        this.back = back;
        this.choose = choose;
    }

    private int m(int compact, int full) {
        return Math.round(compact + (full - compact) * this.k);
    }

    private TrueTypeFont light(int compact, int full) {
        float size = compact + (full - compact) * this.k;
        int best = 0;
        for (int i = 1; i < LIGHT_SIZES.length; i++) {
            if (Math.abs(LIGHT_SIZES[i] - size) < Math.abs(LIGHT_SIZES[best] - size)) {
                best = i;
            }
        }
        return LIGHT[best];
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public int measure(float k, int width) {
        this.k = k;
        this.width = width;
        this.backFont = this.light(12, 18);
        this.headingFont = this.light(24, 36);
        this.descFont = this.light(12, 18);
        this.labelFont = this.light(18, 25);
        this.nativeFont = this.light(18, 24);
        this.smallFont = this.light(12, 18);
        this.backY = this.m(10, 22);
        this.backSize = this.m(12, 18);
        this.headingY = this.m(30, 54);
        this.descY = this.m(62, 102);
        this.listTop = this.m(92, 150);
        this.sameH = this.m(56, 78);
        this.sameLabelY = this.m(4, 6);
        this.sameSubY = this.m(28, 40);
        this.sameCheckY = this.m(12, 17);
        this.rowH = this.m(40, 56);
        this.nameY = this.m(8, 12);
        this.statusY = this.m(12, 17);
        this.checkY = this.m(8, 11);
        this.check = this.m(24, 34);
        this.gap = this.m(14, 22);
        this.noteGap = this.m(10, 14);
        this.note = this.wrap(this.smallFont, JelloText.t("settings.language.note",
                "Words not translated yet show in English. Module names stay English."), width, 2);
        return this.listTop + this.sameH + JelloLanguage.values().length * this.rowH + this.noteGap
                + this.note.size() * this.noteLine() + this.m(2, 4);
    }

    @Override
    public boolean keyPressed(int keyCode) {
        if (keyCode == 256) {
            this.back.run();
            return true;
        }
        return false;
    }

    /** What "Same as Minecraft" shows now: the language Minecraft maps to, or English while that one has no words yet. */
    private static JelloLanguage sameAsMinecraft() {
        JelloLanguage mapped = JelloLanguage.forMinecraft(JelloText.minecraftCode());
        return JelloText.translated(mapped) > 0.0F ? mapped : JelloLanguage.ENGLISH;
    }

    @Override
    public void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        this.hits.clear();
        int right = x + this.width;

        // Back to Interface.
        String backLabel = JelloText.t("settings.interface", "Interface");
        int backTop = top + this.backY;
        int backW = this.backSize + this.m(2, 4) + GuiUx.width(this.backFont, backLabel);
        boolean overBack = hover && mouseX >= x - 4 && mouseX < x + backW + 4 && mouseY >= backTop - 4 && mouseY < backTop + this.backFont.getHeight() + 4;
        int backColor = UxRender.alpha(overBack ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha);
        UxIcons.CHEVRON_LEFT.draw(x + this.backSize / 2.0F - 4, backTop + this.backFont.getHeight() / 2.0F, this.backSize, backColor);
        GuiUx.text(this.backFont, x + this.backSize + this.m(2, 4), backTop, backLabel, backColor);
        this.hits.add(new Hit(x - 6, backTop - 6, x + backW + 6, backTop + this.backFont.getHeight() + 6, () -> {
            UxRender.sound("clicksound");
            this.back.run();
        }));

        GuiUx.text(this.headingFont, x, top + this.headingY, JelloText.t("settings.language", "Language"), UxRender.alpha(INK, alpha));
        GuiUx.text(this.descFont, x, top + this.descY, GuiUx.fit(this.descFont,
                JelloText.t("settings.language.description", "Jello's own menus, settings and messages. Minecraft's screens follow its own language."),
                this.width), UxRender.alpha(SUB, alpha));

        String choice = JelloText.choice();
        int checkX = right - this.check;

        // Same as Minecraft: two lines.
        int y = top + this.listTop;
        boolean overSame = hover && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + this.sameH;
        this.highlight(x, y, this.sameH, overSame, alpha);
        GuiUx.text(this.labelFont, x, y + this.sameLabelY, JelloText.t("settings.language.same", "Same as Minecraft"), UxRender.alpha(INK, alpha));
        String said = JelloText.t("settings.language.same.sub", "Minecraft is set to {0}, so Jello shows {1}", JelloText.minecraftLanguageName(),
                sameAsMinecraft().nativeName());
        GuiUx.text(this.smallFont, x, y + this.sameSubY, GuiUx.fit(this.smallFont, said, checkX - this.gap - x), UxRender.alpha(SUB, alpha));
        this.drawCheck(checkX, y + this.sameCheckY, choice.isEmpty(), alpha, overSame);
        this.hits.add(new Hit(x, y, right + 6, y + this.sameH, () -> this.pick(null)));
        UxRender.hairline(x, y + this.sameH - 1, this.width, UxRender.alpha(HAIRLINE, alpha));
        y += this.sameH;

        // Each language in its own words, then its name in the player's language.
        JelloLanguage[] languages = JelloLanguage.values();
        for (int i = 0; i < languages.length; i++) {
            JelloLanguage language = languages[i];
            boolean over = hover && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + this.rowH;
            this.highlight(x, y, this.rowH, over, alpha);
            String status = status(language);
            boolean dim = language != JelloLanguage.ENGLISH && JelloText.translated(language) < 0.9F;
            int statusLeft = checkX - this.gap;
            if (!status.isEmpty()) {
                statusLeft -= GuiUx.width(this.smallFont, status);
                GuiUx.text(this.smallFont, statusLeft, y + this.statusY, status, UxRender.alpha(SUB, alpha));
            }
            int textRight = statusLeft - this.gap;
            String name = GuiUx.fit(this.nativeFont, language.nativeName(), textRight - x);
            GuiUx.text(this.nativeFont, x, y + this.nameY, name, UxRender.alpha(INK, dim ? alpha * 0.5F : alpha));
            int sx = x + GuiUx.width(this.nativeFont, name) + this.m(8, 12);
            String second = language == JelloLanguage.ENGLISH ? JelloText.t("settings.language.builtIn", "Built in") : language.displayName();
            if (sx < textRight && !second.equals(language.nativeName())) {
                float sy = y + this.nameY + (this.nativeFont.getHeight() - this.smallFont.getHeight()) * 0.7F;
                GuiUx.text(this.smallFont, sx, sy, GuiUx.fit(this.smallFont, second, textRight - sx), UxRender.alpha(SUB, alpha));
            }
            this.drawCheck(checkX, y + this.checkY, language.tag().equals(choice), alpha, over);
            this.hits.add(new Hit(x, y, right + 6, y + this.rowH, () -> this.pick(language)));
            if (i < languages.length - 1) {
                UxRender.hairline(x, y + this.rowH - 1, this.width, UxRender.alpha(HAIRLINE, alpha));
            }
            y += this.rowH;
        }

        for (int i = 0; i < this.note.size(); i++) {
            GuiUx.text(this.smallFont, x, y + this.noteGap + i * this.noteLine(), this.note.get(i), UxRender.alpha(SUB, alpha));
        }
    }

    private int noteLine() {
        return this.smallFont.getHeight() + this.m(2, 4);
    }

    /** {@code text} in at most {@code maxLines} lines of {@code width}, the last cut with an ellipsis if it must be. */
    private List<String> wrap(TrueTypeFont font, String text, int width, int maxLines) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String longer = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (line.isEmpty() || GuiUx.width(font, longer.stripTrailing()) <= width) {
                line = longer;
            } else if (lines.size() == maxLines - 1) {
                line = longer;
            } else {
                lines.add(line.stripTrailing());
                line = word;
            }
        }
        lines.add(GuiUx.fit(font, line.stripTrailing(), width));
        return lines;
    }

    /**
     * The note at a language's right: "" when it is English or checked, else how far its translation is. While the
     * language in use is getting its font ({@link LanguageFonts}), that instead.
     */
    private static String status(JelloLanguage language) {
        if (language == JelloLanguage.ENGLISH) {
            return "";
        }
        LanguageFonts.Pack pack = LanguageFonts.forLanguage(language);
        if (pack != null && language == JelloText.language()) {
            LanguageFonts.State font = LanguageFonts.state(pack);
            if (font == LanguageFonts.State.DOWNLOADING) {
                return JelloText.t("settings.language.fontDownloading", "Downloading font…");
            }
            if (font == LanguageFonts.State.FAILED) {
                return JelloText.t("settings.language.fontFailed", "Couldn't download the font");
            }
        }
        float translated = JelloText.translated(language);
        if (translated <= 0.0F) {
            return JelloText.t("settings.language.notTranslated", "Not translated yet");
        }
        if (translated < 0.9F) {
            return JelloText.t("settings.language.percentDone", "{0}% done", (int) Math.floor(translated * 100.0F));
        }
        float reviewed = JelloText.reviewed(language);
        return reviewed >= 0.99F ? "" : JelloText.t("settings.language.draft", "Draft · {0}% reviewed", (int) Math.floor(reviewed * 100.0F));
    }

    private void pick(@Nullable JelloLanguage language) {
        UxRender.sound("clicksound");
        this.choose.accept(language);
    }

    private void highlight(int x, int y, int h, boolean over, float alpha) {
        if (over) {
            UxRender.round(x - this.m(6, 10), y + 2, this.width + 2 * this.m(6, 10), h - 4, this.m(6, 8), UxRender.alpha(0x07000000, alpha));
        }
    }

    /** Jello Settings' round check: the blue disc with the white tick, or an empty ring. */
    private void drawCheck(int x, int y, boolean on, float alpha, boolean over) {
        float size = this.check;
        if (on) {
            UxRender.circle(x + size / 2.0F, y + size / 2.0F, size / 2.0F, UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.08F) : ACCENT, alpha));
            GuiUx.image(x, y, size, size, Resources.checkPNG, UxRender.alpha(UxRender.WHITE, alpha));
        } else {
            UxRender.roundStroke(x + 1.0F, y + 1.0F, size - 2.0F, size - 2.0F, size / 2.0F - 1.0F, 1.6F,
                    UxRender.alpha(over ? 0xFFA9AEB5 : RING, alpha));
        }
    }

    @Override
    public boolean click(int mouseX, int mouseY) {
        for (Hit hit : List.copyOf(this.hits)) {
            if (hit.contains(mouseX, mouseY)) {
                hit.run().run();
                return true;
            }
        }
        return false;
    }
}
