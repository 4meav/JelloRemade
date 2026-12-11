package com.mentalfrostbyte.jello.module.impl.gui;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.preview.PreviewHooks;
import org.jspecify.annotations.Nullable;

/**
 * Jello previews of item contents (lane PREVIEW). All behaviour lives in {@code jello.preview}; this module holds
 * the settings and gates the hooks.
 * <ul>
 *   <li>Shulker boxes: the 9x3 grid with counts in a Jello panel tinted by the box colour, in every item tooltip
 *       (inventory, containers, creative tabs) and above the hotbar while the held-item name shows.</li>
 *   <li>Ender chest: the contents last seen in this server's or world's ender chest
 *       ({@code sigma5/echest/<key>.json}) with how long ago that was.</li>
 *   <li>Maps: the map image in the tooltip.</li>
 *   <li>Peek: middle-click a shulker in an inventory (or {@code .peek}) for a read-only Jello screen.</li>
 *   <li>Container memory: holding the memory key while looking at a container opened this session shows its
 *       contents.</li>
 * </ul>
 * Jello only: the Classic client never had this.
 */
public class InventoryPreview extends Module {
    public static final String SHULKERS = "Shulker boxes";
    public static final String SHIFT_ONLY = "Shift only";
    public static final String HELD_ITEM = "Held item";
    public static final String ENDER_CHEST = "Ender chest";
    public static final String MAPS = "Maps";
    public static final String MAP_SCALE = "Map scale";
    public static final String PEEK = "Middle-click peek";
    public static final String MEMORY = "Container memory";
    public static final String MEMORY_KEY = "Memory key";

    public InventoryPreview() {
        super(ModuleCategory.GUI, "InventoryPreview", "Previews shulkers, ender chests, maps and containers");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting(SHULKERS, "Show shulker box contents in tooltips", true));
        this.registerSetting(new BooleanSetting(SHIFT_ONLY, "Only preview while Shift is held", false));
        this.registerSetting(new BooleanSetting(HELD_ITEM, "Preview a shulker above the hotbar when you select it", true));
        this.registerSetting(new BooleanSetting(ENDER_CHEST, "Show your cached ender chest on ender chest items", true));
        this.registerSetting(new BooleanSetting(MAPS, "Show the map image in map tooltips", true));
        this.registerSetting(new NumberSetting<Float>(MAP_SCALE, "Size of the map preview", 1.0F, 0.5F, 2.0F, 0.1F));
        this.registerSetting(new BooleanSetting(PEEK, "Middle-click a shulker to look inside", true));
        this.registerSetting(new BooleanSetting(MEMORY, "Remember containers opened this session", true));
        this.registerSetting(new KeybindSetting(MEMORY_KEY, "Hold while looking at a container to see its contents", "key.keyboard.left.alt"));
        PreviewHooks.install();
    }

    /** The module if it is registered and enabled, else null (hooks call this every frame). */
    public static @Nullable InventoryPreview active() {
        InventoryPreview module = Client.getInstance().getModule(InventoryPreview.class);
        return module != null && module.isEnabled() ? module : null;
    }

    public boolean on(String setting) {
        return this.getBooleanValueFromSettingName(setting);
    }

    public KeybindSetting memoryKey() {
        return (KeybindSetting) this.getSettingMap().get(MEMORY_KEY);
    }
}
