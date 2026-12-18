package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.preview.GuiItems;
import com.mentalfrostbyte.jello.preview.PreviewPanel;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * {@code .inventory}'s read-only view of another player's visible equipment, Jello-styled like lane PREVIEW's
 * {@code PeekScreen} (DEEP_TEAL veil over the blurred game, shadowed LIGHT_GREYISH_BLUE card, Medium 40 title above,
 * Light 24 note below): the player model, a column of armour (head to feet) and a column with the main and off hand.
 * Items follow the player live while they stay loaded; hovering shows the vanilla tooltip. Esc, the inventory key or
 * a click outside the card closes it. Nothing is sent to the server.
 */
public class EquipmentScreen extends Screen {
    static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    static final EquipmentSlot[] HANDS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final int LIGHT = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int DARK = ClientColors.DEEP_TEAL.getColor();
    private static final int CARD_PAD = 26;
    private static final int COLUMN_GAP = 18;

    private final Player target;
    private final List<ItemStack> armour = new ArrayList<>();
    private final List<ItemStack> hands = new ArrayList<>();
    private float cardX;
    private float cardY;
    private float cardWidth;
    private float cardHeight;
    private float modelWidth;

    public EquipmentScreen(Player target) {
        super(Component.literal(target.getGameProfile().name()));
        this.target = target;
        this.snapshot();
    }

    public Player target() {
        return this.target;
    }

    /** TODO(release-remove): the stacks shown, armour then hands, for the dev harness. */
    public List<ItemStack> shown() {
        List<ItemStack> all = new ArrayList<>(this.armour);
        all.addAll(this.hands);
        return all;
    }

    private boolean targetLoaded() {
        return !this.target.isRemoved() && this.minecraft != null && this.minecraft.level != null
                && this.minecraft.level.getEntity(this.target.getId()) == this.target;
    }

    private void snapshot() {
        this.armour.clear();
        this.hands.clear();
        for (EquipmentSlot slot : ARMOUR) {
            this.armour.add(this.target.getItemBySlot(slot).copy());
        }
        for (EquipmentSlot slot : HANDS) {
            this.hands.add(this.target.getItemBySlot(slot).copy());
        }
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
        float gridHeight = PreviewPanel.gridHeight(ARMOUR.length);
        this.modelWidth = Math.round(gridHeight * 0.75F);
        float contentWidth = this.modelWidth + COLUMN_GAP + PreviewPanel.cellSize() * 2 + COLUMN_GAP / 2.0F;
        this.cardWidth = contentWidth + CARD_PAD * 2;
        this.cardHeight = gridHeight + CARD_PAD * 2;
        this.cardX = Math.round((SigmaFrame.getWindowWidth() - this.cardWidth) / 2.0F);
        this.cardY = Math.round((SigmaFrame.getWindowHeight() - this.cardHeight) / 2.0F + 20.0F);
    }

    private float armourX() {
        return this.cardX + CARD_PAD + this.modelWidth + COLUMN_GAP;
    }

    private float handsX() {
        return this.armourX() + PreviewPanel.cellSize() + COLUMN_GAP / 2.0F;
    }

    private float gridY() {
        return this.cardY + CARD_PAD;
    }

    /** The stack under the cursor, or null. */
    private ItemStack hoveredStack(double guiX, double guiY, int[] armourHover, int[] handHover) {
        float sigmaPerGui = GuiItems.sigmaPerGui();
        float x = (float) guiX * sigmaPerGui;
        float y = (float) guiY * sigmaPerGui;
        float cell = PreviewPanel.cellSize();
        armourHover[0] = -1;
        handHover[0] = -1;
        for (int i = 0; i < this.armour.size(); i++) {
            float cy = PreviewPanel.cellY(this.gridY(), i, 1);
            if (x >= this.armourX() && x < this.armourX() + cell && y >= cy && y < cy + cell) {
                armourHover[0] = i;
                return this.armour.get(i);
            }
        }
        for (int i = 0; i < this.hands.size(); i++) {
            float cy = PreviewPanel.cellY(this.gridY(), i, 1);
            if (x >= this.handsX() && x < this.handsX() + cell && y >= cy && y < cy + cell) {
                handHover[0] = i;
                return this.hands.get(i);
            }
        }
        return null;
    }

    /** The target as it stands in the world (its own turn), feet at (x, y), {@code scale} window pixels per block. */
    private void drawModel(float x, float y, float scale) {
        EntityRenderState state = this.minecraft.getEntityRenderDispatcher().getRenderer(this.target).createRenderState(this.target, 1.0F);
        float blocks = this.target.getBbHeight();
        // the canvas fits an entity this tall into a box 1.1 times as high, its feet a little under the box's middle
        float box = blocks * 1.1F * scale;
        float middle = y - (blocks * 0.5F + 0.0625F) * scale;
        GuiUx.draw(c -> c.model(state, blocks, x - box / 2.0F, middle - box / 2.0F, box, box));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        boolean loaded = this.targetLoaded();
        if (loaded) {
            this.snapshot();
        }
        this.layout();
        int[] armourHover = new int[1];
        int[] handHover = new int[1];
        ItemStack hovered = this.hoveredStack(mouseX, mouseY, armourHover, handHover);
        String note = loaded
                ? JelloText.t("command.equipment.note", "Read only, health {0}/{1}, armour {2}", String.format("%.0f", this.target.getHealth()),
                        String.format("%.0f", this.target.getMaxHealth()), this.target.getArmorValue())
                : JelloText.t("command.equipment.outOfRange", "Read only, out of range (last seen equipment)");

        SigmaFrame.begin(graphics, false);
        try {
            GuiUx.rect(0.0F, 0.0F, (float) SigmaFrame.getWindowWidth(), (float) SigmaFrame.getWindowHeight(),
                    RenderUtil2.applyAlpha(DARK, 0.25F));
            GuiUx.shadow(this.cardX + 7, this.cardY + 7, this.cardWidth - 14, this.cardHeight - 14, 20.0F, 0.9F);
            GuiUx.round(this.cardX, this.cardY, this.cardWidth, this.cardHeight, GuiUx.six() ? GuiUx.radius("surface") : 14.0F,
                    RenderUtil2.applyAlpha(LIGHT, 0.95F));
            GuiUx.text(ResourceRegistry.JelloMediumFont40, this.cardX, this.cardY - 56.0F,
                    PreviewPanel.fit(ResourceRegistry.JelloMediumFont40, this.title.getString(), (int) Math.max(this.cardWidth, 320)), LIGHT);
            int noteWidth = GuiUx.width(ResourceRegistry.JelloLightFont24, note);
            GuiUx.text(ResourceRegistry.JelloLightFont24, this.cardX + (this.cardWidth - noteWidth) / 2.0F,
                    this.cardY + this.cardHeight + 14.0F, note, RenderUtil2.applyAlpha(LIGHT, 0.6F));
            if (loaded) {
                float gridHeight = PreviewPanel.gridHeight(ARMOUR.length);
                this.drawModel(Math.round(this.cardX + CARD_PAD + this.modelWidth / 2.0F), Math.round(this.gridY() + gridHeight),
                        Math.round(gridHeight * 0.48F));
            }
        } finally {
            SigmaFrame.end();
        }

        int cell = RenderUtil2.applyAlpha(DARK, 0.07F);
        int hoveredCell = RenderUtil2.applyAlpha(DARK, 0.22F);
        int count = RenderUtil2.applyAlpha(DARK, 0.75F);
        PreviewPanel.drawGrid(graphics, this.armour, 1, this.armourX(), this.gridY(), cell, hoveredCell, count, false, 1.0F, armourHover[0]);
        PreviewPanel.drawGrid(graphics, this.hands, 1, this.handsX(), this.gridY(), cell, hoveredCell, count, false, 1.0F, handHover[0]);

        if (hovered != null && !hovered.isEmpty()) {
            graphics.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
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
}
