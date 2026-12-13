package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Counts of chosen item kinds in your own inventory. */
public class ItemCounter extends PvpHudModule {
    public static final String LAYOUT = "Layout";
    public static final String ZERO = "Show zero";

    /** One counted kind: its setting name, the icon and which items it counts. */
    private record Kind(String setting, Item icon, Predicate<Item> matches, boolean byDefault) {
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("Ender pearls", Items.ENDER_PEARL, item -> item == Items.ENDER_PEARL, true),
            new Kind("Arrows", Items.ARROW, item -> item == Items.ARROW || item == Items.SPECTRAL_ARROW || item == Items.TIPPED_ARROW, true),
            new Kind("Golden apples", Items.GOLDEN_APPLE, item -> item == Items.GOLDEN_APPLE || item == Items.ENCHANTED_GOLDEN_APPLE, true),
            new Kind("Potions", Items.SPLASH_POTION, item -> item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION, true),
            new Kind("Blocks", Items.STONE, item -> item instanceof BlockItem, false),
            new Kind("Totems", Items.TOTEM_OF_UNDYING, item -> item == Items.TOTEM_OF_UNDYING, false),
            new Kind("Snowballs and eggs", Items.SNOWBALL, item -> item == Items.SNOWBALL || item == Items.EGG, false),
            new Kind("Wind charges", Items.WIND_CHARGE, item -> item == Items.WIND_CHARGE, false));

    public ItemCounter() {
        super("Item Counter", "Counts chosen items in your inventory", "pvp.items", LEFT_COLUMN, 0, 0);
        this.registerSetting(new ModeSetting(LAYOUT, "Stack the counts or put them in a row", 0, "Vertical", "Horizontal"));
        this.registerSetting(new BooleanSetting(ZERO, "Also list items you have none of", false));
        for (Kind kind : KINDS) {
            this.registerSetting(new BooleanSetting(kind.setting(), "Count " + kind.setting().toLowerCase(), kind.byDefault()));
        }
    }

    @Override
    protected boolean horizontal() {
        return "Horizontal".equals(this.getStringSettingValueByName(LAYOUT));
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        List<Row> rows = new ArrayList<>();
        if (mc.player == null) {
            return rows;
        }

        Inventory inventory = mc.player.getInventory();
        boolean zero = this.getBooleanValueFromSettingName(ZERO);
        for (Kind kind : KINDS) {
            if (!this.getBooleanValueFromSettingName(kind.setting())) {
                continue;
            }
            int count = 0;
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (!stack.isEmpty() && kind.matches().test(stack.getItem())) {
                    count += stack.getCount();
                }
            }
            if (count > 0 || zero) {
                rows.add(Row.item(new ItemStack(kind.icon()), String.valueOf(count), null, -1.0F));
            }
        }
        return rows;
    }

    @Override
    protected List<Row> sampleRows() {
        return List.of(Row.item(new ItemStack(Items.ENDER_PEARL), "8", null, -1.0F), Row.item(new ItemStack(Items.GOLDEN_APPLE), "12", null, -1.0F),
                Row.item(new ItemStack(Items.SPLASH_POTION), "5", null, -1.0F));
    }
}
