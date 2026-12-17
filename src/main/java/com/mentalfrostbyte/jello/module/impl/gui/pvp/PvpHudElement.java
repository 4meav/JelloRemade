package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.pvp.PvpHudModule.Row;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;

import java.util.List;

/** The movable box of a {@link PvpHudModule}: Jello light font on a translucent rounded box, like KeyStrokes (a glass card in Jello 6). */
final class PvpHudElement implements HudColumn.Member {
    private static final int PAD = 6;
    private static final int ICON = 16;
    private static final int GAP = 5;
    private static final int DETAIL_GAP = 6;
    private static final int CELL_GAP = 10;
    private static final int ROW_GAP = 2;
    private static final int BAR_HEIGHT = 3;
    private static final int TEXT = HudLook.alpha(0xFFFFFF, 0.95F);
    private static final int DETAIL = HudLook.alpha(0xFFFFFF, 0.6F);

    private final PvpHudModule module;
    private final String id;
    private final Anchor anchor;
    private final int offsetX;
    private final int offsetY;

    PvpHudElement(PvpHudModule module, String id, Anchor anchor, int offsetX, int offsetY) {
        this.module = module;
        this.id = id;
        this.anchor = anchor;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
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
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetX() : this.module.defaultOffsetX(this.offsetX);
    }

    @Override
    public int defaultOffsetY() {
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetY() : this.module.defaultOffsetY(this.offsetY);
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled();
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        List<Row> rows = this.module.rows();
        return measure(rows.isEmpty() ? this.module.sampleRows() : rows);
    }

    @Override
    public void render(float partialTicks) {
        this.draw(this.module.rows());
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.draw(this.module.sampleRows());
    }

    private static int textWidth(String text) {
        return HudUx.width(HudUx.LIGHT18, text);
    }

    private static int textHeight() {
        return HudUx.height(HudUx.LIGHT18);
    }

    private static int rowWidth(Row row) {
        int width = row.text() == null ? 0 : textWidth(row.text());
        if (row.detail() != null) {
            width += DETAIL_GAP + textWidth(row.detail());
        }
        if (row.icon() != null) {
            width += ICON + GAP;
        } else if (row.swatch() != 0) {
            width += 8 + GAP;
        }
        return Math.max(1, width);
    }

    private static int rowHeight(Row row) {
        int height = Math.max(textHeight(), row.icon() != null ? ICON : 0);
        return row.bar() >= 0.0F ? height + 1 + BAR_HEIGHT : height;
    }

    private Size measure(List<Row> rows) {
        int width = 0;
        int height = 0;
        boolean horizontal = this.module.horizontal();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (horizontal) {
                width += rowWidth(row) + (i > 0 ? CELL_GAP : 0);
                height = Math.max(height, rowHeight(row));
            } else {
                width = Math.max(width, rowWidth(row));
                height += rowHeight(row) + (i > 0 ? ROW_GAP : 0);
            }
        }
        return new Size(Math.max(1, width + PAD * 2), Math.max(1, height + PAD * 2));
    }

    private void draw(List<Row> rows) {
        if (rows.isEmpty()) {
            return;
        }

        Size size = measure(rows);
        HudUx.frame(() -> {
            if (this.module.hasBackground()) {
                if (HudLook.six()) {
                    HudLook.card(HudUx.canvas(), 0.0F, 0.0F, size.width(), size.height());
                } else {
                    HudUx.rect(0.0F, 0.0F, size.width(), size.height(), HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
                }
            }

            boolean horizontal = this.module.horizontal();
            int x = PAD;
            int y = PAD;
            int inner = size.height() - PAD * 2;
            for (Row row : rows) {
                int cellHeight = rowHeight(row);
                // Horizontal cells share one line height, centred in it.
                int top = horizontal ? y + (inner - cellHeight) / 2 : y;
                this.drawRow(row, x, top, rowWidth(row));
                if (horizontal) {
                    x += rowWidth(row) + CELL_GAP;
                } else {
                    y += cellHeight + ROW_GAP;
                }
            }
        });
    }

    private void drawRow(Row row, int x, int y, int width) {
        int lineHeight = Math.max(textHeight(), row.icon() != null ? ICON : 0);
        int textX = x;
        if (row.icon() != null) {
            HudUx.item(row.icon(), x, y + (lineHeight - ICON) / 2, ICON);
            textX += ICON + GAP;
        } else if (row.swatch() != 0) {
            HudUx.round(x, y + (lineHeight - 8) / 2, 8, 8, HudLook.six() ? 2.0F : 0.0F, row.swatch());
            textX += 8 + GAP;
        }

        int textY = y + (lineHeight - textHeight()) / 2;
        if (row.text() != null) {
            HudUx.text(HudUx.LIGHT18, textX, textY, row.text(), TEXT);
        }
        if (row.detail() != null) {
            int detailX = textX + (row.text() == null ? 0 : textWidth(row.text()) + DETAIL_GAP);
            HudUx.text(HudUx.LIGHT18, detailX, textY, row.detail(), DETAIL);
        }

        if (row.bar() >= 0.0F) {
            float by = y + lineHeight + 1;
            float fraction = Math.min(1.0F, row.bar());
            float radius = HudLook.six() ? BAR_HEIGHT / 2.0F : 0.0F;
            HudUx.round(x, by, width, BAR_HEIGHT, radius, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            HudUx.round(x, by, width * fraction, BAR_HEIGHT, radius, HudLook.alpha(fraction > 0.2F
                    ? ClientColors.DARK_SLATE_GREY.getColor() : ClientColors.PALE_YELLOW.getColor(), 0.9F));
        }
    }
}
