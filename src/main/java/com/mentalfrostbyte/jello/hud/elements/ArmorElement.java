package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The worn armour in a row, helmet first, drawn like InfoHUD's armour column: 32-unit items, with InfoHUD's
 * durability bar under damaged pieces. New in the port (P1); hidden until shown in the HUD editor.
 */
public final class ArmorElement implements SigmaHudElement {
    public static final String ID = "sigma.armor";
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final int ITEM = 32;
    private static final int STEP = 34;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return JelloText.t("hud.element.armor", "Armor");
    }

    /** Centred above the vanilla hotbar and status bars. */
    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_CENTER;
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
        List<ItemStack> pieces = worn();
        return sizeOf(pieces.isEmpty() ? preview() : pieces);
    }

    @Override
    public void render(float partialTicks) {
        draw(worn());
    }

    @Override
    public void renderPreview(float partialTicks) {
        draw(preview());
    }

    private static List<ItemStack> worn() {
        Minecraft mc = Minecraft.getInstance();
        List<ItemStack> pieces = new ArrayList<>();
        if (mc.player != null) {
            for (EquipmentSlot slot : SLOTS) {
                ItemStack piece = mc.player.getItemBySlot(slot);
                if (!piece.isEmpty()) {
                    pieces.add(piece);
                }
            }
        }
        return pieces;
    }

    private static List<ItemStack> preview() {
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.setDamageValue(helmet.getMaxDamage() / 3);
        ItemStack leggings = new ItemStack(Items.IRON_LEGGINGS);
        leggings.setDamageValue(leggings.getMaxDamage() * 7 / 8);
        return List.of(helmet, new ItemStack(Items.IRON_CHESTPLATE), leggings, new ItemStack(Items.IRON_BOOTS));
    }

    private static Size sizeOf(List<ItemStack> pieces) {
        return new Size(Math.max(1, pieces.size() * STEP - (STEP - ITEM)), ITEM + 1);
    }

    private static void draw(List<ItemStack> pieces) {
        HudUx.frame(() -> {
            int x = 0;
            for (ItemStack piece : pieces) {
                HudUx.item(piece, x, 0, ITEM);
                if (piece.isDamageableItem() && piece.getDamageValue() > 0) {
                    float durability = 1.0F - (float) piece.getDamageValue() / (float) piece.getMaxDamage();
                    // InfoHUD's bar: 28 x 5 under the item, pale yellow below 20 %.
                    HudUx.rect(x + 2, ITEM - 4, 28.0F, 5.0F, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
                    HudUx.rect(x + 2, ITEM - 4, 28.0F * durability, 3.0F, HudLook.alpha(durability > 0.2
                            ? ClientColors.DARK_SLATE_GREY.getColor() : ClientColors.PALE_YELLOW.getColor(), 0.9F));
                }
                x += STEP;
            }
        });
    }
}
