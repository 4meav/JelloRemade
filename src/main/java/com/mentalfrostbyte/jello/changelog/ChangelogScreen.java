package com.mentalfrostbyte.jello.changelog;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.changelog.ChangelogData.Cell;
import com.mentalfrostbyte.jello.changelog.ChangelogData.Chapter;
import com.mentalfrostbyte.jello.changelog.ChangelogData.Item;
import com.mentalfrostbyte.jello.changelog.ChangelogData.Version;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas.Align;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Screen;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The Jello 6 changelog, on UI 6 in either style: one scroll in three parts. First the cinematic "What is new" (the hero,
 * then a chapter per big feature, snapping one window at a time), then the full list (New, Improved, Fixed), then the
 * older versions, the Jello 5 history folded under them. Drawn on a 1920 x 1080 board, scaled down when the window is
 * smaller.
 *
 * <p>Wheel, drag, Page Up / Down, the arrows and Space move through it; the hero's cards, the chapter dots and the full
 * list's "What is new" / "Full list" jump. Skip, the close button and Escape leave at any time; leaving counts as seen.
 */
public final class ChangelogScreen extends Ui6Screen {
    /** The band at the top the scrolled full list stays below: clear of the "Jello" mark. */
    private static final float HEADER = 88.0F;
    private static final float BOARD_W = 1920.0F;
    private static final float BOARD_H = 1080.0F;
    /** Free scrolling in the full list, a wheel notch. */
    private static final float WHEEL_STEP = 90.0F;
    /** How fast the scroll settles: about 380 ms after the last notch. */
    private static final float SETTLE = 11.0F;
    private static final float STAGE_W = 920.0F;
    private static final float STAGE_H = 518.0F;
    private static final float CELL_W = 450.0F;
    private static final float CELL_H = 253.0F;

    private record Id(String name, int index) {
    }

    private static final Id PAGE = new Id("page", 0);

    private final @Nullable Screen parent;
    private final ChangelogData data = ChangelogData.get();
    private float scroll;
    private float target;
    private float velocity;
    private boolean dragging;
    /** The full list's height as last drawn. */
    private float fullHeight = BOARD_H;
    /** The Look chapter's divider, 0 to 1 of the stage from the left. */
    private float split = 0.5F;
    private boolean history;
    private boolean closing;
    /** A part asked for before the first frame knew the window's height: section, then pixels further down. */
    private int pendingSection = -1;
    private float pendingExtra;
    private float pendingTarget = -1.0F;

    public ChangelogScreen(@Nullable Screen parent) {
        super(Component.literal(JelloText.t("changelog.title", "Changelog")));
        this.parent = parent;
    }

    // ------------------------------------------------------------------------------------------------ scrolling

    /** The hero and the chapters, one window each; the full list starts after them. */
    private int sections() {
        return 1 + this.data.chapters().size();
    }

    private float fullTop(float h) {
        return this.sections() * h;
    }

    private float maxScroll(float h) {
        return this.fullTop(h) + Math.max(0.0F, this.fullHeight - h);
    }

    /** Wheel notches, positive up: a whole section at a time until the full list, then freely. */
    private void wheel(float notches, float h) {
        float top = this.fullTop(h);
        if (this.target < top - 1.0F || this.target <= top + 1.0F && notches > 0.0F) {
            int at = Math.round(this.target / h);
            this.jump(at - (int) Math.signum(notches), h);
        } else {
            this.target = Math.max(top, Math.min(this.maxScroll(h), this.target - notches * WHEEL_STEP));
        }
    }

    /** To section {@code index}: 0 the hero, 1 to 6 the chapters, {@link #sections()} the full list. */
    private void jump(int index, float h) {
        this.target = Math.max(0, Math.min(this.sections(), index)) * h;
    }

    /** Page Down (+1) or Page Up (-1). */
    private void page(int direction) {
        float h = this.ui.height() > 0.0F ? this.ui.height() : BOARD_H;
        if (this.target >= this.fullTop(h) + (direction > 0 ? -1.0F : 1.0F)) {
            float next = this.target + direction * h * 0.8F;
            if (next < this.fullTop(h)) {
                this.jump(this.sections() - 1, h);
            } else {
                this.target = Math.min(this.maxScroll(h), next);
            }
        } else {
            this.wheel(-direction, h);
        }
    }

    private void move(Ui6Context ui, float h) {
        float wheel = ui.input.scroll(PAGE, 0.0F, 0.0F, ui.width(), h);
        Ui6Input.State page = ui.input.widget(PAGE, 0.0F, 0.0F, ui.width(), h, false);
        if (wheel != 0.0F) {
            this.wheel(wheel, h);
        }

        float dt = ui.seconds();
        boolean drag = ui.input.takeDrag(PAGE) || page.held();
        if (drag) {
            this.target = Math.max(0.0F, Math.min(this.maxScroll(h), this.target - ui.input.deltaY()));
            this.scroll = this.target;
            this.velocity = dt > 0.0F ? -ui.input.deltaY() / dt : 0.0F;
        } else if (this.dragging) {
            if (this.target < this.fullTop(h)) {
                float flick = Math.max(-0.5F, Math.min(0.5F, this.velocity * 0.15F / h));
                this.jump(Math.round(this.target / h + flick), h);
            } else {
                this.target = Math.max(this.fullTop(h), Math.min(this.maxScroll(h), this.target + this.velocity * 0.2F));
            }
        }

        this.dragging = drag;
        this.target = Math.max(0.0F, Math.min(this.maxScroll(h), this.target));
        this.scroll += (this.target - this.scroll) * (dt <= 0.0F ? 1.0F : (float) (1.0 - Math.exp(-SETTLE * dt)));
        if (Math.abs(this.target - this.scroll) < 0.5F) {
            this.scroll = this.target;
        }
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected float density() {
        return Math.min(1.0F, Math.min(Ui6Scale.logicalWidth() / BOARD_W, Ui6Scale.logicalHeight() / BOARD_H));
    }

    @Override
    protected void draw(Ui6Context ui) {
        float w = ui.width();
        float h = ui.height();
        if (this.pendingSection >= 0) {
            this.jump(this.pendingSection, h);
            this.target += this.pendingExtra;
            this.scroll = this.target;
            this.pendingTarget = this.pendingExtra > 0.0F ? this.target : -1.0F;
            this.pendingSection = -1;
        }

        this.move(ui, h);
        Ui6Canvas c = ui.canvas();
        this.background(ui, w, h);

        float s = this.scroll / h;
        for (int k = 0; k < this.sections(); k++) {
            float d = k - s;
            if (Math.abs(d) < 1.0F) {
                if (k == 0) {
                    this.hero(ui, w, h, d);
                } else {
                    this.chapter(ui, this.data.chapters().get(k - 1), k, w, h, d);
                }
            }
        }

        float fullY = this.fullTop(h) - this.scroll;
        if (fullY < h) {
            c.push();
            c.opacity(clamp01(1.0F - fullY / h * 1.6F));
            // Scrolled up, the list slides under a header band and never reaches the "Jello" mark.
            float band = Math.max(0.0F, Math.min(HEADER, -fullY));
            c.clip(0.0F, band, w, h - band);
            this.fullList(ui, w, h, fullY);
            c.pop();
            if (band > 0.0F) {
                // A soft shade under the band, so the cut reads as a fade rather than a line.
                float k = band / HEADER;
                int edge = Ui6Color.withAlpha(0xFF000000, 0.42F * k);
                c.gradientV(0.0F, 0.0F, w, HEADER, 0.0F, Ui6Color.withAlpha(0xFF000000, 0.5F * k), edge);
                c.gradientV(0.0F, HEADER, w, 56.0F, 0.0F, edge, 0x00000000);
            }
        }

        this.chrome(ui, w, h, s);
    }

    private void background(Ui6Context ui, float w, float h) {
        Ui6Canvas c = ui.canvas();
        c.rect(0.0F, 0.0F, w, h, ChangelogArt.color("base"));
        float s = this.scroll / h;
        int first = (int) Math.floor(s);
        float mix = s - first;
        this.backdrop(ui, Math.min(first, this.sections()), w, h, s);
        if (mix > 0.001F && first + 1 <= this.sections()) {
            c.push();
            c.opacity(mix);
            this.backdrop(ui, first + 1, w, h, s);
            c.pop();
        }
    }

    /** The picture behind section {@code k}, with its scrim. The hero's moves at a quarter of the scroll and grows 2%. */
    private void backdrop(Ui6Context ui, int k, float w, float h, float s) {
        Ui6Canvas c = ui.canvas();
        if (k == 0) {
            float grow = 1.0F + 0.02F * clamp01(s);
            float lift = -this.scroll * 0.25F;
            float bw = w * grow;
            float bh = h * grow;
            ChangelogArt.image(c, ChangelogArt.picture("hero", false), (w - bw) * 0.5F, lift + (h - bh) * 0.85F, bw, bh,
                    0.0F, ChangelogArt.WHITE);
            c.gradientV(0.0F, 0.0F, w, h * 0.4F, 0.0F, ChangelogArt.color("heroTop"), ChangelogArt.color("heroMiddle"));
            c.gradientV(0.0F, h * 0.4F - 0.5F, w, h * 0.6F + 0.5F, 0.0F, ChangelogArt.color("heroMiddle"),
                    ChangelogArt.color("heroBottom"));
        } else if (k < this.sections()) {
            Chapter chapter = this.data.chapters().get(k - 1);
            ChangelogArt.image(c, ChangelogArt.blurred(chapter.background()), -w * 0.04F, -h * 0.04F, w * 1.08F,
                    h * 1.08F, 0.0F, ChangelogArt.WHITE);
            c.gradientH(0.0F, 0.0F, w, h, 0.0F, ChangelogArt.color("chapterLeft"), ChangelogArt.color("chapterRight"));
        } else {
            ChangelogArt.image(c, ChangelogArt.blurred(ChangelogArt.six() ? "full6" : "full5"), -w * 0.04F, -h * 0.04F,
                    w * 1.08F, h * 1.08F, 0.0F, ChangelogArt.WHITE);
            c.gradientV(0.0F, 0.0F, w, h, 0.0F, ChangelogArt.color("fullTop"), ChangelogArt.color("fullBottom"));
        }
    }

    // ------------------------------------------------------------------------------------------------ hero

    private void hero(Ui6Context ui, float w, float h, float d) {
        Ui6Canvas c = ui.canvas();
        ChangelogData.Hero hero = this.data.hero();
        float alpha = clamp01(1.0F - Math.abs(d) * 1.4F);
        float oy = (h - BOARD_H) * 0.5F + d * h * 0.75F;
        float cx = w * 0.5F;
        c.push();
        c.opacity(alpha);
        ChangelogArt.spaced(ui, ChangelogArt.medium(), hero.eyebrow(), cx, oy + 202.0F, 17.0F, 6.0F,
                ChangelogArt.color("accentLight"), Align.CENTER);

        float size = 340.0F;
        float jello = ChangelogArt.width(ui, "body", "Jello", size);
        float badge = 150.0F;
        float left = cx - (jello + 26.0F + badge) * 0.5F;
        float ascent = ChangelogArt.light().ascent(50.0F) / 50.0F * size;
        ChangelogArt.text(ui, "body", "Jello", left, oy + 552.0F - ascent, size, ChangelogArt.WHITE, Align.LEFT);

        float bx = left + jello + 26.0F;
        float by = oy + 316.0F;
        float br = ChangelogArt.six() ? badge * 0.5F : ChangelogArt.radius("badge");
        int accent = ChangelogArt.color("accent");
        c.shadow(bx, by, badge, badge, br, new ShadowStyle(0.0F, 16.0F, 50.0F, 0.0F, Ui6Color.withAlpha(accent, 0.5F)));
        c.roundRect(bx, by, badge, badge, br, accent);
        ui.textMiddle(Ui6Font.get("uiRegular"), hero.badge(), bx + badge * 0.5F, by + badge * 0.5F, 96.0F,
                ChangelogArt.WHITE, Align.CENTER);

        ChangelogArt.text(ui, "body", hero.title(), cx, oy + 622.0F - ChangelogArt.light().lineHeight(58.0F) * 0.5F,
                58.0F, ChangelogArt.WHITE, Align.CENTER);
        List<String> lines = c.wrap(ChangelogArt.light(), hero.text(), 28.0F, 1000.0F, 3);
        for (int i = 0; i < lines.size(); i++) {
            ui.textMiddle(ChangelogArt.light(), lines.get(i), cx, oy + 700.0F + i * 39.0F, 28.0F, 0xE6FFFFFF,
                    Align.CENTER);
        }

        // The six cards jump to their chapter.
        List<Chapter> chapters = this.data.chapters();
        float cw = 262.0F;
        float gap = 16.0F;
        float row = chapters.size() * cw + (chapters.size() - 1) * gap;
        float scale = Math.min(1.0F, (w - 120.0F) / row);
        float chipY = h - 210.0F + d * h * 0.75F;
        c.push();
        c.scaleAbout(scale, cx, chipY);
        float x = cx - row * 0.5F;
        for (int i = 0; i < chapters.size(); i++) {
            Id id = new Id("heroCard", i);
            boolean live = alpha > 0.5F;
            Ui6Input.State state = live ? ui.input.widget(id, cx + (x - cx) * scale, chipY, cw * scale, 92.0F * scale, true)
                    : null;
            boolean hover = state != null && state.hovered();
            float lit = ui.anim.value01(id, 0, hover ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
            int card = ChangelogArt.color("card");
            c.roundRect(x, chipY, cw, 92.0F, ChangelogArt.radius("cell"),
                    Ui6Color.withAlpha(card, Ui6Color.alpha(card) / 255.0F + 0.1F * lit), 1.0F,
                    ChangelogArt.color("chipBorder"));
            ChangelogArt.spaced(ui, ChangelogArt.medium(), String.format("%02d", i + 1), x + 20.0F, chipY + 16.0F, 14.0F,
                    2.0F, ChangelogArt.color("accentLight"), Align.LEFT);
            ui.text(ChangelogArt.light(), chapters.get(i).chip(), x + 20.0F, chipY + 40.0F, 24.0F, ChangelogArt.WHITE);
            if (state != null) {
                this.focus(ui, state, x, chipY, cw, 92.0F, ChangelogArt.radius("cell"));
                if (hover) {
                    ui.cursor(CursorTypes.POINTING_HAND);
                }

                if (state.clicked()) {
                    this.jump(i + 1, h);
                }
            }

            x += cw + gap;
        }

        c.pop();

        float hint = ui.textWidth(ChangelogArt.light(), hero.scroll(), 16.0F) + 28.0F;
        float hy = h - 44.0F + d * h * 0.75F;
        Ui6Input.State more = alpha > 0.5F ? ui.input.widget(new Id("more", 0), cx - hint * 0.5F - 8.0F, hy - 16.0F,
                hint + 16.0F, 32.0F, true) : null;
        int ink = more != null && more.hovered() ? ChangelogArt.WHITE : 0xD9FFFFFF;
        ui.textMiddle(ChangelogArt.light(), hero.scroll(), cx - hint * 0.5F, hy, 16.0F, ink);
        Ui6Icon.CHEVRON_DOWN.draw(c, cx + hint * 0.5F - 9.0F, hy + 1.0F, 18.0F, ink);
        if (more != null) {
            if (more.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            if (more.clicked()) {
                this.jump(1, h);
            }
        }

        c.pop();
    }

    // ------------------------------------------------------------------------------------------------ chapters

    private void chapter(Ui6Context ui, Chapter chapter, int k, float w, float h, float d) {
        Ui6Canvas c = ui.canvas();
        float alpha = clamp01(1.0F - Math.abs(d) * 1.5F);
        float oy = (h - BOARD_H) * 0.5F;
        float text = d * h * 0.45F;
        float cards = d * h * (d > 0.0F ? 0.7F : 0.45F);
        c.push();
        c.opacity(alpha);

        // Left: eyebrow, title, words, chips.
        float x = 110.0F;
        float y = oy + 200.0F + text;
        ChangelogArt.spaced(ui, ChangelogArt.medium(), chapter.eyebrow(), x, y, 17.0F, 3.0F,
                ChangelogArt.color("accentLight"), Align.LEFT);
        y += 42.0F;
        for (String line : chapter.title()) {
            ChangelogArt.text(ui, "body", line, x - 4.0F, y, 104.0F, ChangelogArt.WHITE, Align.LEFT);
            y += 106.0F;
        }

        y += 40.0F;
        for (String line : c.wrap(ChangelogArt.light(), chapter.text(), 28.0F, 660.0F, 6)) {
            ui.text(ChangelogArt.light(), line, x, y, 28.0F, ChangelogArt.color("soft"));
            y += 39.8F;
        }

        y += 30.0F;
        float at = x;
        for (String chip : chapter.chips()) {
            float cw = ui.textWidth(ChangelogArt.light(), chip, 16.0F) + 34.0F;
            if (at + cw > x + 700.0F) {
                at = x;
                y += 46.0F;
            }

            this.pill(ui, chip, at, y, cw, 36.0F, 16.0F, ChangelogArt.color("chip"), ChangelogArt.color("chipBorder"),
                    ChangelogArt.WHITE);
            at += cw + 10.0F;
        }

        // Right: the stage and two cells.
        float sx = w - 100.0F - STAGE_W;
        float sy = oy + 140.0F + cards;
        if (!chapter.compare().isEmpty()) {
            this.compare(ui, chapter.compare(), sx, sy, alpha > 0.6F);
        } else {
            this.photo(ui, ChangelogArt.picture(chapter.image(), chapter.styled()), chapter.label(), sx, sy, STAGE_W,
                    STAGE_H, ChangelogArt.radius("photo"), 0.5F);
        }

        float ly = oy + 690.0F + cards * 1.15F;
        for (int i = 0; i < chapter.lower().size() && i < 2; i++) {
            this.cell(ui, chapter.lower().get(i), sx + i * (STAGE_W - CELL_W), ly);
        }

        c.pop();
    }

    private void photo(Ui6Context ui, @Nullable Ui6Texture texture, @Nullable String label, float x, float y, float w,
                       float h, float r, float focusX) {
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, w, h, r, Ui6Tokens.shadow("changelog"));
        ChangelogArt.image(c, texture, x, y, w, h, r, focusX);
        c.roundRect(x, y, w, h, r, 0, 1.0F, ChangelogArt.color("photoBorder"));
        if (label != null) {
            float lw = ui.textWidth(ChangelogArt.light(), label, 15.0F) + 28.0F;
            this.pill(ui, label, x + 14.0F, y + h - 44.0F, lw, 30.0F, 15.0F, ChangelogArt.color("label"), 0,
                    ChangelogArt.WHITE);
        }
    }

    /** Jello 5 on the left, Jello 6 on the right, the divider dragged between them. */
    private void compare(Ui6Context ui, List<String> pictures, float x, float y, boolean live) {
        Ui6Canvas c = ui.canvas();
        float r = ChangelogArt.radius("photo");
        Id id = new Id("compare", 0);
        if (live) {
            Ui6Input.State state = ui.input.widget(id, x, y, STAGE_W, STAGE_H, false);
            if (state.hovered() || state.held()) {
                ui.cursor(CursorTypes.RESIZE_EW);
                ui.input.ownDrag(id);
            }

            if (state.held()) {
                this.split = clamp01((ui.input.pointerX() - x) / STAGE_W);
                this.split = Math.max(0.04F, Math.min(0.96F, this.split));
            }
        }

        c.shadow(x, y, STAGE_W, STAGE_H, r, Ui6Tokens.shadow("changelog"));
        ChangelogArt.image(c, ChangelogArt.picture(pictures.get(0), false), x, y, STAGE_W, STAGE_H, r, ChangelogArt.WHITE);
        float cut = x + STAGE_W * this.split;
        c.push();
        c.clip(cut, y, x + STAGE_W - cut, STAGE_H);
        ChangelogArt.image(c, ChangelogArt.picture(pictures.get(1), false), x, y, STAGE_W, STAGE_H, r, ChangelogArt.WHITE);
        c.pop();
        c.roundRect(x, y, STAGE_W, STAGE_H, r, 0, 1.0F, ChangelogArt.color("photoBorder"));
        c.rect(cut - 1.5F, y, 3.0F, STAGE_H, ChangelogArt.WHITE);
        float my = y + STAGE_H * 0.5F;
        c.shadow(cut - 24.0F, my - 24.0F, 48.0F, 48.0F, 24.0F, new ShadowStyle(0.0F, 4.0F, 18.0F, 0.0F, 0x66000000));
        c.circle(cut, my, 24.0F, ChangelogArt.WHITE);
        Ui6Icon.CHEVRON_LEFT.draw(c, cut - 6.0F, my, 16.0F, 0xFF1B1E23);
        Ui6Icon.CHEVRON_RIGHT.draw(c, cut + 6.0F, my, 16.0F, 0xFF1B1E23);

        float lw = ui.textWidth(ChangelogArt.light(), "Jello 5", 16.0F) + 32.0F;
        this.pill(ui, "Jello 5", x + 16.0F, y + STAGE_H - 48.0F, lw, 32.0F, 16.0F, ChangelogArt.color("label"), 0,
                ChangelogArt.WHITE);
        float rw = ui.textWidth(ChangelogArt.medium(), "Jello 6", 16.0F) + 32.0F;
        this.pill(ui, "Jello 6", x + STAGE_W - 16.0F - rw, y + STAGE_H - 48.0F, rw, 32.0F, 16.0F,
                ChangelogArt.color("accent"), 0, ChangelogArt.WHITE);
    }

    private void cell(Ui6Context ui, Cell cell, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float r = ChangelogArt.radius("cell");
        if (cell.image() != null) {
            this.photo(ui, ChangelogArt.picture(cell.image(), false), cell.label(), x, y, CELL_W, CELL_H, r, cell.focusX());
            return;
        }

        c.shadow(x, y, CELL_W, CELL_H, r, Ui6Tokens.shadow("changelog"));
        c.roundRect(x, y, CELL_W, CELL_H, r, ChangelogArt.color("card"), 1.0F, ChangelogArt.color("cardBorder"));
        float tx = x + 32.0F;
        float ty = y + 32.0F;
        if (cell.big() != null) {
            ui.text(ChangelogArt.light(), cell.big(), tx, ty, 54.0F, ChangelogArt.color("accentLight"));
            ty += 72.0F;
        } else if (cell.key() != null) {
            float kw = Math.max(92.0F, ui.textWidth(ChangelogArt.medium(), cell.key(), 30.0F) + 40.0F);
            float kr = ChangelogArt.six() ? 12.0F : 4.0F;
            c.shadow(tx, ty, kw, 64.0F, kr, new ShadowStyle(0.0F, 3.0F, 8.0F, 0.0F, 0x40000000));
            c.roundRect(tx, ty, kw, 64.0F, kr, ChangelogArt.WHITE);
            ui.textMiddle(ChangelogArt.medium(), cell.key(), tx + kw * 0.5F, ty + 32.0F, 30.0F, 0xFF1B1E23, Align.CENTER);
            if (cell.heading() != null) {
                ui.textMiddle(ChangelogArt.light(), cell.heading(), tx + kw + 16.0F, ty + 32.0F, 26.0F, ChangelogArt.WHITE);
            }

            ty += 92.0F;
        } else if (cell.heading() != null) {
            ui.text(ChangelogArt.light(), cell.heading(), tx, ty, 32.0F, ChangelogArt.WHITE);
            ty += 52.0F;
        }

        if (cell.text() != null) {
            float size = cell.big() == null && cell.key() == null && cell.heading() == null ? 21.0F : 20.0F;
            for (String line : c.wrap(ChangelogArt.light(), cell.text(), size, CELL_W - 64.0F, 6)) {
                ui.text(ChangelogArt.light(), line, tx, ty, size, 0xE6FFFFFF);
                ty += size * 1.42F;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ full list

    private void fullList(Ui6Context ui, float w, float h, float top) {
        Ui6Canvas c = ui.canvas();
        boolean live = top < h * 0.5F;
        int title = ChangelogArt.color("title");
        ui.text(ChangelogArt.light(), JelloText.t("changelog.title", "Changelog"), 100.0F, top + 84.0F, 56.0F, title);
        ui.text(ChangelogArt.light(), JelloText.t("changelog.currentVersion", "You are currently using Jello {0}", Client.FULL_VERSION), 100.0F, top + 156.0F,
                25.0F, Ui6Color.withAlpha(title, 0.72F));

        // What is new / Full list / close
        float right = w - 100.0F;
        float close = 34.0F;
        if (this.closeButton(ui, new Id("closeList", 0), right - close, top + 100.0F, close, live)) {
            this.onClose();
            return;
        }

        String fullLabel = JelloText.t("changelog.fullList", "Full list");
        float full = ui.textWidth(ChangelogArt.light(), fullLabel, 15.0F) + 32.0F;
        float fx = right - close - 12.0F - full;
        this.pill(ui, fullLabel, fx, top + 100.0F, full, 34.0F, 15.0F, ChangelogArt.color("button"), 0,
                ChangelogArt.WHITE);
        String newLabel = JelloText.t("changelog.whatIsNew", "What is new");
        float newW = ui.textWidth(ChangelogArt.light(), newLabel, 15.0F) + 32.0F;
        float nx = fx - 10.0F - newW;
        if (this.button(ui, new Id("whatIsNew", 0), newLabel, nx, top + 100.0F, newW, live)) {
            this.jump(0, h);
        }

        // New, Improved, Fixed
        float x = 100.0F;
        float width = w - 200.0F - 40.0F;
        float[] parts = {1.25F, 1.1F, 0.85F};
        float sum = parts[0] + parts[1] + parts[2];
        String[] names = {JelloText.t("changelog.group.new", "New"), JelloText.t("changelog.group.improved", "Improved"),
                JelloText.t("changelog.group.fixed", "Fixed")};
        List<List<Item>> groups = List.of(this.data.added(), this.data.improved(), this.data.fixed());
        float colTop = top + 214.0F;
        float colH = 600.0F;
        for (int i = 0; i < 3; i++) {
            colH = Math.max(colH, this.column(ui, names[i], groups.get(i), 0.0F, 0.0F, width * parts[i] / sum, false));
        }

        for (int i = 0; i < 3; i++) {
            float cw = width * parts[i] / sum;
            float r = ChangelogArt.radius("column");
            c.roundRect(x, colTop, cw, colH, r, ChangelogArt.color("column"), 1.0F, ChangelogArt.color("columnBorder"));
            this.column(ui, names[i], groups.get(i), x, colTop, cw, true);
            x += cw + 20.0F;
        }

        // Older versions, then the Jello 5 history when it is open.
        float y = colTop + colH + 38.0F;
        y += this.version(ui, JelloText.t("changelog.olderVersions", "OLDER VERSIONS"), this.data.older().isEmpty() ? null : this.data.older().get(0), 100.0F, y,
                w - 200.0F) + 16.0F;
        if (!this.data.history().isEmpty()) {
            String label = this.history ? JelloText.t("changelog.hideHistory", "Hide the Jello 5 changelog")
                    : JelloText.t("changelog.showHistory", "Show the Jello 5 changelog");
            float lw = ui.textWidth(ChangelogArt.light(), label, 16.0F) + 34.0F;
            if (this.button(ui, new Id("history", 0), label, 100.0F, y, lw, live)) {
                this.history = !this.history;
            }

            y += 52.0F;
            if (this.history) {
                for (Version version : this.data.history()) {
                    y += this.version(ui, this.data.historyTitle().toUpperCase(java.util.Locale.ROOT), version, 100.0F, y,
                            w - 200.0F) + 14.0F;
                }
            }
        }

        this.fullHeight = Math.max(h, y + 40.0F - top);
        if (this.pendingTarget >= 0.0F) {
            // A capture asked for a place further down: only now is the list's height known.
            this.target = Math.min(this.maxScroll(h), this.pendingTarget);
            this.scroll = this.target;
            this.pendingTarget = -1.0F;
        }
    }

    /** One column of the full list; returns its height. Measures only when {@code draw} is false. */
    private float column(Ui6Context ui, String name, List<Item> items, float x, float y, float w, boolean draw) {
        Ui6Canvas c = ui.canvas();
        float tx = x + 26.0F;
        float inner = w - 52.0F;
        float at = y + 20.0F;
        if (draw) {
            float nw = ui.text(ChangelogArt.light(), name, tx, at, 30.0F, ChangelogArt.WHITE);
            String count = Integer.toString(items.size());
            float bw = Math.max(24.0F, ui.textWidth(ChangelogArt.medium(), count, 13.0F) + 18.0F);
            float by = at + c.lineHeight(ChangelogArt.light(), 30.0F) * 0.5F - 12.0F;
            c.roundRect(tx + nw + 12.0F, by, bw, 24.0F, Math.min(12.0F, ChangelogArt.radius("badge")),
                    ChangelogArt.color("accent"));
            ui.textMiddle(ChangelogArt.medium(), count, tx + nw + 12.0F + bw * 0.5F, by + 12.0F, 13.0F,
                    ChangelogArt.WHITE, Align.CENTER);
        }

        at += 40.0F;
        for (Item item : items) {
            at += 14.0F;
            for (String line : c.wrap(ChangelogArt.medium(), item.title(), 18.0F, inner, 2)) {
                if (draw) {
                    ui.text(ChangelogArt.medium(), line, tx, at, 18.0F, ChangelogArt.WHITE);
                }

                at += 22.5F;
            }

            at += 3.0F;
            for (String line : c.wrap(ChangelogArt.light(), item.text(), 15.5F, inner, 6)) {
                if (draw) {
                    ui.text(ChangelogArt.light(), line, tx, at, 15.5F, ChangelogArt.color("soft"));
                }

                at += 21.4F;
            }
        }

        return at + 22.0F - y;
    }

    /** A version card: its name on the left, its changes in two columns. Returns its height. */
    private float version(Ui6Context ui, String eyebrow, @Nullable Version version, float x, float y, float w) {
        if (version == null) {
            return 0.0F;
        }

        Ui6Canvas c = ui.canvas();
        List<String> changes = version.changes();
        int half = (changes.size() + 1) / 2;
        float colW = (w - 52.0F - 300.0F - 80.0F) * 0.5F;
        float lineH = 26.5F;
        int left = 0;
        int rightRows = 0;
        for (int i = 0; i < changes.size(); i++) {
            int n = c.wrap(ChangelogArt.light(), changes.get(i), 15.0F, colW, 3).size();
            if (i < half) {
                left += n;
            } else {
                rightRows += n;
            }
        }

        float h = Math.max(120.0F, 32.0F + Math.max(left, rightRows) * lineH);
        float r = ChangelogArt.radius("column");
        c.roundRect(x, y, w, h, r, ChangelogArt.color("column"), 1.0F, ChangelogArt.color("columnBorder"));
        float tx = x + 26.0F;
        ChangelogArt.spaced(ui, ChangelogArt.medium(), eyebrow, tx, y + 18.0F, 12.0F, 2.0F,
                ChangelogArt.color("accentLight"), Align.LEFT);
        for (String line : c.wrap(ChangelogArt.light(), version.title(), 26.0F, 300.0F, 2)) {
            ui.text(ChangelogArt.light(), line, tx, y + 42.0F, 26.0F, ChangelogArt.WHITE);
            y += 32.0F;
        }

        y -= 32.0F;
        if (!version.subtitle().isEmpty()) {
            ui.text(ChangelogArt.light(), version.subtitle(), tx, y + 78.0F, 15.0F, ChangelogArt.color("muted"));
        }

        float top = y + 16.0F;
        for (int column = 0; column < 2; column++) {
            float cx = tx + 340.0F + column * (colW + 40.0F);
            float cy = top;
            for (int i = column == 0 ? 0 : half; i < (column == 0 ? half : changes.size()); i++) {
                for (String line : c.wrap(ChangelogArt.light(), changes.get(i), 15.0F, colW, 3)) {
                    ui.text(ChangelogArt.light(), line, cx, cy, 15.0F, ChangelogArt.color("soft"));
                    cy += lineH;
                }
            }
        }

        return h;
    }

    // ------------------------------------------------------------------------------------------------ chrome

    /** The mark, the top-right label, Skip, and the chapter dots: fixed while the pages move under them. */
    private void chrome(Ui6Context ui, float w, float h, float s) {
        Ui6Canvas c = ui.canvas();
        ui.text(ChangelogArt.light(), "Jello", 24.0F, 28.0F, 31.0F, 0xF2FFFFFF);
        int chapters = this.data.chapters().size();
        float inHero = clamp01(1.0F - s * 1.5F);
        float inChapters = clamp01(Math.min(s * 1.5F, (chapters + 0.66F - s) * 1.5F));
        float inStory = clamp01((this.sections() - s) * 1.5F);
        int label = 0xD9FFFFFF;
        if (inHero > 0.0F) {
            c.push();
            c.opacity(inHero);
            ChangelogArt.spaced(ui, ChangelogArt.light(), this.data.hero().credit().toUpperCase(java.util.Locale.ROOT),
                    w - 100.0F, 36.0F, 15.0F, 2.4F, label, Align.RIGHT);
            c.pop();
        }

        if (inChapters > 0.0F) {
            c.push();
            c.opacity(inChapters);
            ChangelogArt.spaced(ui, ChangelogArt.light(), JelloText.t("changelog.whatIsNewHeader", "WHAT IS NEW IN JELLO 6"), w - 100.0F, 36.0F, 15.0F, 2.4F, label,
                    Align.RIGHT);
            int at = Math.max(1, Math.min(chapters, Math.round(s)));
            float x = 110.0F;
            float y = h - 56.0F;
            for (int i = 1; i <= chapters; i++) {
                float dw = i == at ? 34.0F : 8.0F;
                Id id = new Id("dot", i);
                if (inChapters > 0.5F) {
                    Ui6Input.State state = ui.input.widget(id, x - 4.0F, y - 10.0F, dw + 8.0F, 20.0F, true);
                    if (state.hovered()) {
                        ui.cursor(CursorTypes.POINTING_HAND);
                    }

                    this.focus(ui, state, x, y - 4.0F, dw, 8.0F, 4.0F);
                    if (state.clicked()) {
                        this.jump(i, h);
                    }
                }

                c.roundRect(x, y - 4.0F, dw, 8.0F, 4.0F, i == at ? ChangelogArt.color("accentLight") : 0x73FFFFFF);
                x += dw + 8.0F;
            }

            ui.textMiddle(ChangelogArt.light(), at + " of " + chapters, x + 14.0F, y, 15.0F, 0xE6FFFFFF);
            ui.textMiddle(ChangelogArt.light(), this.data.hero().credit(), w - 100.0F, h - 52.0F, 15.0F, 0xD9FFFFFF,
                    Align.RIGHT);
            c.pop();
        }

        if (inStory > 0.0F) {
            c.push();
            c.opacity(inStory);
            float sw = ui.textWidth(ChangelogArt.light(), JelloText.t("changelog.skip", "Skip"), 20.0F) + 48.0F;
            if (this.button(ui, new Id("skip", 0), JelloText.t("changelog.skip", "Skip"), w - 100.0F - sw, 84.0F, sw, 44.0F, 20.0F, inStory > 0.5F)) {
                this.onClose();
            }

            c.pop();
        }
    }

    // ------------------------------------------------------------------------------------------------ parts

    private void pill(Ui6Context ui, String text, float x, float y, float w, float h, float size, int fill, int border,
                      int ink) {
        float r = Math.min(h * 0.5F, ChangelogArt.radius("chip"));
        if (border != 0) {
            ui.canvas().roundRect(x, y, w, h, r, fill, 1.0F, border);
        } else {
            ui.canvas().roundRect(x, y, w, h, r, fill);
        }

        ui.textMiddle(ChangelogArt.light(), text, x + w * 0.5F, y + h * 0.5F, size, ink, Align.CENTER);
    }

    private boolean button(Ui6Context ui, Id id, String text, float x, float y, float w, boolean live) {
        return this.button(ui, id, text, x, y, w, 34.0F, 15.0F, live);
    }

    /** An outlined pill that lights up under the pointer. Returns true when pressed. */
    private boolean button(Ui6Context ui, Id id, String text, float x, float y, float w, float h, float size,
                           boolean live) {
        Ui6Input.State state = live ? ui.input.widget(id, x, y, w, h, true) : null;
        boolean hover = state != null && state.hovered();
        float lit = ui.anim.value01(id, 0, hover ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        float r = Math.min(h * 0.5F, ChangelogArt.radius("button"));
        int fill = Ui6Color.withAlpha(ChangelogArt.WHITE, 0.05F + 0.15F * lit);
        ui.canvas().roundRect(x, y, w, h, r, fill, 1.0F, ChangelogArt.color("buttonBorder"));
        ui.textMiddle(ChangelogArt.light(), text, x + w * 0.5F, y + h * 0.5F, size, 0xE6FFFFFF, Align.CENTER);
        if (state == null) {
            return false;
        }

        this.focus(ui, state, x, y, w, h, r);
        if (hover) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        return state.clicked();
    }

    private boolean closeButton(Ui6Context ui, Id id, float x, float y, float size, boolean live) {
        boolean pressed = this.button(ui, id, "", x, y, size, size, 15.0F, live);
        Ui6Icon.CLOSE.draw(ui.canvas(), x + size * 0.5F, y + size * 0.5F, 14.0F, 0xE6FFFFFF);
        return pressed;
    }

    private void focus(Ui6Context ui, Ui6Input.State state, float x, float y, float w, float h, float r) {
        if (state.focusVisible()) {
            ui.canvas().roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, r > 0.0F ? r + 3.0F : 0.0F, 0, 2.0F,
                    ChangelogArt.color("accentLight"));
        }
    }

    private static float clamp01(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    // ------------------------------------------------------------------------------------------------ keys

    /** Leaving, by any way, counts as seen. */
    @Override
    public void onClose() {
        if (this.closing) {
            return;
        }

        this.closing = true;
        Changelog.markSeen();
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.ui.input.keyPressed(event)) {
            return true;
        }

        switch (event.key()) {
            case InputConstants.KEY_PAGEDOWN, InputConstants.KEY_DOWN, InputConstants.KEY_SPACE -> this.page(1);
            case InputConstants.KEY_PAGEUP, InputConstants.KEY_UP -> this.page(-1);
            case InputConstants.KEY_HOME -> this.target = 0.0F;
            case InputConstants.KEY_END -> this.target = this.maxScroll(this.ui.height() > 0.0F ? this.ui.height() : BOARD_H);
            default -> {
                return super.keyPressed(event);
            }
        }

        return true;
    }

    /** Captures: go straight to a part, settled. 0 the hero, 1 to 6 the chapters, 7 the full list. */
    void show(int section, float extra, boolean openHistory) {
        this.history = openHistory;
        this.pendingSection = section;
        this.pendingExtra = extra;
    }

    /** Captures: the Look chapter's divider. */
    void split(float at) {
        this.split = clamp01(at);
    }
}
