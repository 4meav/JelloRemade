package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.HudBlur;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.BlurEngine;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;

/**
 * The 27 main inventory slots (not the hotbar) as a 9 x 3 grid of KeyStrokes-style tiles: the GUI blur behind the
 * grid when it is on, translucent teal tiles, the item, its count and a durability bar. New in the port (P1);
 * hidden until shown in the HUD editor.
 */
public final class InventoryElement implements SigmaHudElement {
    public static final String ID = "sigma.inventory";
    private static final int COLUMNS = 9;
    private static final int ROWS = 3;
    private static final int TILE = 24;
    private static final int GAP = 2;
    private static final int ITEM = 20;
    private static final int WIDTH = COLUMNS * (TILE + GAP) - GAP;
    private static final int HEIGHT = ROWS * (TILE + GAP) - GAP;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "Inventory";
    }

    /** Under the Compass. */
    @Override
    public Anchor defaultAnchor() {
        return Anchor.TOP_CENTER;
    }

    @Override
    public int defaultOffsetY() {
        return 110;
    }

    @Override
    public boolean defaultShown() {
        return false;
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        return new Size(WIDTH, HEIGHT);
    }

    @Override
    public void render(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }

        boolean blur = GuiManager.get().getGuiBlur();
        if (blur) {
            // Blur and its clip are screen-space: the element's own place on screen, outside the pass's translation.
            HudLayout layout = HudLayoutStore.get(this);
            int screenX = layout.resolveX(HudState.width(), WIDTH);
            int screenY = layout.resolveY(HudState.height(), HEIGHT);
            int width = layout.scaled(WIDTH);
            int height = layout.scaled(HEIGHT);
            RenderUtil.drawBlurredBackground(screenX, screenY, screenX + width, screenY + height);
            BlurEngine.drawBlur(screenX, screenY, width, height);
            HudBlur.endBlur();
            RenderUtil.restoreScissor();
        }

        float opacity = blur ? 0.5F : 1.0F;
        TrueTypeFont font = ResourceRegistry.JelloLightFont14;
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int x = column * (TILE + GAP);
                int y = row * (TILE + GAP);
                RenderUtil.drawRoundedRect((float) x, (float) y, (float) (x + TILE), (float) (y + TILE),
                        RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * opacity));

                ItemStack stack = mc.player.getInventory().getItem(COLUMNS + row * COLUMNS + column);
                if (stack.isEmpty()) {
                    continue;
                }

                int inset = (TILE - ITEM) / 2;
                RenderUtil.renderItem(stack, x + inset, y + inset, ITEM, ITEM);
                if (stack.isDamageableItem() && stack.getDamageValue() > 0) {
                    float durability = 1.0F - (float) stack.getDamageValue() / (float) stack.getMaxDamage();
                    RenderUtil.drawRect2((float) (x + 3), (float) (y + TILE - 4), (TILE - 6) * durability, 2.0F,
                            RenderUtil.applyAlpha(durability > 0.2 ? ClientColors.LIGHT_GREYISH_BLUE.getColor()
                                    : ClientColors.PALE_YELLOW.getColor(), 0.9F));
                }
                if (stack.getCount() > 1) {
                    String count = String.valueOf(stack.getCount());
                    RenderUtil.drawString(font, (float) (x + TILE - 2 - font.getWidth(count)), (float) (y + TILE - font.getHeight()),
                            count, RenderUtil2.applyAlpha(-1, 0.95F));
                }
            }
        }
    }
}
