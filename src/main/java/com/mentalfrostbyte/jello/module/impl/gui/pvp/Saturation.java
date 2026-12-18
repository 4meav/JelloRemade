package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;
import com.mentalfrostbyte.jello.module.settings.impl.*;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Hunger and saturation, as the server last told your client. */
public class Saturation extends PvpHudModule {
    public Saturation() {
        super("Saturation", "Shows your hunger and saturation", "pvp.saturation", Anchor.BOTTOM_LEFT, 0, 0);
    }

    /**
     * Beside the hotbar, past the attack indicator and a left-handed player's offhand slot, so it covers neither the
     * held item's name, the action bar nor the Speedometer.
     */
    @Override
    protected int defaultOffsetX(int declared) {
        return HudState.width() / 2 + (int) Math.ceil(121 * HudState.guiScale());
    }

    @Override
    protected int defaultOffsetY(int declared) {
        return (int) Math.round(3 * HudState.guiScale());
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return List.of();
        }
        FoodData food = mc.player.getFoodData();
        return List.of(Row.item(new ItemStack(Items.COOKED_BEEF), food.getFoodLevel() + " / 20",
                JelloText.t("modtext.saturation.sat", "sat {0}", String.format(java.util.Locale.ROOT, "%.1f", food.getSaturationLevel())), -1.0F));
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.item(new ItemStack(Items.COOKED_BEEF), "18 / 20", JelloText.t("modtext.saturation.sat", "sat {0}", "5.2"), -1.0F));
    }
}
