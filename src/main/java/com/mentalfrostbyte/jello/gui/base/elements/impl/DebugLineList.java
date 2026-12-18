package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.settings.impl.DebugLinesSetting;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;

/**
 * The F3 Customizer's lines in the ClickGUI: drag a row to reorder it, click its box to show or hide it, its dot to
 * change the colour and its L/R pill to change the side.
 */
public class DebugLineList extends Element {
    private static final int ROW = 24;
    private static final int HINT = 20;
    private static final int PILL = 34;
    private static final int DRAG = 4;

    private final DebugLinesSetting setting;
    private String pressed;
    private int pressY;
    private boolean dragged;

    public DebugLineList(CustomGuiScreen parent, String name, int x, int y, int width, int height, DebugLinesSetting setting) {
        super(parent, name, x, y, width, height, false);
        this.setting = setting;
    }

    public static int heightFor(DebugLinesSetting setting) {
        return setting.lines().size() * ROW + HINT;
    }

    private int rowAt(int mouseY) {
        return Math.floorDiv(mouseY - this.method13272(), ROW);
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        int row = this.rowAt(mouseY);
        List<DebugLinesSetting.Line> lines = this.setting.lines();
        this.pressed = row >= 0 && row < lines.size() ? lines.get(row).id() : null;
        this.pressY = mouseY;
        this.dragged = false;
        return super.onClick(mouseX, mouseY, mouseButton);
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        if (this.pressed == null || !this.method13212()) {
            return;
        }
        if (Math.abs(mouseY - this.pressY) > DRAG) {
            this.dragged = true;
        }
        if (!this.dragged) {
            return;
        }
        List<DebugLinesSetting.Line> lines = new ArrayList<>(this.setting.lines());
        int target = Math.max(0, Math.min(lines.size() - 1, this.rowAt(mouseY)));
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).id().equals(this.pressed) && i != target) {
                lines.add(target, lines.remove(i));
                this.setting.setLines(lines);
                break;
            }
        }
    }

    @Override
    public void onClick3(int mouseX, int mouseY, int mouseButton) {
        String id = this.pressed;
        this.pressed = null;
        if (id == null || this.dragged) {
            return;
        }
        int x = mouseX - this.method13271();
        List<DebugLinesSetting.Line> lines = new ArrayList<>(this.setting.lines());
        for (int i = 0; i < lines.size(); i++) {
            DebugLinesSetting.Line line = lines.get(i);
            if (!line.id().equals(id)) {
                continue;
            }
            if (x >= this.widthA - PILL - 2) {
                lines.set(i, line.swapped());
            } else if (x >= this.widthA - PILL - 26) {
                lines.set(i, line.recoloured());
            } else {
                lines.set(i, line.toggled());
            }
            this.setting.setLines(lines);
            return;
        }
    }

    @Override
    public void draw(float partialTicks) {
        boolean six = GuiUx.six();
        int ink = six ? GuiUx.palette().faint() : ClientColors.DEEP_TEAL.getColor();
        int accent = six ? GuiUx.accent() : -14047489;
        List<DebugLinesSetting.Line> lines = this.setting.lines();
        for (int i = 0; i < lines.size(); i++) {
            DebugLinesSetting.Line line = lines.get(i);
            float y = this.yA + i * ROW;
            float middle = y + ROW / 2.0F;
            if (this.dragged && line.id().equals(this.pressed)) {
                GuiUx.round((float) this.xA, y + 1, (float) this.widthA, ROW - 2.0F, 6.0F, RenderUtil2.applyAlpha(accent, 0.12F * partialTicks));
            }
            // drag handle
            for (int bar = -1; bar <= 1; bar++) {
                GuiUx.round(this.xA + 2.0F, middle + bar * 4.0F - 0.75F, 10.0F, 1.5F, 0.75F, RenderUtil2.applyAlpha(ink, 0.35F * partialTicks));
            }
            // shown / hidden
            GuiUx.round(this.xA + 20.0F, middle - 7.0F, 14.0F, 14.0F, six ? 7.0F : 3.0F,
                    RenderUtil2.applyAlpha(line.on() ? accent : ink, (line.on() ? 1.0F : 0.22F) * partialTicks));
            if (line.on()) {
                GuiUx.circle(this.xA + 27.0F, middle, 5.0F, RenderUtil2.applyAlpha(-1, partialTicks));
            }
            GuiUx.text(ResourceRegistry.JelloLightFont14, this.xA + 42.0F, middle, this.setting.label(line.id()),
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor() , (line.on() ? 0.8F : 0.35F) * partialTicks),
                    FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
            // colour dot, ringed so white stays visible
            float dot = this.xA + this.widthA - PILL - 15.0F;
            GuiUx.circle(dot, middle, 15.0F, RenderUtil2.applyAlpha(ink, 0.45F * partialTicks));
            GuiUx.circle(dot, middle, 12.0F, RenderUtil2.applyAlpha(line.color(), partialTicks));
            // side
            GuiUx.round(this.xA + this.widthA - PILL, middle - 9.0F, PILL, 18.0F, six ? 9.0F : 4.0F,
                    RenderUtil2.applyAlpha(ink, 0.12F * partialTicks));
            GuiUx.text(ResourceRegistry.JelloLightFont14, this.xA + this.widthA - PILL / 2.0F, middle, line.right() ? JelloText.t("screens.debugLines.right", "Right") : JelloText.t("screens.debugLines.left", "Left"),
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.7F * partialTicks),
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        }
        GuiUx.text(ResourceRegistry.JelloLightFont14, (float) this.xA, this.yA + lines.size() * ROW + HINT / 2.0F, JelloText.t("screens.debugLines.dragHint", "Drag a line to reorder it"),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F * partialTicks),
                FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        super.draw(partialTicks);
    }
}
