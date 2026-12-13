package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.HudColumn;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.impl.gui.pvp.PvpHudModule.Row;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;

/** The movable box of a {@link PvpHudModule}: Jello light font on a translucent rounded box, like KeyStrokes. */
final class PvpHudElement implements HudColumn.Member {
    private static final int PAD = 6;
    private static final int ICON = 16;
    private static final int GAP = 5;
    private static final int DETAIL_GAP = 6;
    private static final int CELL_GAP = 10;
    private static final int ROW_GAP = 2;
    private static final int BAR_HEIGHT = 3;
    private static final int TEXT = RenderUtil2.applyAlpha(-1, 0.95F);
    private static final int DETAIL = RenderUtil2.applyAlpha(-1, 0.6F);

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
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetX() : this.offsetX;
    }

    @Override
    public int defaultOffsetY() {
        return this.inColumn() ? HudColumn.Member.super.defaultOffsetY() : this.offsetY;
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

    private static TrueTypeFont font() {
        return ResourceRegistry.JelloLightFont18;
    }

    private static int rowWidth(Row row) {
        TrueTypeFont font = font();
        int width = row.text() == null ? 0 : font.getWidth(row.text());
        if (row.detail() != null) {
            width += DETAIL_GAP + font.getWidth(row.detail());
        }
        if (row.icon() != null) {
            width += ICON + GAP;
        } else if (row.swatch() != 0) {
            width += 8 + GAP;
        }
        return Math.max(1, width);
    }

    private static int rowHeight(Row row) {
        int height = Math.max(font().getHeight(), row.icon() != null ? ICON : 0);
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
        if (this.module.hasBackground()) {
            RenderUtil.drawRoundedRect(0.0F, 0.0F, (float) size.width(), (float) size.height(),
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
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
    }

    private void drawRow(Row row, int x, int y, int width) {
        TrueTypeFont font = font();
        int lineHeight = Math.max(font.getHeight(), row.icon() != null ? ICON : 0);
        int textX = x;
        if (row.icon() != null) {
            RenderUtil.renderItem(row.icon(), x, y + (lineHeight - ICON) / 2, ICON, ICON);
            textX += ICON + GAP;
        } else if (row.swatch() != 0) {
            RenderUtil.drawRoundedRect((float) x, (float) (y + (lineHeight - 8) / 2), (float) (x + 8), (float) (y + (lineHeight - 8) / 2 + 8), row.swatch());
            textX += 8 + GAP;
        }

        int textY = y + (lineHeight - font.getHeight()) / 2;
        if (row.text() != null) {
            RenderUtil.drawString(font, (float) textX, (float) textY, row.text(), TEXT);
        }
        if (row.detail() != null) {
            int detailX = textX + (row.text() == null ? 0 : font.getWidth(row.text()) + DETAIL_GAP);
            RenderUtil.drawString(font, (float) detailX, (float) textY, row.detail(), DETAIL);
        }

        if (row.bar() >= 0.0F) {
            float by = (float) (y + lineHeight + 1);
            float fraction = Math.min(1.0F, row.bar());
            RenderUtil.drawRect2((float) x, by, (float) width, (float) BAR_HEIGHT,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            RenderUtil.drawRect2((float) x, by, width * fraction, (float) BAR_HEIGHT,
                    RenderUtil2.applyAlpha(fraction > 0.2F ? ClientColors.DARK_SLATE_GREY.getColor()
                            : ClientColors.PALE_YELLOW.getColor(), 0.9F));
        }
    }
}
