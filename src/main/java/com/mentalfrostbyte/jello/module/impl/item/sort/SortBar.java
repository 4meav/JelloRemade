package com.mentalfrostbyte.jello.module.impl.item.sort;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.preview.GuiItems;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The row of Inventory Sort buttons above a container's right edge. Sizes are GUI units; drawing is in Sigma units
 * (window pixels), like ContainerSearch's field beside it.
 */
public final class SortBar extends AbstractWidget {
    private static final int BUTTON = 12;
    private static final int GAP = 1;
    public static final int HEIGHT = 14;

    private final InventorySort module;
    private final AbstractContainerScreen<?> screen;
    private List<InventorySort.Action> actions = List.of();

    public SortBar(InventorySort module, AbstractContainerScreen<?> screen) {
        super(0, 0, 0, HEIGHT, Component.literal("Inventory sort"));
        this.module = module;
        this.screen = screen;
    }

    /** Puts the row's right end at {@code right}; it follows the screen and the module's settings. */
    public void place(int right, int y) {
        this.actions = this.module.actions(this.screen);
        int width = this.actions.isEmpty() ? 0 : this.actions.size() * (BUTTON + GAP) - GAP;
        this.setWidth(width);
        this.setX(right - width);
        this.setY(y);
        this.visible = width > 0;
    }

    private int buttonAt(double mouseX, double mouseY) {
        if (mouseY < this.getY() || mouseY >= this.getY() + HEIGHT || mouseX < this.getX()) {
            return -1;
        }
        int index = (int) ((mouseX - this.getX()) / (BUTTON + GAP));
        return index < this.actions.size() && mouseX - this.getX() - index * (BUTTON + GAP) < BUTTON ? index : -1;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        int index = this.buttonAt(event.x(), event.y());
        if (index >= 0) {
            this.module.run(this.actions.get(index), this.screen);
        }
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        float s = GuiItems.sigmaPerGui();
        int hovered = this.buttonAt(mouseX, mouseY);
        SigmaFrame.begin(graphics, false);
        try {
            boolean six = GuiUx.six();
            float y = this.getY() * s;
            float w = BUTTON * s;
            float h = HEIGHT * s;
            for (int i = 0; i < this.actions.size(); i++) {
                float x = (this.getX() + i * (BUTTON + GAP)) * s;
                boolean hot = i == hovered;
                int fill = six ? hot ? GuiUx.accent() : 0xB0181C22
                        : hot ? RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.95F) : 0xA6001E28;
                if (six) {
                    GuiUx.round(x, y, w, h, 3.5F * s, fill);
                } else {
                    GuiUx.rect(x, y, x + w, y + h, fill);
                }
                int ink = !six && hot ? ClientColors.DEEP_TEAL.getColor() : 0xFFFFFFFF;
                icon(this.actions.get(i), x + w / 2.0F, y + h / 2.0F, s, ink);
            }
            if (hovered >= 0) {
                this.tooltip(this.actions.get(hovered).tooltip(), (this.getX() + hovered * (BUTTON + GAP)) * s + w / 2.0F, y - 4.0F * s, s);
            }
        } finally {
            SigmaFrame.end();
        }
    }

    private void tooltip(String text, float centre, float bottom, float s) {
        var font = ResourceRegistry.JelloLightFont14;
        float width = GuiUx.width(font, text) + 16.0F;
        float height = font.getHeight() + 8.0F;
        float x = Math.min(centre - width / 2.0F, (this.getX() + this.getWidth()) * s - width);
        GuiUx.round(x, bottom - height, width, height, height / 2.0F, 0xE0181C22);
        GuiUx.text(font, x + 8.0F, bottom - height + 4.0F, text, 0xFFFFFFFF);
    }

    /** The icons, drawn around their centre with bars and triangles. */
    private static void icon(InventorySort.Action action, float cx, float cy, float s, int ink) {
        float bar = Math.max(2.0F, s);
        switch (action) {
            case SORT -> {
                for (int i = 0; i < 3; i++) {
                    float half = (3.5F - i) * s;
                    GuiUx.rect(cx - 3.5F * s, cy + (i - 1) * 3.0F * s - bar / 2.0F, cx - 3.5F * s + half * 2.0F,
                            cy + (i - 1) * 3.0F * s + bar / 2.0F, ink);
                }
            }
            case MATCH -> {
                GuiUx.draw(c -> c.triangle(cx, cy - 4.5F * s, cx + 3.5F * s, cy - 0.5F * s, cx - 3.5F * s, cy - 0.5F * s, 0.5F, ink));
                GuiUx.rect(cx - bar / 2.0F, cy - s, cx + bar / 2.0F, cy + 4.5F * s, ink);
            }
            case STEAL -> {
                GuiUx.rect(cx - bar / 2.0F, cy - 4.5F * s, cx + bar / 2.0F, cy + s, ink);
                GuiUx.draw(c -> c.triangle(cx, cy + 4.5F * s, cx - 3.5F * s, cy + 0.5F * s, cx + 3.5F * s, cy + 0.5F * s, 0.5F, ink));
            }
            case DUMP -> {
                GuiUx.rect(cx - 1.5F * s, cy - 4.5F * s, cx + 1.5F * s, cy - 3.5F * s, ink);
                GuiUx.rect(cx - 3.5F * s, cy - 3.0F * s, cx + 3.5F * s, cy - 2.0F * s, ink);
                GuiUx.rect(cx - 2.5F * s, cy - s, cx - 1.5F * s, cy + 4.5F * s, ink);
                GuiUx.rect(cx + 1.5F * s, cy - s, cx + 2.5F * s, cy + 4.5F * s, ink);
                GuiUx.rect(cx - 0.5F * s, cy - s, cx + 0.5F * s, cy + 3.5F * s, ink);
                GuiUx.rect(cx - 2.5F * s, cy + 3.5F * s, cx + 2.5F * s, cy + 4.5F * s, ink);
            }
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
    }
}
