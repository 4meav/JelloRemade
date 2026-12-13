package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Worn armour and the held items with their remaining durability. */
public class ArmorStatus extends PvpHudModule {
    public static final String LAYOUT = "Layout";
    public static final String VERTICAL = "Vertical";
    public static final String HORIZONTAL = "Horizontal";
    public static final String DURABILITY = "Durability";
    public static final String PERCENT = "Percent";
    public static final String NUMBER = "Number";
    public static final String HELD = "Held item";
    public static final String OFFHAND = "Offhand";
    public static final String BARS = "Durability bars";

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    public ArmorStatus() {
        super("Armor Status", "Shows your armour and held item durability", "pvp.armor", LEFT_COLUMN, 0, 0);
        this.registerSetting(new ModeSetting(LAYOUT, "Stack the items or put them in a row", 0, VERTICAL, HORIZONTAL));
        this.registerSetting(new ModeSetting(DURABILITY, "Show durability as a percentage or as uses left", 0, PERCENT, NUMBER));
        this.registerSetting(new BooleanSetting(HELD, "Include the item in your main hand", true));
        this.registerSetting(new BooleanSetting(OFFHAND, "Include the item in your offhand", false));
        this.registerSetting(new BooleanSetting(BARS, "Draw a durability bar under each item", true));
    }

    @Override
    protected boolean horizontal() {
        return HORIZONTAL.equals(this.getStringSettingValueByName(LAYOUT));
    }

    private Row row(ItemStack stack) {
        boolean damageable = stack.isDamageableItem();
        float left = damageable ? 1.0F - (float) stack.getDamageValue() / (float) stack.getMaxDamage() : 1.0F;
        String text = null;
        if (damageable) {
            text = NUMBER.equals(this.getStringSettingValueByName(DURABILITY))
                    ? String.valueOf(stack.getMaxDamage() - stack.getDamageValue())
                    : Math.round(left * 100.0F) + "%";
        } else if (stack.getCount() > 1) {
            text = "x" + stack.getCount();
        }
        boolean bar = damageable && this.getBooleanValueFromSettingName(BARS);
        return Row.item(stack, text, null, bar ? left : -1.0F);
    }

    @Override
    protected List<Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        List<Row> rows = new ArrayList<>();
        if (mc.player == null) {
            return rows;
        }

        for (EquipmentSlot slot : SLOTS) {
            ItemStack piece = mc.player.getItemBySlot(slot);
            if (!piece.isEmpty()) {
                rows.add(this.row(piece));
            }
        }
        // Held items only when they have a durability to show (a stack of blocks is not armour status).
        if (this.getBooleanValueFromSettingName(HELD)) {
            ItemStack held = mc.player.getMainHandItem();
            if (!held.isEmpty() && held.isDamageableItem()) {
                rows.add(this.row(held));
            }
        }
        if (this.getBooleanValueFromSettingName(OFFHAND)) {
            ItemStack off = mc.player.getOffhandItem();
            if (!off.isEmpty() && off.isDamageableItem()) {
                rows.add(this.row(off));
            }
        }
        return rows;
    }

    @Override
    protected List<Row> sampleRows() {
        ItemStack helmet = new ItemStack(Items.DIAMOND_HELMET);
        helmet.setDamageValue(helmet.getMaxDamage() / 4);
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(sword.getMaxDamage() * 9 / 10);
        return List.of(this.row(helmet), this.row(new ItemStack(Items.DIAMOND_CHESTPLATE)), this.row(sword));
    }
}
