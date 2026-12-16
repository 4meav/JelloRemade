package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.module.Module;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * One movable line of Jello HUD text for the small info modules (Speedometer, Day Counter, Direction, Toggle Sneak):
 * thin white type with a soft shadow and no box, like Coords and Compass. A second, dimmer part follows the main text
 * ("North" then "· towards -Z"), and a thin bar can sit under it (the Speedometer's).
 * <p>A line without an anchor stacks in the left module column ({@link HudColumn}), like the PvP info boxes; one with
 * an anchor starts there. Either way the HUD editor moves and resizes it, and the HUD pass keeps it inside the window.
 * <p>Fonts are looked up only when drawing, so the modules can be built without a window (unit tests build them all).
 */
final class InfoText implements HudColumn.Member {
    /** What the line shows: {@code detail} may be null, {@code bar} 0..1 or negative for none. */
    record Line(String text, String detail, float bar) {
        static Line of(String text, String detail) {
            return new Line(text, detail, -1.0F);
        }
    }

    private static final int TEXT = 0xF2FFFFFF;
    private static final float DETAIL_ALPHA = 0.7F;
    private static final float DETAIL_GAP = 5.0F;
    private static final float BAR_WIDTH = 100.0F;
    private static final float BAR_HEIGHT = 2.0F;
    private static final float BAR_GAP = 4.0F;
    /** Room for the shadow, which falls right and down. */
    private static final int SHADOW = 2;

    private final Module module;
    private final String id;
    private final Anchor anchor;
    private final IntSupplier offsetX;
    private final IntSupplier offsetY;
    private final int mainPx;
    private final int detailPx;
    private final boolean centred;
    private final Supplier<Line> live;
    private final Supplier<Line> sample;
    private final Spring shown = new Spring(0.0F, Spring.SOFT_OMEGA);
    /** The last line shown, drawn while it fades out. */
    private Line last;

    /**
     * @param anchor   where the line starts, or null for the next free place of the left module column
     * @param mainPx   size of the Jello light font for the main text (14, 18, 20 or 25)
     * @param detailPx size for the dimmer part
     * @param centred  centres the text and the bar in the line's box (the Speedometer)
     * @param live     the line now, or null for nothing (it fades out)
     * @param sample   what the HUD editor shows while there is nothing live, and the size then
     */
    InfoText(Module module, String id, Anchor anchor, IntSupplier offsetX, IntSupplier offsetY, int mainPx, int detailPx, boolean centred,
             Supplier<Line> live, Supplier<Line> sample) {
        this.module = module;
        this.id = id;
        this.anchor = anchor;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.mainPx = mainPx;
        this.detailPx = detailPx;
        this.centred = centred;
        this.live = live;
        this.sample = sample;
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public String displayName() {
        return this.module.getName();
    }

    @Override
    public boolean inColumn() {
        return this.anchor == null;
    }

    @Override
    public Anchor defaultAnchor() {
        return this.inColumn() ? HudColumn.Member.super.defaultAnchor() : this.anchor;
    }

    @Override
    public int defaultOffsetX() {
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetX() : this.offsetX.getAsInt();
    }

    @Override
    public int defaultOffsetY() {
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetY() : this.offsetY.getAsInt();
    }

    @Override
    public boolean isVisible() {
        return InfoStyle.live(this.module);
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        Line line = this.live.get();
        return this.measure(line != null ? line : this.sample.get());
    }

    @Override
    public void render(float partialTicks) {
        Line line = this.live.get();
        if (line == null && InfoStyle.editorOpen()) {
            line = this.sample.get();
        }
        this.shown.target(line != null ? 1.0F : 0.0F);
        if (line != null) {
            this.last = line;
        }
        float a = this.shown.get();
        if (a < 0.01F || this.last == null) {
            return;
        }
        this.draw(this.last, a);
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.draw(this.sample.get(), 1.0F);
    }

    // ---- layout -----------------------------------------------------------------------------------------------------

    private static HudUx.Font font(int px) {
        return switch (px) {
            case 14 -> HudUx.LIGHT14;
            case 18 -> HudUx.LIGHT18;
            case 20 -> HudUx.LIGHT20;
            default -> HudUx.LIGHT25;
        };
    }

    private float textWidth(Line line) {
        float width = HudUx.tabularWidth(font(this.mainPx), line.text());
        if (line.detail() != null) {
            width += DETAIL_GAP + HudUx.width(font(this.detailPx), line.detail());
        }
        return width;
    }

    private Size measure(Line line) {
        float s = InfoStyle.scale();
        float width = this.textWidth(line);
        float height = HudUx.height(font(this.mainPx));
        if (line.bar() >= 0.0F) {
            width = Math.max(width, BAR_WIDTH);
            height += BAR_GAP + BAR_HEIGHT;
        }
        return new Size((int) Math.ceil(width * s) + SHADOW, (int) Math.ceil(height * s) + SHADOW);
    }

    private void draw(Line line, float a) {
        float s = InfoStyle.scale();
        InfoStyle.push(s);
        try {
            HudUx.frame(() -> {
                HudUx.Font main = font(this.mainPx);
                HudUx.Font detail = font(this.detailPx);
                float box = (this.measure(line).width() - SHADOW) / s;
                float textWidth = this.textWidth(line);
                float x = this.centred ? (box - textWidth) / 2.0F : 0.0F;
                shadowed(main, x, 0.0F, line.text(), true, HudUx.alpha(TEXT, a));
                if (line.detail() != null) {
                    // the dimmer part sits on the main text's baseline
                    float dy = (HudUx.height(main) - HudUx.height(detail)) * 0.78F;
                    float dx = x + HudUx.tabularWidth(main, line.text()) + DETAIL_GAP;
                    shadowed(detail, dx, dy, line.detail(), false, HudUx.alpha(TEXT, a * DETAIL_ALPHA));
                }
                if (line.bar() >= 0.0F) {
                    float barX = this.centred ? (box - BAR_WIDTH) / 2.0F : 0.0F;
                    float barY = HudUx.height(main) + BAR_GAP;
                    float fill = Math.min(1.0F, line.bar());
                    HudUx.round(barX, barY + 1.0F, BAR_WIDTH, BAR_HEIGHT, 1.0F, HudUx.alpha(0xFF000000, 0.14F * a));
                    HudUx.round(barX, barY, BAR_WIDTH, BAR_HEIGHT, 1.0F, HudUx.alpha(0xFFFFFFFF, 0.3F * a));
                    if (fill > 0.0F) {
                        HudUx.round(barX, barY, Math.max(BAR_HEIGHT, BAR_WIDTH * fill), BAR_HEIGHT, 1.0F, HudUx.alpha(0xFFFFFFFF, 0.95F * a));
                    }
                }
            });
        } finally {
            InfoStyle.pop();
        }
    }

    /** Text with a soft drop shadow (two faint offset copies), so white text reads on sky, sand and snow. */
    private static void shadowed(HudUx.Font font, float x, float y, String text, boolean tabular, int argb) {
        float alpha = (argb >>> 24) / 255.0F;
        int far = HudUx.alpha(0xFF000000, 0.16F * alpha);
        int near = HudUx.alpha(0xFF000000, 0.38F * alpha);
        if (tabular) {
            HudUx.tabular(font, x + 1.5F, y + 2.0F, text, far);
            HudUx.tabular(font, x + 1.0F, y + 1.0F, text, near);
            HudUx.tabular(font, x, y, text, argb);
        } else {
            HudUx.text(font, x + 1.5F, y + 2.0F, text, far);
            HudUx.text(font, x + 1.0F, y + 1.0F, text, near);
            HudUx.text(font, x, y, text, argb);
        }
    }
}
