package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.mixin.combat.HudTitleAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Server titles and subtitles in thin, widely tracked Jello type with a soft glow, fading in and out slowly, instead
 * of vanilla's big bold text. It follows the server's own fade-in, stay and fade-out times, eased and smoothed by a
 * spring. Settings: size, position, and "Keep server colours".
 * <p>Opt-in and Legit-safe. While it is on, {@code mixin.combat.HudRestyleMixin} skips vanilla's title (the action
 * bar stays vanilla); off, vanilla is untouched. It is a movable HUD element: "Position" picks the place until it is
 * moved in the HUD editor, and the editor's place wins from then on.
 * <p>Beta 5: the Jello style of the Titles module ({@code render.tweaks.TitlesTweaks}), which owns the settings
 * ({@value #SIZE}, {@value #POSITION}, {@value #KEEP_COLORS}); it was the "Titles Restyle" module before, whose "Size"
 * is now the shared "Title scale".
 */
public final class TitlesRestyle {
    public static final String SIZE = "Title scale";
    public static final String POSITION = "Position";
    public static final String KEEP_COLORS = "Keep server colours";

    private final Module module;
    private final BooleanSupplier on;

    /** Registers the title element; {@code on} says when {@code module} (on) draws in this style. Call from its constructor. */
    public TitlesRestyle(Module module, BooleanSupplier on) {
        this.module = module;
        this.on = on;
        HudRegistry.register(new Title(this));
    }

    /** True while the restyle replaces vanilla's title. */
    public boolean replacesVanilla() {
        return InfoStyle.live(this.module) && this.on.getAsBoolean();
    }

    /** The title, a movable HUD element. */
    static final class Title implements SigmaHudElement {
        private static final float SUB_GAP = 8.0F;
        private static final float MARGIN = 16.0F;

        private final TitlesRestyle module;
        private final Spring alpha = new Spring(0.0F, Spring.SOFT_OMEGA);
        private @Nullable Component title;
        private @Nullable Component subtitle;
        private List<InfoStyle.Run> titleRuns = List.of();
        private List<InfoStyle.Run> subtitleRuns = List.of();

        Title(TitlesRestyle module) {
            this.module = module;
        }

        @Override
        public String id() {
            return "sigma.titles.restyle";
        }

        @Override
        public String displayName() {
            return "Titles";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.CENTER;
        }

        @Override
        public int defaultOffsetX() {
            return 0;
        }

        @Override
        public int defaultOffsetY() {
            int height = HudState.height();
            return switch (this.module.module.getStringSettingValueByName(POSITION)) {
                case "High" -> -height / 4;
                case "Low" -> height / 6;
                default -> -height / 9;
            };
        }

        @Override
        public boolean isVisible() {
            return this.module.replacesVanilla();
        }

        private float textScale() {
            return InfoStyle.scale() * this.module.module.getNumberValueBySettingName(SIZE);
        }

        private static float tracking(HudUx.Font font) {
            return HudUx.height(font) * 0.09F;
        }

        private static float trackedWidth(HudUx.Font font, List<InfoStyle.Run> runs) {
            String plain = InfoStyle.plain(runs);
            return HudUx.width(font, plain) + Math.max(0, plain.length() - 1) * tracking(font);
        }

        /** {width, height} before scaling. */
        private float[] measure(List<InfoStyle.Run> title, List<InfoStyle.Run> subtitle) {
            HudUx.Font big = HudUx.LIGHT50;
            float w = trackedWidth(big, title);
            float h = HudUx.height(big);
            if (!subtitle.isEmpty()) {
                w = Math.max(w, trackedWidth(HudUx.LIGHT20, subtitle));
                h += SUB_GAP + HudUx.height(HudUx.LIGHT20);
            }
            return new float[]{w + 2 * MARGIN, h + 2 * MARGIN};
        }

        @Override
        public Size size() {
            List<InfoStyle.Run> title = this.titleRuns;
            List<InfoStyle.Run> subtitle = this.subtitleRuns;
            if (title.isEmpty()) {
                title = sampleTitle();
                subtitle = sampleSubtitle();
            }
            float[] size = this.measure(title, subtitle);
            float s = this.textScale();
            return new Size((int) Math.ceil(size[0] * s), (int) Math.ceil(size[1] * s));
        }

        @Override
        public void render(float partialTicks) {
            Minecraft mc = Minecraft.getInstance();
            float target = this.read(mc, partialTicks);
            this.alpha.target(target);
            float a = this.alpha.get();

            List<InfoStyle.Run> title = this.titleRuns;
            List<InfoStyle.Run> subtitle = this.subtitleRuns;
            boolean sample = false;
            if (a < 0.01F && InfoStyle.editorOpen()) {
                title = sampleTitle();
                subtitle = sampleSubtitle();
                a = 1.0F;
                sample = true;
            }
            if (a < 0.01F || title.isEmpty()) {
                return;
            }

            float[] size = this.measure(title, subtitle);
            InfoStyle.push(this.textScale());
            try {
                // A slow rise as it fades in, a slow sink as it fades out.
                float rise = sample ? 0.0F : (1.0F - a) * 6.0F;
                List<InfoStyle.Run> shownTitle = title;
                List<InfoStyle.Run> shownSubtitle = subtitle;
                float shownAlpha = a;
                HudUx.frame(() -> this.draw(shownTitle, shownSubtitle, size[0], rise, shownAlpha));
            } finally {
                InfoStyle.pop();
            }
        }

        /** Copies the title out of vanilla's Hud and returns vanilla's fade (0 to 1), eased. */
        private float read(Minecraft mc, float partialTicks) {
            if (mc.player == null) {
                return 0.0F;
            }
            HudTitleAccessor hud = (HudTitleAccessor) (Object) mc.gui.hud;
            Component title = hud.sigmaInfo$title();
            int time = hud.sigmaInfo$titleTime();
            if (title == null || time <= 0) {
                return 0.0F;
            }
            Component subtitle = hud.sigmaInfo$subtitle();
            if (title != this.title || subtitle != this.subtitle) {
                this.title = title;
                this.subtitle = subtitle;
                this.titleRuns = InfoStyle.runs(title, 0xFFFFFFFF);
                this.subtitleRuns = subtitle == null ? List.of() : InfoStyle.runs(subtitle, 0xFFFFFFFF);
            }

            int fadeIn = hud.sigmaInfo$titleFadeInTime();
            int stay = hud.sigmaInfo$titleStayTime();
            int fadeOut = hud.sigmaInfo$titleFadeOutTime();
            float t = time - partialTicks;
            float linear;
            if (time > fadeOut + stay) {
                linear = fadeIn > 0 ? (fadeIn + stay + fadeOut - t) / fadeIn : 1.0F;
            } else if (time <= fadeOut) {
                linear = fadeOut > 0 ? t / fadeOut : 1.0F;
            } else {
                linear = 1.0F;
            }
            linear = Math.max(0.0F, Math.min(1.0F, linear));
            return linear * linear * (3.0F - 2.0F * linear);
        }

        private void draw(List<InfoStyle.Run> title, List<InfoStyle.Run> subtitle, float w, float rise, float a) {
            boolean keep = this.module.module.getBooleanValueFromSettingName(KEEP_COLORS);
            HudUx.Font big = HudUx.LIGHT50;
            float y = MARGIN + rise;
            float tw = trackedWidth(big, title);
            float bigH = HudUx.height(big);

            // Soft glow: a wide, flat radial glow behind the title in its colour.
            int glowColor = keep ? HudUx.mix(title.get(0).color(), 0xFFFFFFFF, 0.35F) : 0xFFFFFFFF;
            HudUx.glow(w / 2.0F, y + bigH * 0.55F, tw * 0.62F, bigH * 0.85F, HudUx.alpha(glowColor, 0.16F * a));

            drawTracked(big, (w - tw) / 2.0F, y, title, keep, 0xFFFFFFFF, a, true);
            if (!subtitle.isEmpty()) {
                float sw = trackedWidth(HudUx.LIGHT20, subtitle);
                drawTracked(HudUx.LIGHT20, (w - sw) / 2.0F, y + bigH + SUB_GAP, subtitle, keep, 0xC8FFFFFF, a, false);
            }
        }

        /** Runs drawn a character at a time with extra tracking; {@code halo} adds a faint glow round each glyph. */
        private static void drawTracked(HudUx.Font font, float x, float y, List<InfoStyle.Run> runs, boolean keep, int color, float a,
                                        boolean halo) {
            float track = tracking(font);
            float at = x;
            float baseAlpha = ((color >>> 24) & 0xFF) / 255.0F;
            for (InfoStyle.Run run : runs) {
                int c = keep ? HudUx.mix(run.color(), 0xFFFFFFFF, 0.12F) : color | 0xFF000000;
                for (int i = 0; i < run.text().length(); i++) {
                    String ch = String.valueOf(run.text().charAt(i));
                    if (halo) {
                        int soft = HudUx.alpha(c, 0.1F * a);
                        HudUx.text(font, at - 1.5F, y, ch, soft);
                        HudUx.text(font, at + 1.5F, y, ch, soft);
                        HudUx.text(font, at, y - 1.5F, ch, soft);
                        HudUx.text(font, at, y + 1.5F, ch, soft);
                    }
                    HudUx.text(font, at, y, ch, HudUx.alpha(c, baseAlpha * a));
                    at += HudUx.advance(font, ch) + track;
                }
            }
        }

        private static List<InfoStyle.Run> sampleTitle() {
            return List.of(new InfoStyle.Run(JelloText.t("modtext.titles.sampleTitle", "Victory"), 0xFFFFFFFF));
        }

        private static List<InfoStyle.Run> sampleSubtitle() {
            return List.of(new InfoStyle.Run(JelloText.t("modtext.titles.sampleSubtitle", "You were the last one standing  ·  3 kills"), 0xFFFFFFFF));
        }
    }
}
