package com.mentalfrostbyte.jello.module.impl.gui;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ItemListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.preview.PreviewHooks;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Marks slots holding chosen items with a Jello rounded background or outline, in every container and inventory
 * screen and optionally on the hotbar (lane PREVIEW; drawing in {@code jello.preview.ItemHighlightRenderer}).
 */
public class ItemHighlight extends Module {
    public static final String ITEMS = "Items";
    public static final String COLOR = "Color";
    public static final String STYLE = "Style";
    public static final String HOTBAR = "Hotbar";

    public ItemHighlight() {
        super(ModuleCategory.GUI, "ItemHighlight", "Highlights chosen items in inventories");
        this.setAvailableOnClassic(false);
        this.registerSetting(new ItemListSetting(ITEMS, "Items to highlight", Items.TOTEM_OF_UNDYING, Items.ENCHANTED_GOLDEN_APPLE, Items.NETHERITE_INGOT));
        this.registerSetting(new ColorSetting(COLOR, "Highlight colour", ColorHelper.field27961.getPrimaryColor()));
        this.registerSetting(new ModeSetting(STYLE, "How matching slots are marked", 0, "Background", "Outline"));
        this.registerSetting(new BooleanSetting(HOTBAR, "Also highlight the hotbar", true));
        PreviewHooks.install();
    }

    /** The module if it is registered and enabled, else null. */
    public static @Nullable ItemHighlight active() {
        ItemHighlight module = Client.getInstance().getModule(ItemHighlight.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public boolean matches(ItemStack stack) {
        return !stack.isEmpty() && ((ItemListSetting) this.getSettingMap().get(ITEMS)).contains(stack.getItem());
    }

    public int color() {
        return ((ColorSetting) this.getSettingMap().get(COLOR)).getCurrentValue();
    }

    public boolean outline() {
        return "Outline".equals(this.getStringSettingValueByName(STYLE));
    }

    public boolean hotbar() {
        return this.getBooleanValueFromSettingName(HOTBAR);
    }
}
