package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.render.chestesp.BoxChestESP;
import com.mentalfrostbyte.jello.module.impl.render.chestesp.OutlineChestESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;

/**
 * StorageESP, formerly ChestESP (Meteor parity name). Modes and the six old settings keep their names, values and
 * order, so the Box / Outline look and old configs carry over ({@code addLegacyName("ChestESP")} loads old configs
 * and keybinds).
 * <p>
 * Extended (07 §B.4 "all storage types"): barrels, shulker boxes, hoppers, furnaces (all three kinds) and
 * dispensers/droppers, each with a toggle and colour appended after the old settings. They default off, so the
 * default look is the old one.
 */
@InDevelopment
public class ChestESP extends ModuleWithModuleSettings {
    public ChestESP() {
        super(ModuleCategory.RENDER, "StorageESP", "Allows you to see chests through blocks",
                new OutlineChestESP(), new BoxChestESP());
        this.addLegacyName("ChestESP");
        this.registerSetting(new BooleanSetting("Show Regular Chests", "Renders the regular chest esp", true));
        this.registerSetting(new ColorSetting("Regular Color", "The render color", ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.registerSetting(new BooleanSetting("Show Trapped Chests", "Renders the regular chest esp", true));
        this.registerSetting(new ColorSetting("Trapped Color", "The render color", -13108));
        this.registerSetting(new BooleanSetting("Show Ender Chests", "Renders the regular chest esp", true));
        this.registerSetting(new ColorSetting("Ender Color", "The render color", -1848065));
        // New in the port.
        this.registerSetting(new BooleanSetting("Show Barrels", "Renders barrels", false));
        this.registerSetting(new ColorSetting("Barrel Color", "The render color", 0xFFFFC28A));
        this.registerSetting(new BooleanSetting("Show Shulkers", "Renders shulker boxes", false));
        this.registerSetting(new ColorSetting("Shulker Color", "The render color", 0xFFF07FD2));
        this.registerSetting(new BooleanSetting("Show Others", "Renders hoppers, furnaces, dispensers and droppers", false));
        this.registerSetting(new ColorSetting("Other Color", "The render color", 0xFFB4B4B4));
        BlockEntityTracker.ensureRegistered();
    }

    /**
     * The ARGB colour to draw {@code blockEntity} with (before the mode's alpha), or 0 when it is not shown. Reads the
     * parent's settings; call it as {@code ((ChestESP) mode.access()).colorFor(...)}. Order matters: trapped chests
     * are chests.
     */
    public int colorFor(BlockEntity blockEntity) {
        if (blockEntity instanceof TrappedChestBlockEntity) {
            return this.show("Show Trapped Chests", "Trapped Color");
        } else if (blockEntity instanceof ChestBlockEntity) {
            return this.show("Show Regular Chests", "Regular Color");
        } else if (blockEntity instanceof EnderChestBlockEntity) {
            return this.show("Show Ender Chests", "Ender Color");
        } else if (blockEntity instanceof BarrelBlockEntity) {
            return this.show("Show Barrels", "Barrel Color");
        } else if (blockEntity instanceof ShulkerBoxBlockEntity) {
            return this.show("Show Shulkers", "Shulker Color");
        } else if (blockEntity instanceof HopperBlockEntity || blockEntity instanceof AbstractFurnaceBlockEntity
                || blockEntity instanceof DispenserBlockEntity) {
            return this.show("Show Others", "Other Color");
        }
        return 0;
    }

    private int show(String toggle, String color) {
        return this.getBooleanValueFromSettingName(toggle) ? this.parseSettingValueToIntBySettingName(color) : 0;
    }
}
