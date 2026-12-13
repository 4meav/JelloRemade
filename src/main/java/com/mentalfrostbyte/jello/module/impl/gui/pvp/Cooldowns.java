package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Item use cooldowns (ender pearl, chorus fruit, shield, ...) read from your own {@code ItemCooldowns}, the same
 * numbers that draw the grey sweep over the item in your hotbar. Lists each cooldown group once, with the share of
 * the cooldown still to go.
 */
public class Cooldowns extends PvpHudModule {
    public Cooldowns() {
        super("Cooldowns", "Shows item cooldowns such as ender pearls and chorus fruit", "pvp.cooldowns", Anchor.BOTTOM_CENTER, 0, 180);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        List<Row> rows = new ArrayList<>();
        if (mc.player == null) {
            return rows;
        }

        ItemCooldowns cooldowns = mc.player.getCooldowns();
        Inventory inventory = mc.player.getInventory();
        Set<Identifier> seen = new HashSet<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !seen.add(cooldowns.getCooldownGroup(stack))) {
                continue;
            }
            float left = cooldowns.getCooldownPercent(stack, 0.0F);
            if (left > 0.0F) {
                // The bar drains as the cooldown runs out, so show the part already served as full.
                rows.add(Row.item(stack.copyWithCount(1), Math.round(left * 100.0F) + "%", null, 1.0F - left));
            }
        }
        return rows;
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.item(new ItemStack(Items.ENDER_PEARL), "60%", null, 0.4F), Row.item(new ItemStack(Items.CHORUS_FRUIT), "25%", null, 0.75F));
    }
}
