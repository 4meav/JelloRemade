package com.mentalfrostbyte.jello.preview;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.joml.Vector2f;

/**
 * The tooltip-image path. {@code ItemStack.getTooltipImage} returns a {@link Data} for previewed items
 * ({@code mixin.preview.ItemStackPreviewMixin}); Fabric's {@code ClientTooltipComponentCallback} turns it into this
 * component; {@code mixin.preview.GuiGraphicsExtractorPreviewMixin} then drops the text lines and the vanilla frame
 * for a tooltip that contains one, so the whole tooltip is the Jello panel (it draws its own title).
 * <p>
 * Drawn through the compat layer: a component gets the frame's {@code GuiGraphicsExtractor}, so a Sigma frame can be
 * opened on it like on any screen, and items go through the same extractor (see {@link GuiItems}).
 */
public final class JelloTooltip implements ClientTooltipComponent {
    /** Tooltip data carrying a preview. */
    public record Data(PreviewContent content) implements TooltipComponent {
    }

    private final PreviewContent content;

    public JelloTooltip(PreviewContent content) {
        this.content = content;
    }

    public PreviewContent content() {
        return this.content;
    }

    @Override
    public int getWidth(Font font) {
        return (int) Math.ceil(PreviewPanel.size(this.content).width() / GuiItems.sigmaPerGui());
    }

    @Override
    public int getHeight(Font font) {
        return (int) Math.ceil(PreviewPanel.size(this.content).height() / GuiItems.sigmaPerGui());
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor graphics) {
        Vector2f origin = GuiItems.toSigma(graphics, x, y);
        PreviewPanel.drawPanel(graphics, this.content, origin.x, origin.y, 1.0F);
    }
}
