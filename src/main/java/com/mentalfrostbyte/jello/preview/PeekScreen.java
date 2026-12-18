package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jspecify.annotations.Nullable;

import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Read-only look inside a container item (shulker box), Jello-styled: the Baritone/Maps card recipe (DEEP_TEAL 25 %
 * veil over the blurred game, drop shadow r 20 inset 7, LIGHT_GREYISH_BLUE panel r 14, Medium 40 title above the
 * card, Light 24 note at 60 % under it), the 9x3 grid in DEEP_TEAL cells, item tooltips on hover. Nothing can be taken out.
 * Esc, the inventory key or a click outside the card closes it, back to the inventory it was opened from.
 * <p>
 * Opened by middle-click on a shulker in any inventory ({@link PreviewHooks#middleClickPeek}) and by lane D's
 * {@code .peek} through {@link #open(ItemStack)}.
 */
public class PeekScreen extends Screen {
    private static final int LIGHT = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int DARK = ClientColors.DEEP_TEAL.getColor();
    private static final int CARD_PAD = 26;

    private final ItemStack stack;
    private final List<ItemStack> slots;
    private final @Nullable Screen parent;
    private float cardX;
    private float cardY;
    private float cardWidth;
    private float cardHeight;

    public PeekScreen(ItemStack stack, @Nullable Screen parent) {
        super(stack.getHoverName());
        this.stack = stack.copy();
        this.slots = Previews.shulkerSlots(this.stack);
        this.parent = parent;
    }

    /**
     * Opens a peek at {@code stack}'s contents (its {@code CONTAINER} component). From an open inventory screen, closing
     * the peek returns there. Call on the render thread; from a chat command, defer it a tick (the chat screen closes
     * after the command runs).
     */
    public static void open(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        Screen current = minecraft.gui.screen();
        minecraft.gui.setScreen(new PeekScreen(stack, current instanceof AbstractContainerScreen<?> ? current : null));
    }

    /**
     * What a peek command should open: the container item in the main hand, else the off hand, else the item in the
     * item frame under the crosshair; {@link ItemStack#EMPTY} if none holds one.
     */
    public static ItemStack target() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return ItemStack.EMPTY;
        }
        if (player.getMainHandItem().has(DataComponents.CONTAINER)) {
            return player.getMainHandItem();
        }
        if (player.getOffhandItem().has(DataComponents.CONTAINER)) {
            return player.getOffhandItem();
        }
        if (minecraft.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof ItemFrame frame
                && frame.getItem().has(DataComponents.CONTAINER)) {
            return frame.getItem();
        }
        return ItemStack.EMPTY;
    }

    public ItemStack stack() {
        return this.stack;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        if (this.minecraft.level != null) {
            this.extractBlurredBackground(graphics);
        } else {
            super.extractBackground(graphics);
        }
    }

    private void layout() {
        float gridWidth = PreviewPanel.gridWidth(9);
        float gridHeight = PreviewPanel.gridHeight(Math.max(1, (this.slots.size() + 8) / 9));
        this.cardWidth = gridWidth + CARD_PAD * 2;
        this.cardHeight = gridHeight + CARD_PAD * 2;
        this.cardX = Math.round((SigmaFrame.getWindowWidth() - this.cardWidth) / 2.0F);
        this.cardY = Math.round((SigmaFrame.getWindowHeight() - this.cardHeight) / 2.0F + 20.0F);
    }

    /** TODO(release-remove): GUI position of slot {@code index}'s centre, for the dev harness. */
    public float[] slotCenter(int index) {
        this.layout();
        float half = PreviewPanel.cellSize() / 2.0F;
        float sigmaPerGui = GuiItems.sigmaPerGui();
        return new float[]{(PreviewPanel.cellX(this.cardX + CARD_PAD, index, 9) + half) / sigmaPerGui,
                (PreviewPanel.cellY(this.cardY + CARD_PAD, index, 9) + half) / sigmaPerGui};
    }

    private int slotAt(double guiX, double guiY) {
        float sigmaPerGui = GuiItems.sigmaPerGui();
        float x = (float) guiX * sigmaPerGui;
        float y = (float) guiY * sigmaPerGui;
        float cell = PreviewPanel.cellSize();
        for (int i = 0; i < this.slots.size(); i++) {
            float cx = PreviewPanel.cellX(this.cardX + CARD_PAD, i, 9);
            float cy = PreviewPanel.cellY(this.cardY + CARD_PAD, i, 9);
            if (x >= cx && x < cx + cell && y >= cy && y < cy + cell) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        this.layout();
        int hovered = this.slotAt(mouseX, mouseY);
        int stacks = (int) this.slots.stream().filter(item -> !item.isEmpty()).count();
        String note = stacks == 1
                ? JelloText.t("preview.peek.note.one", "Read only, 1 stack")
                : JelloText.t("preview.peek.note.many", "Read only, {0} stacks", stacks);
        SigmaFrame.begin(graphics, false);
        try {
            GuiUx.rect(0.0F, 0.0F, (float) SigmaFrame.getWindowWidth(), (float) SigmaFrame.getWindowHeight(),
                    RenderUtil2.applyAlpha(DARK, 0.25F));
            GuiUx.shadow(this.cardX + 7, this.cardY + 7, this.cardWidth - 14, this.cardHeight - 14, 20.0F, 0.9F);
            GuiUx.round(this.cardX, this.cardY, this.cardWidth, this.cardHeight, GuiUx.six() ? GuiUx.radius("surface") : 14.0F,
                    RenderUtil2.applyAlpha(LIGHT, 0.95F));
            // Title above the card, the note centred under it (a title-row note left long names no room).
            GuiUx.text(ResourceRegistry.JelloMediumFont40, this.cardX, this.cardY - 56.0F,
                    PreviewPanel.fit(ResourceRegistry.JelloMediumFont40, this.title.getString(), (int) this.cardWidth), LIGHT);
            int noteWidth = GuiUx.width(ResourceRegistry.JelloLightFont24, note);
            GuiUx.text(ResourceRegistry.JelloLightFont24, this.cardX + (this.cardWidth - noteWidth) / 2.0F,
                    this.cardY + this.cardHeight + 14.0F, note, RenderUtil2.applyAlpha(LIGHT, 0.6F));
        } finally {
            SigmaFrame.end();
        }

        int tint = Previews.shulkerColor(this.stack);
        int cell = RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsOther(0xFF000000 | tint, DARK, 0.35F), 0.07F);
        int hoveredCell = RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsOther(0xFF000000 | tint, DARK, 0.6F), 0.22F);
        PreviewPanel.drawGrid(graphics, this.slots, 9, this.cardX + CARD_PAD, this.cardY + CARD_PAD, cell, hoveredCell,
                RenderUtil2.applyAlpha(DARK, 0.75F), false, 1.0F, hovered);

        if (hovered >= 0 && !this.slots.get(hovered).isEmpty()) {
            graphics.setTooltipForNextFrame(this.font, this.slots.get(hovered), mouseX, mouseY);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.minecraft.options.keyInventory.matches(event)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        float sigmaPerGui = GuiItems.sigmaPerGui();
        float x = (float) event.x() * sigmaPerGui;
        float y = (float) event.y() * sigmaPerGui;
        if (x < this.cardX || x > this.cardX + this.cardWidth || y < this.cardY || y > this.cardY + this.cardHeight) {
            this.onClose();
        }
        return true;
    }

    @Override
    public void onClose() {
        LocalPlayer player = this.minecraft.player;
        if (this.parent instanceof AbstractContainerScreen<?> container && player != null && player.containerMenu == container.getMenu()) {
            this.minecraft.gui.setScreen(this.parent);
        } else {
            this.minecraft.gui.setScreen(null);
        }
    }
}
