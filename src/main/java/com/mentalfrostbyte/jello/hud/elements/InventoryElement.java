package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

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
        HudUx.frame(() -> draw(mc, blur));
    }

    private static void draw(Minecraft mc, boolean blur) {
        boolean six = HudLook.six();
        if (six) {
            // one card behind the grid: blurred glass, or a flat fill with the GUI blur off
            if (blur) {
                HudLook.card(HudUx.canvas(), -4.0F, -4.0F, WIDTH + 8.0F, HEIGHT + 8.0F);
            } else {
                HudUx.round(-4.0F, -4.0F, WIDTH + 8.0F, HEIGHT + 8.0F, HudLook.cardRadius(HEIGHT + 8), HudLook.alpha(0x14171D, 0.55F));
            }
        } else if (blur) {
            HudUx.canvas().glass(0.0F, 0.0F, WIDTH, HEIGHT, 0.0F, HudLook.HQ_PANEL);
        }

        float opacity = blur ? 0.5F : 1.0F;
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int x = column * (TILE + GAP);
                int y = row * (TILE + GAP);
                if (six) {
                    HudUx.round(x, y, TILE, TILE, 6.0F, HudLook.alpha(0xFFFFFF, 0.07F));
                } else {
                    HudUx.rect(x, y, TILE, TILE, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * opacity));
                }

                ItemStack stack = mc.player.getInventory().getItem(COLUMNS + row * COLUMNS + column);
                if (stack.isEmpty()) {
                    continue;
                }

                int inset = (TILE - ITEM) / 2;
                HudUx.item(stack, x + inset, y + inset, ITEM);
                if (stack.isDamageableItem() && stack.getDamageValue() > 0) {
                    float durability = 1.0F - (float) stack.getDamageValue() / (float) stack.getMaxDamage();
                    HudUx.rect(x + 3, y + TILE - 4, (TILE - 6) * durability, 2.0F,
                            HudLook.alpha(durability > 0.2 ? ClientColors.LIGHT_GREYISH_BLUE.getColor()
                                    : ClientColors.PALE_YELLOW.getColor(), 0.9F));
                }
                if (stack.getCount() > 1) {
                    String count = String.valueOf(stack.getCount());
                    HudUx.text(HudUx.LIGHT14, x + TILE - 2 - HudUx.width(HudUx.LIGHT14, count),
                            y + TILE - HudUx.height(HudUx.LIGHT14), count, HudLook.alpha(0xFFFFFF, 0.95F));
                }
            }
        }
    }
}
