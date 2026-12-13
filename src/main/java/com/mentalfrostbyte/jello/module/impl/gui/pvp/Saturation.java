package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Hunger and saturation, as the server last told your client. */
public class Saturation extends PvpHudModule {
    public Saturation() {
        super("Saturation", "Shows your hunger and saturation", "pvp.saturation", Anchor.BOTTOM_CENTER, 0, 130);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }
        FoodData food = mc.player.getFoodData();
        return List.of(Row.item(new ItemStack(Items.COOKED_BEEF), food.getFoodLevel() + " / 20",
                String.format(java.util.Locale.ROOT, "sat %.1f", food.getSaturationLevel()), -1.0F));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.item(new ItemStack(Items.COOKED_BEEF), "18 / 20", "sat 5.2", -1.0F));
    }
}
