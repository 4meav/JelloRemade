package com.mentalfrostbyte.jello.schematic.mapart;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.List;

/**
 * The blocks a map picture can be laid with, one for each map colour they give. Only flat floors are built, so each
 * colour has its one shade for level ground; falling blocks are left out, so nothing needs holding up.
 */
public enum MapArtPalette {
    WOOL("Wool"),
    CONCRETE("Concrete"),
    WOOL_AND_TERRACOTTA("Wool + terracotta"),
    ALL("All blocks");

    /** Extra blocks for the map colours dyes do not give. */
    private static final String[] NATURAL = {
            "slime_block", "sandstone", "mushroom_stem", "redstone_block", "packed_ice", "iron_block",
            "oak_leaves[persistent=true]", "snow_block", "clay", "jungle_planks", "stone", "oak_planks", "quartz_block",
            "gold_block", "prismarine_bricks", "lapis_block", "emerald_block", "spruce_planks", "netherrack",
            "warped_nylium", "warped_planks", "warped_wart_block", "crimson_nylium", "crimson_planks", "crimson_hyphae",
            "warped_hyphae", "deepslate", "raw_iron_block", "verdant_froglight"};

    public final String label;

    /** One block of a palette: the state written to the schematic, the block, and its colour on a map (RGB). */
    public record Entry(String state, Block block, int colour) {
    }

    MapArtPalette(String label) {
        this.label = label;
    }

    /** {@link #label}, translated. */
    public String labelText() {
        return switch (this) {
            case WOOL -> JelloText.t("schematic.mapart.wool", "Wool");
            case CONCRETE -> JelloText.t("schematic.mapart.concrete", "Concrete");
            case WOOL_AND_TERRACOTTA -> JelloText.t("schematic.mapart.woolTerracotta", "Wool + terracotta");
            case ALL -> JelloText.t("schematic.mapart.all", "All blocks");
        };
    }

    public List<Entry> entries() {
        List<String> names = new ArrayList<>();
        for (DyeColor dye : DyeColor.values()) {
            if (this != CONCRETE) {
                names.add(dye.getName() + "_wool");
            }
            if (this == CONCRETE) {
                names.add(dye.getName() + "_concrete");
            }
        }
        if (this == WOOL_AND_TERRACOTTA || this == ALL) {
            names.add("terracotta");
            for (DyeColor dye : DyeColor.values()) {
                names.add(dye.getName() + "_terracotta");
            }
        }
        if (this == ALL) {
            names.addAll(List.of(NATURAL));
        }
        List<Entry> entries = new ArrayList<>();
        List<MapColor> used = new ArrayList<>();
        for (String name : names) {
            int bracket = name.indexOf('[');
            Identifier id = Identifier.withDefaultNamespace(bracket < 0 ? name : name.substring(0, bracket));
            Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (block == null) {
                continue;
            }
            MapColor colour = block.defaultMapColor();
            if (colour == MapColor.NONE || used.contains(colour)) {
                continue;
            }
            used.add(colour);
            entries.add(new Entry("minecraft:" + name, block, colour.calculateARGBColor(MapColor.Brightness.NORMAL) & 0xFFFFFF));
        }
        return entries;
    }
}
