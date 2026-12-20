package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.Pictures;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.Row;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.SpotlightSearch.RowType;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.StudioItems;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.network.ui.Avatars;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6.Ui6SpotlightScreen.*;

/**
 * Draws the Spotlight on a UI 6 canvas. Sizes, positions and colour strengths are those of the old renderer's Spotlight;
 * text sizes are the old font sizes, laid out on the old fonts' line heights, so both styles place every row alike.
 */
final class SpotlightPainter {
    private static String on() {
        return JelloText.t("spotlight.on", "ON");
    }

    private static String off() {
        return JelloText.t("spotlight.off", "OFF");
    }

    private static String confirm() {
        return JelloText.t("spotlight.pressAgain", "Press again to confirm");
    }

    private static String bindHint() {
        return JelloText.t("spotlight.bindHint", "Esc cancels, Backspace unbinds");
    }

    private static final String SEARCH_PNG = "assets/sigma/gui/jello/search.png";
    private static final int SELECTION = 0xFFABD2FE;
    private static final int WHITE = 0xFFFFFFFF;
    private static final float BUTTON_H = 24.0F;
    /** The selection highlight: its corners, and how far it stays from the card's sides. */
    private static final float HIGHLIGHT_RADIUS = 12.0F;
    private static final float HIGHLIGHT_INSET = 8.0F;
    private static final float MENU_RADIUS = 12.0F;

    private final Ui6SpotlightScreen screen;
    private Ui6Canvas c;
    private Ui6Font font;
    private int ink;
    private int accent;
    private int card;
    private int danger;
    private int success;

    SpotlightPainter(Ui6SpotlightScreen screen) {
        this.screen = screen;
    }

    // ---- measuring (works outside a frame) ----

    private static Ui6Font face() {
        return HudLook.text();
    }

    private static float width(int size, String text) {
        return face().width(text, size, Ui6Scale.pixelRatio()); // the screen's unit, see its density()
    }

    /** The old font's line height: what lays the rows out. */
    private static float height(int size) {
        return switch (size) {
            case 12 -> ResourceRegistry.JelloLightFont12.getHeight();
            case 14 -> ResourceRegistry.JelloLightFont14.getHeight();
            case 18 -> ResourceRegistry.JelloLightFont18.getHeight();
            case 20 -> ResourceRegistry.JelloLightFont20.getHeight();
            default -> ResourceRegistry.JelloLightFont25.getHeight();
        };
    }

    private static int alpha(int color, float alpha) {
        return UxRender.alpha(color, alpha);
    }

    private void text(int size, float x, float y, String text, int color) {
        this.c.text(this.font, text, x, y, size, color);
    }

    // ---- the search field ----

    /** x, y, width, height of the bar's text field. */
    float[] fieldBox() {
        float h = height(25);
        float top = this.screen.barY() + (int) ((BAR_H - 2 - h) / 2.0F);
        return new float[]{this.screen.barX() + TEXT_X, top - 4.0F, this.screen.barW() - 64.0F, h + 8.0F};
    }

    Ui6TextField.Bare fieldLook(float a) {
        int text = Ui6Tokens.color("ink");
        return new Ui6TextField.Bare(face(), 25.0F, alpha(text, 0.9F * a), alpha(text, 0.45F * a), text, alpha(SELECTION, a));
    }

    // ---- chips ----

    /** x, y (from the row's top) and width of every chip, wrapping at the card's right padding. */
    private float[] chips(List<String> chips, float barW) {
        float[] out = new float[chips.size() * 3];
        float x = TEXT_X;
        float y = 2.0F;
        for (int i = 0; i < chips.size(); i++) {
            float w = (float) Math.ceil(width(14, chips.get(i))) + 22.0F;
            if (x + w > barW - RIGHT_PAD && x > TEXT_X) {
                x = TEXT_X;
                y += CHIP_STEP;
            }

            out[i * 3] = x;
            out[i * 3 + 1] = y;
            out[i * 3 + 2] = w;
            x += w + 8.0F;
        }

        return out;
    }

    int chipLines(List<String> chips, float barW) {
        float[] boxes = this.chips(chips, barW);
        return boxes.length == 0 ? 1 : (int) ((boxes[boxes.length - 2] - 2.0F) / CHIP_STEP) + 1;
    }

    /** The chip at a point given from the row's top left, or -1. */
    int chipAt(Row row, float barW, float x, float y) {
        float[] boxes = this.chips(row.chips, barW);
        for (int i = 0; i < boxes.length / 3; i++) {
            if (x >= boxes[i * 3] && x <= boxes[i * 3] + boxes[i * 3 + 2] && y >= boxes[i * 3 + 1] && y <= boxes[i * 3 + 1] + CHIP_H) {
                return i;
            }
        }

        return -1;
    }

    /** The inline button at a point given from the row's top left, or -1. */
    int buttonAt(Row row, float x, float y) {
        float[] boxes = row.viewButtons;
        if (boxes == null || y < (row.h - BUTTON_H) / 2.0F || y > (row.h + BUTTON_H) / 2.0F) {
            return -1;
        }

        for (int i = 0; i < boxes.length / 2; i++) {
            if (x >= boxes[i * 2] && x <= boxes[i * 2] + boxes[i * 2 + 1]) {
                return i;
            }
        }

        return -1;
    }

    // ---- the frame ----

    void draw(Ui6Context ui, long now) {
        this.c = ui.canvas();
        this.font = face();
        this.ink = Ui6Tokens.color("ink");
        this.accent = Ui6Theme.accent();
        this.card = Ui6Tokens.color("card");
        this.danger = Ui6Tokens.color("danger");
        this.success = Ui6Tokens.color("success");

        float bx = this.screen.barX(), by = this.screen.barY(), bw = this.screen.barW();
        float target = this.screen.targetCardH();
        if (this.screen.cardH.target() != target) {
            this.screen.cardH.setTarget(target, now);
        }

        float ch = this.screen.cardH.get(now);

        // open and close: fade, and scale about the bar's centre
        float a = this.screen.openAmount(now);
        float scale = OPEN_SCALE + (1.0F - OPEN_SCALE) * a;
        this.c.push();
        if (scale < 0.9999F) {
            this.c.scaleAbout(scale, bx + bw / 2.0F, by + BAR_H / 2.0F);
        }

        // both shadows first, so neither darkens the other piece
        float cardA = ch > 1.0F ? a * Math.min(1.0F, ch / Math.max(1.0F, Math.min(target, 80.0F))) : 0.0F;
        this.shadow(bx, by, bw, BAR_H, a);
        if (cardA > 0.0F) {
            this.shadow(bx, this.screen.cardY(), bw, ch, cardA);
            this.card(bx, bw, ch, cardA, now);
        }

        this.bar(ui, bx, by, bw, a);
        float m = Math.max(0.0F, Math.min(1.0F, this.screen.menuOpen.get()));
        if (m > 0.01F) {
            this.menu(m * a);
        }

        this.c.pop();
    }

    /** The soft, wide shadow under the bar and under the card: a tight pass and a wide one, following the corners. */
    private void shadow(float x, float y, float w, float h, float a) {
        // the spreads shrink with a short card
        this.soft(x, y, w, h, RADIUS, Math.min(12.0F, h * 0.9F), 2.0F, 0.06F * a);
        this.soft(x, y, w, h, RADIUS, Math.min(44.0F, h * 0.9F), 12.0F, 0.11F * a);
    }

    private void soft(float x, float y, float w, float h, float radius, float spread, float dy, float alpha) {
        if (alpha > 0.0F) {
            int black = Math.round(Math.min(1.0F, alpha) * 255.0F) << 24;
            this.c.shadow(x, y, w, h, Math.min(radius, h / 2.0F), new ShadowStyle(0.0F, dy, spread * 1.15F, spread * 0.04F, black));
        }
    }

    private void bar(Ui6Context ui, float x, float y, float w, float a) {
        this.c.roundRect(x, y, w, BAR_H, RADIUS, alpha(this.card, 0.97F * a));
        Ui6Texture glass = Ui6Texture.resource(SEARCH_PNG);
        if (glass != null) {
            this.c.image(glass, x + 20.0F, y + 20.0F, 20.0F, 20.0F, 0.0F, Ui6Canvas.Fit.STRETCH, alpha(this.ink, 0.3F * a));
        }

        float[] field = this.fieldBox();
        String typed = this.screen.query();
        String ghost = this.screen.ghost;
        if (ghost != null && ghost.length() > typed.length() && ghost.regionMatches(true, 0, typed, 0, typed.length())
                && this.c.textWidth(this.font, ghost, 25) <= field[2] - 4.0F) {
            // only the part still to be typed: the typed part is the field's own text
            float top = field[1] + (field[3] - this.c.lineHeight(this.font, 25)) * 0.5F;
            this.text(25, field[0] + this.c.textWidth(this.font, typed, 25), top, ghost.substring(typed.length()), alpha(this.ink, 0.25F * a));
        }

        this.c.push();
        this.c.opacity(a);
        Ui6TextField.bareDraw(ui, FIELD, this.screen.query, field[0], field[1], field[2], field[3], JelloText.t("spotlight.search", "Search..."), this.fieldLook(1.0F));
        this.c.pop();
    }

    /** The results card: its body, then the rows clipped to its animated height (inside its rounded corners). */
    private void card(float x, float w, float ch, float a, long now) {
        float y = this.screen.cardY();
        this.c.roundRect(x, y, w, ch, Math.min(RADIUS, ch / 2.0F), alpha(this.card, 0.97F * a));
        this.c.push();
        this.c.clip(x, y + PAD, w, Math.max(0.0F, ch - 2 * PAD));
        if (this.screen.showsMessage()) {
            this.message(x, y, w, a);
        } else {
            this.rows(x, y, w, ch, a, now);
        }

        this.c.pop();
    }

    /** The card's one-line states: binding a module, or a command line that matched nothing. */
    private void message(float x, float y, float w, float a) {
        float ty = y + (MESSAGE_H - height(20)) / 2.0F;
        if (this.screen.mode == Mode.BIND && this.screen.bindTarget != null) {
            UxIcons.KEY.draw(this.c, x + ICON_X, y + MESSAGE_H / 2.0F, 16, alpha(this.accent, a));
            this.text(20, x + TEXT_X, ty, JelloText.t("spotlight.pressKeyFor", "Press a key for {0}", this.screen.bindTarget.getName()), alpha(this.ink, 0.8F * a));
            this.text(14, x + w - RIGHT_PAD - width(14, bindHint()), y + (MESSAGE_H - height(14)) / 2.0F, bindHint(), alpha(this.ink, 0.45F * a));
            return;
        }

        UxIcons.SEARCH.draw(this.c, x + ICON_X, y + MESSAGE_H / 2.0F, 16, alpha(this.ink, 0.3F * a));
        this.text(20, x + TEXT_X, ty, JelloText.t("spotlight.noResults", "No results"), alpha(this.ink, 0.45F * a));
    }

    /**
     * The rows and the selection highlight. During a "Show N more" reveal the rows after the group slide down into
     * place and the new rows fade in, clipped to the gap the sliding rows leave.
     */
    private void rows(float x, float top, float w, float ch, float a, long now) {
        float s = this.screen.scroll.update(0.0F, Math.max(0.0F, this.screen.contentH - this.screen.listH()));
        float t = this.screen.revealProgress(now);
        if (t >= 1.0F) {
            this.rowRange(x, top - s, w, top, ch, a, now, Float.MAX_VALUE, Float.MAX_VALUE, 0.0F);
            return;
        }

        float shift = (1.0F - t) * this.screen.revealShift;
        // the rows outside the reveal (those after it shifted up by what is still to come), then the reveal itself
        this.rowRange(x, top - s, w, top, ch, a, now, this.screen.revealAt, this.screen.revealEnd, shift);
        float gapTop = top - s + this.screen.revealAt, gapBottom = top - s + this.screen.revealEnd - shift;
        if (gapBottom > gapTop) {
            this.c.push();
            this.c.clip(x, gapTop, w, gapBottom - gapTop);
            this.rowRange(x, top - s, w, top, ch, a * t, now, this.screen.revealAt, this.screen.revealEnd, Float.NaN);
            this.c.pop();
        }
    }

    /**
     * Draws the rows at content offset {@code origin}. With {@code shift} NaN, only the rows in [{@code from},
     * {@code to}); otherwise all the others, those at or after {@code to} moved up by {@code shift}.
     */
    private void rowRange(float x, float origin, float w, float top, float ch, float a, long now, float from, float to, float shift) {
        boolean inside = Float.isNaN(shift);
        Row sel = this.screen.mode == Mode.BIND ? null : this.screen.selectedRow();
        if (sel != null && sel.type != RowType.CHIPS && (sel.y >= from && sel.y < to) == inside) {
            float hy = origin + this.screen.highlight.get(now) - (!inside && sel.y >= to ? shift : 0.0F);
            this.c.roundRect(x + HIGHLIGHT_INSET, hy, w - 2 * HIGHLIGHT_INSET, sel.h, HIGHLIGHT_RADIUS, alpha(this.ink, 0.06F * a));
        }

        List<Row> rows = this.screen.search.rows();
        for (int r = 0, n = rows.size(); r < n; r++) {
            Row row = rows.get(r);
            if ((row.y >= from && row.y < to) != inside) {
                continue;
            }

            float y = origin + row.y - (!inside && row.y >= to ? shift : 0.0F);
            if (y + row.h < top || y > top + ch) {
                continue;
            }

            switch (row.type) {
                case HEADER -> this.text(12, x + 20, y + row.h - height(12) - 4, row.label, alpha(this.ink, 0.4F * a));
                case MORE -> this.text(14, x + TEXT_X, y + (row.h - height(14)) / 2.0F, row.label,
                        alpha(this.accent, (row == sel ? 1.0F : 0.75F) * a));
                case MESSAGE -> this.noResults(row, x, y, w, a);
                case CHIPS -> this.chipsRow(row, x, y, w, row == sel, a);
                case ITEM -> this.item(row, x, y, w, row == sel, now, a);
            }
        }
    }

    private void noResults(Row row, float x, float y, float w, float a) {
        UxIcons.SEARCH.draw(this.c, x + ICON_X, y + row.h / 2.0F, 16, alpha(this.ink, 0.3F * a));
        float room = w - TEXT_X - RIGHT_PAD;
        this.text(20, x + TEXT_X, y + 7.0F, this.c.fit(this.font, row.label, 20, room), alpha(this.ink, 0.8F * a));
        this.text(14, x + TEXT_X, y + 33.0F, this.c.fit(this.font, row.detail, 14, room), alpha(this.ink, 0.45F * a));
    }

    private void chipsRow(Row row, float x, float y, float w, boolean selected, float a) {
        float[] boxes = this.chips(row.chips, w);
        float radius = Math.min(CHIP_H / 2.0F, Ui6Tokens.number("radius.button", 8.0F));
        for (int i = 0; i < row.chips.size(); i++) {
            boolean on = selected && i == this.screen.chip;
            float cx = x + boxes[i * 3], cy = y + boxes[i * 3 + 1], cw = boxes[i * 3 + 2];
            this.c.roundRect(cx, cy, cw, CHIP_H, radius, alpha(this.ink, (on ? 0.11F : 0.05F) * a));
            this.text(14, cx + 11.0F, cy + (CHIP_H - height(14)) / 2.0F, row.chips.get(i),
                    on ? alpha(this.accent, a) : alpha(this.ink, 0.6F * a));
        }
    }

    private void item(Row row, float x, float y, float w, boolean selected, long now, float a) {
        PaletteItem item = row.item;
        if (now - row.viewHintAt > HINT_MS || row.viewLaidOutFor != w) {
            String hint = item.right == null ? null : item.right.get();
            boolean changed = row.viewLaidOutFor != w || (hint == null ? row.viewHint != null : !hint.equals(row.viewHint));
            row.viewHint = hint == null || hint.isEmpty() ? null : hint;
            row.viewHintAt = now;
            if (changed) {
                this.layout(row, w);
            }
        }

        if (item.dimmed) {
            a *= 0.55F;
        }

        float cy = y + row.h / 2.0F;
        this.icon(item, x + ICON_X, cy, selected, a);
        if (item.working != null) {
            this.text(25, x + TEXT_X, y + 6.0F, row.viewRuns[0], alpha(this.ink, 0.9F * a));
            this.text(14, x + TEXT_X, y + 35.0F, row.viewSubtitle, alpha(this.ink, 0.4F * a));
        } else {
            this.title(row, x, y, a);
        }

        this.right(row, x, y, w, selected, a);
    }

    private void title(Row row, float x, float y, float a) {
        PaletteItem item = row.item;
        float ty = y + (ROW_H - height(20)) / 2.0F;
        int path = alpha(this.ink, 0.45F * a);
        for (int i = 0; i < item.path.length && row.viewPathX != null; i++) {
            this.text(20, x + row.viewPathX[i], ty, item.path[i], path);
            float next = i + 1 < item.path.length ? row.viewPathX[i + 1] : row.viewTitleX;
            UxIcons.CHEVRON_RIGHT.draw(this.c, x + next - 9.0F, y + ROW_H / 2.0F, 10, path);
        }

        int plain = alpha(this.ink, 0.85F * a);
        int matched = alpha(this.accent, a);
        for (int i = 0; i < row.viewRuns.length; i++) {
            this.text(20, x + row.viewRunX[i], ty, row.viewRuns[i], row.viewRunMatched[i] ? matched : plain);
        }

        if (row.viewSubtitle != null) {
            float sy = ty + (height(20) - height(14)) * 0.8F;
            boolean confirming = item.key.equals(this.screen.confirmKey);
            this.text(14, x + row.viewSubtitleX, sy, row.viewSubtitle,
                    confirming ? alpha(this.danger, a) : alpha(this.ink, 0.35F * a));
        }

        if (item.chip != null && row.viewChipX > 0) {
            // the plugin a result comes from: a grey tag with a puzzle piece
            float cx = x + row.viewChipX;
            float cy = y + (ROW_H - PLUGIN_CHIP_H) / 2.0F;
            this.c.roundRect(cx, cy, chipWidth(item.chip), PLUGIN_CHIP_H, 6.0F, alpha(this.ink, 0.07F * a));
            int color = alpha(this.ink, 0.6F * a);
            UxIcons.PUZZLE.draw(this.c, cx + 7.0F + 6.5F, cy + PLUGIN_CHIP_H / 2.0F, 13, color);
            this.text(14, cx + 7.0F + 13.0F + 5.0F, cy + (PLUGIN_CHIP_H - height(14)) / 2.0F, item.chip, color);
        }
    }

    private static final float PLUGIN_CHIP_H = 22.0F;

    /** A plugin chip's width: padding, the puzzle piece, a gap and the plugin's name. */
    private static float chipWidth(String chip) {
        return 7.0F + 13.0F + 5.0F + width(14, chip) + 7.0F;
    }

    // ---- the icon column ----

    private void icon(PaletteItem item, float cx, float cy, boolean selected, float a) {
        PaletteItem.Art art = item.art;
        if (art == null) {
            item.icon.draw(this.c, cx, cy, 16, selected ? alpha(this.accent, 0.9F * a) : alpha(this.ink, 0.3F * a));
        } else if (art instanceof PaletteItem.Art.Face face) {
            this.face(face.player(), cx - 12.0F, cy - 12.0F, 24.0F, a);
            this.dot(face.dot(), cx + 9.0F, cy + 9.0F, a);
        } else if (art instanceof PaletteItem.Art.Poster poster) {
            Ui6Texture picture = poster.file() == null ? null
                    : Pictures.get(poster.file().toString(), () -> StudioItems.readPoster(poster.file()));
            if (picture != null) {
                this.c.image(picture, cx - 17.0F, cy - 11.0F, 34.0F, 22.0F, 4.0F, Ui6Canvas.Fit.COVER, alpha(WHITE, a));
            } else {
                this.c.roundRect(cx - 17.0F, cy - 11.0F, 34.0F, 22.0F, 4.0F, alpha(this.ink, 0.08F * a));
                item.icon.draw(this.c, cx, cy, 12, alpha(this.ink, 0.35F * a));
            }
        } else if (art instanceof PaletteItem.Art.Picture picture) {
            Ui6Texture texture = Pictures.get(picture.key(), picture.load());
            if (texture != null) {
                this.c.image(texture, cx - 12.0F, cy - 12.0F, 24.0F, 24.0F, 5.0F, Ui6Canvas.Fit.COVER, alpha(WHITE, a));
            } else {
                this.tile(cx, cy, 0xFF5B6B82, item.icon, a);
            }
        } else if (art instanceof PaletteItem.Art.Tile tile) {
            this.tile(cx, cy, tile.color(), tile.glyph(), a);
        } else if (art instanceof PaletteItem.Art.Item of) {
            this.c.push();
            this.c.opacity(a);
            this.c.item(com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.stack(of.id()), cx - 12.0F, cy - 12.0F, 24.0F);
            this.c.pop();
        }
    }

    private void tile(float cx, float cy, int color, UxIcons glyph, float a) {
        this.c.roundRect(cx - 12.0F, cy - 12.0F, 24.0F, 24.0F, 7.0F, alpha(color, a));
        glyph.draw(this.c, cx, cy, 13, alpha(WHITE, a));
    }

    private void face(UUID player, float x, float y, float size, float a) {
        Avatars.draw(this.c, player, x, y, size, size * Ui6Tokens.size("avatarRounding"), alpha(WHITE, a));
    }

    /** Presence on a face: blue playing on a server, green in the launcher or a menu, a grey ring offline. */
    private void dot(PaletteItem.Dot dot, float cx, float cy, float a) {
        this.c.circle(cx, cy, 5.5F, alpha(this.card, a));
        if (dot == PaletteItem.Dot.OFFLINE) {
            this.c.ring(cx, cy, 3.5F, 1.5F, alpha(this.ink, 0.35F * a));
        } else {
            this.c.circle(cx, cy, 3.75F, alpha(dot == PaletteItem.Dot.PLAYING ? this.accent : this.success, a));
        }
    }

    // ---- the right side ----

    private static float buttonWidth(PaletteItem.Button button) {
        return Math.max(46.0F, (float) Math.ceil(width(14, button.label())) + 20.0F);
    }

    /** Module and profile hints are key binds, drawn as key caps; so is any hint that says it is one. */
    private static boolean usesKeycap(PaletteItem item) {
        return item.rightKeycap || item.kind == PaletteItem.Kind.MODULE || item.key.startsWith("action:profile:");
    }

    private static boolean hasHeading(PaletteItem item) {
        return item.heading != null && !Double.isNaN(item.heading.getAsDouble());
    }

    /** Buttons, then ON / OFF, the key bind or value (with a place's arrow), friends' faces and a pin, right to left. */
    private void right(Row row, float x, float y, float w, boolean selected, float a) {
        PaletteItem item = row.item;
        float right = x + w - RIGHT_PAD;
        float hy = y + (row.h - height(14)) / 2.0F;
        float cy = y + row.h / 2.0F;

        if (!item.buttons.isEmpty() && row.viewButtons != null) {
            float radius = Math.min(BUTTON_H / 2.0F, Ui6Tokens.number("radius.button", 8.0F));
            for (int i = 0; i < item.buttons.size(); i++) {
                PaletteItem.Button button = item.buttons.get(i);
                float bx = x + row.viewButtons[i * 2], bw = row.viewButtons[i * 2 + 1], by = cy - BUTTON_H / 2.0F;
                float strength = button.enabled() ? a : a * 0.45F;
                this.c.roundRect(bx, by, bw, BUTTON_H, radius,
                        button.primary() ? alpha(this.accent, strength) : alpha(this.ink, 0.07F * strength));
                if (selected && this.screen.buttonFocus == i) {
                    this.c.roundRect(bx - 2.5F, by - 2.5F, bw + 5.0F, BUTTON_H + 5.0F, radius + 2.5F, 0, 1.5F, alpha(this.accent, a));
                }

                this.text(14, bx + (bw - width(14, button.label())) / 2.0F, by + (BUTTON_H - height(14)) / 2.0F, button.label(),
                        button.primary() ? alpha(WHITE, strength) : alpha(this.ink, 0.7F * strength));
                if (i == 0) {
                    right = bx - 12.0F;
                }
            }
        }

        if (item.state != null) {
            boolean on = item.state.getAsBoolean();
            float tw = width(14, on ? on() : off());
            this.text(14, right - tw, hy, on ? on() : off(), on ? alpha(this.accent, a) : alpha(this.ink, 0.35F * a));
            right -= Math.max(width(14, on()), width(14, off())) + 12;
        }

        if (row.viewHint != null) {
            if (usesKeycap(item)) {
                right = this.keycap(right, y + (row.h - 20) / 2.0F, row.viewHint, a) - 10;
            } else if (item.rightTabular) {
                float tw = tabularWidth(row.viewHint);
                this.tabular(right - tw, hy, row.viewHint, alpha(this.ink, 0.55F * a));
                right -= tw + 12;
            } else {
                float tw = width(14, row.viewHint);
                this.text(14, right - tw, hy, row.viewHint, alpha(this.ink, 0.55F * a));
                right -= tw + 12;
            }
        }

        if (hasHeading(item)) {
            this.arrow(right - 2.0F, cy, item.heading.getAsDouble(), alpha(this.ink, 0.45F * a));
            right -= 16.0F;
        }

        for (int i = item.faces.size() - 1; i >= 0; i--) {
            this.face(item.faces.get(i), right - 16.0F, cy - 8.0F, 16.0F, a);
            right -= i == 0 ? 26.0F : 13.0F;
        }

        if (UxStore.isPinned(item.key)) {
            UxIcons.PIN.draw(this.c, right - 7, cy, 13, alpha(this.ink, 0.3F * a));
        }
    }

    /** A small pointer turned {@code degrees} clockwise from straight up. */
    private void arrow(float cx, float cy, double degrees, int color) {
        float dx = (float) Math.sin(Math.toRadians(degrees)), dy = (float) -Math.cos(Math.toRadians(degrees));
        this.c.triangle(cx + dx * 6.0F, cy + dy * 6.0F,
                cx - dx * 4.0F - dy * 4.5F, cy - dy * 4.0F + dx * 4.5F,
                cx - dx * 4.0F + dy * 4.5F, cy - dy * 4.0F - dx * 4.5F, 0.6F, color);
    }

    /** A key cap ending at {@code right}; returns its left edge. */
    private float keycap(float right, float y, String label, float a) {
        float w = Math.max(20, width(14, label) + 12);
        float x = right - w;
        this.c.roundRect(x, y, w, 20, 5, alpha(this.ink, 0.06F * a));
        this.text(14, x + (w - width(14, label)) / 2.0F, y + 2, label, alpha(this.ink, 0.55F * a));
        return x;
    }

    private static float digitCell() {
        float max = 0.0F;
        for (char d = '0'; d <= '9'; d++) {
            max = Math.max(max, width(14, String.valueOf(d)));
        }

        return max;
    }

    private static float tabularWidth(String text) {
        float cell = digitCell();
        float total = 0.0F;
        for (int i = 0; i < text.length(); i++) {
            char d = text.charAt(i);
            total += Character.isDigit(d) ? cell : width(14, String.valueOf(d));
        }

        return total;
    }

    /** Text with every digit centred in a cell as wide as the widest one, so a changing distance does not jitter. */
    private void tabular(float x, float y, String text, int color) {
        float cell = digitCell();
        float pen = x;
        for (int i = 0; i < text.length(); i++) {
            String one = String.valueOf(text.charAt(i));
            float own = width(14, one);
            float advance = Character.isDigit(text.charAt(i)) ? cell : own;
            this.text(14, pen + (advance - own) / 2.0F, y, one, color);
            pen += advance;
        }
    }

    // ---- layout ----

    /**
     * Lays out one result for a card {@code w} wide: its buttons, path segments, the title cut into matched and unmatched
     * runs, and the subtitle cut to the room left before the hint. Runs when the row is first drawn and when its hint
     * changes.
     */
    private void layout(Row row, float w) {
        PaletteItem item = row.item;
        float right = w - RIGHT_PAD;
        row.viewButtons = new float[item.buttons.size() * 2];
        for (int i = item.buttons.size() - 1; i >= 0; i--) {
            float bw = buttonWidth(item.buttons.get(i));
            right -= bw;
            row.viewButtons[i * 2] = right;
            row.viewButtons[i * 2 + 1] = bw;
            right -= i == 0 ? 12.0F : 6.0F;
        }

        if (item.state != null) {
            right -= Math.max(width(14, on()), width(14, off())) + 12;
        }

        if (row.viewHint != null) {
            right -= usesKeycap(item) ? Math.max(20, width(14, row.viewHint) + 12) + 10
                    : (item.rightTabular ? tabularWidth(row.viewHint) : width(14, row.viewHint)) + 12;
        }

        if (hasHeading(item)) {
            right -= 16.0F;
        }

        if (!item.faces.isEmpty()) {
            right -= 26.0F + 13.0F * (item.faces.size() - 1);
        }

        if (UxStore.isPinned(item.key)) {
            right -= 20;
        }

        if (item.chip != null) {
            right -= chipWidth(item.chip) + 10.0F;
        }

        String confirm = item.key.equals(this.screen.confirmKey) ? this.screen.confirmText : null;
        row.viewSubtitle = null;
        row.viewChipX = 0;
        row.viewLaidOutFor = w;
        if (item.working != null) {
            // a quick answer: the answer large, its working under it
            float room = right - 8.0F - TEXT_X;
            row.viewRuns = new String[]{this.c.fit(this.font, item.title, 25, room)};
            row.viewSubtitle = this.c.fit(this.font, item.working, 14, room);
            return;
        }

        float pen = TEXT_X;
        row.viewPathX = new float[item.path.length];
        for (int i = 0; i < item.path.length; i++) {
            row.viewPathX[i] = pen;
            pen += width(20, item.path[i]) + 18.0F;
        }

        row.viewTitleX = pen;
        float titleW = width(20, item.title);
        if (confirm != null) {
            // the question must be read in full: the title gives way to it
            float ask = Math.min(width(14, confirm), right - 8.0F - pen - 60.0F);
            float titleRoom = right - 8.0F - pen - ask - 10.0F;
            String title = titleW > titleRoom ? this.c.fit(this.font, item.title, 20, titleRoom) : item.title;
            this.plain(row, title, pen);
            row.viewSubtitle = this.c.fit(this.font, confirm, 14, ask + 1.0F);
            row.viewSubtitleX = pen + width(20, title) + 10.0F;
            return;
        }

        if (pen + titleW > right) {
            // too long even alone: cut it and drop the highlight
            this.plain(row, this.c.fit(this.font, item.title, 20, right - pen), pen);
            return;
        }

        this.runs(row, item.title, pen);
        float subX = pen + titleW + 10.0F;
        float room = right - 8.0F - subX;
        if (!item.subtitle.isEmpty() && room > 40.0F) {
            row.viewSubtitle = this.c.fit(this.font, item.subtitle, 14, room);
            row.viewSubtitleX = subX;
        }
        if (item.chip != null) {
            row.viewChipX = row.viewSubtitle != null ? subX + width(14, row.viewSubtitle) + 10.0F : subX;
        }
    }

    private void plain(Row row, String title, float x) {
        row.viewRuns = new String[]{title};
        row.viewRunMatched = new boolean[]{false};
        row.viewRunX = new float[]{x};
    }

    private void runs(Row row, String title, float x) {
        int[] matches = row.matches;
        if (matches.length == 0) {
            this.plain(row, title, x);
            return;
        }

        boolean[] mark = new boolean[title.length()];
        for (int i : matches) {
            if (i >= 0 && i < mark.length) {
                mark[i] = true;
            }
        }

        List<String> runs = new ArrayList<>();
        List<Boolean> matched = new ArrayList<>();
        int start = 0;
        for (int i = 1; i <= title.length(); i++) {
            if (i == title.length() || mark[i] != mark[start]) {
                runs.add(title.substring(start, i));
                matched.add(mark[start]);
                start = i;
            }
        }

        row.viewRuns = runs.toArray(new String[0]);
        row.viewRunMatched = new boolean[runs.size()];
        row.viewRunX = new float[runs.size()];
        float pen = x;
        for (int i = 0; i < runs.size(); i++) {
            row.viewRunMatched[i] = matched.get(i);
            row.viewRunX[i] = pen;
            pen += width(20, row.viewRuns[i]);
        }
    }

    // ---- the Alt+Return menu ----

    float menuWidth(PaletteItem item) {
        float widest = MENU_MIN_W;
        for (PaletteItem.Action action : item.more) {
            float need = 42.0F + width(18, action.label()) + 14.0F;
            if (!action.hint().isEmpty()) {
                need += width(14, action.hint()) + 16.0F;
            }

            if (action.danger()) {
                need = Math.max(need, 42.0F + width(18, confirm()) + 14.0F);
            }

            widest = Math.max(widest, need);
        }

        return (float) Math.ceil(widest);
    }

    private void menu(float a) {
        float[] box = this.screen.menuBox();
        PaletteItem item = this.screen.selectedItem();
        if (box == null || item == null) {
            return;
        }

        float w = this.screen.menuW;
        float x = box[0], y = box[1] + (1 - a) * -6, h = box[2];
        this.soft(x, y, w, h, MENU_RADIUS, 18.0F, 5.0F, 0.16F * a);
        this.c.roundRect(x, y, w, h, MENU_RADIUS, alpha(this.card, a));
        this.c.roundRect(x + 6, y + 6 + this.screen.menuHighlight.get(), w - 12, MENU_ROW, 7, alpha(this.ink, 0.06F * a));
        for (int i = 0; i < item.more.size(); i++) {
            PaletteItem.Action action = item.more.get(i);
            float ry = y + 6 + i * MENU_ROW;
            boolean on = i == this.screen.menuSelected;
            int glyph = action.danger() ? alpha(this.danger, a) : on ? alpha(this.accent, a) : alpha(this.ink, 0.45F * a);
            action.icon().draw(this.c, x + 24, ry + MENU_ROW / 2.0F, 15, glyph);
            String label = this.screen.dangerArmed == i ? confirm() : action.label();
            this.text(18, x + 42, ry + (MENU_ROW - height(18)) / 2.0F, label,
                    action.danger() ? alpha(this.danger, a) : alpha(this.ink, 0.8F * a));
            if (!action.hint().isEmpty() && this.screen.dangerArmed != i) {
                this.text(14, x + w - 14 - width(14, action.hint()), ry + (MENU_ROW - height(14)) / 2.0F, action.hint(),
                        alpha(this.ink, 0.35F * a));
            }
        }
    }
}
