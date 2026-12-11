package com.mentalfrostbyte.jello.preview;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What one preview panel shows: a titled grid of slots (shulker box, ender chest, remembered container) or a map.
 *
 * @param subtitle right-hand note on the title row ("5m ago"), or null
 * @param slots    every slot in container order, {@link ItemStack#EMPTY} for empty ones; empty for a map
 * @param columns  grid width (9 for chests and shulkers)
 * @param tint     RGB the panel is tinted with, or {@link #NO_TINT}
 * @param mapSize  map image size in 26.x GUI units (0 for a grid)
 */
public record PreviewContent(String title, @Nullable String subtitle, List<ItemStack> slots, int columns, int tint,
                             @Nullable MapId mapId, @Nullable MapItemSavedData mapData, float mapSize) {
    public static final int NO_TINT = -1;

    public static PreviewContent grid(String title, @Nullable String subtitle, List<ItemStack> slots, int columns, int tint) {
        return new PreviewContent(title, subtitle, slots, Math.max(1, columns), tint, null, null, 0.0F);
    }

    public static PreviewContent map(String title, MapId id, MapItemSavedData data, float sizeGui) {
        return new PreviewContent(title, null, List.of(), 1, NO_TINT, id, data, sizeGui);
    }

    public boolean isMap() {
        return this.mapId != null && this.mapData != null;
    }

    public int rows() {
        return Math.max(1, (this.slots.size() + this.columns - 1) / this.columns);
    }
}
