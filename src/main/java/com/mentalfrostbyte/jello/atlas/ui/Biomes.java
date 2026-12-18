package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/** Names and tints of biomes for the map. */
final class Biomes {
    private Biomes() {
    }

    /**
     * "minecraft:cherry_grove" as Minecraft names it in the game's language ("Cherry Grove", "Kirschblütenhain"); a
     * biome with no translation (modded) by its id, "Cherry Grove".
     */
    static String name(String id) {
        Identifier key = Identifier.tryParse(id);
        String plain = plain(id);
        return key != null ? Language.getInstance().getOrDefault(Util.makeDescriptionId("biome", key), plain) : plain;
    }

    /** The id as words: "minecraft:cherry_grove" as "Cherry Grove". */
    static String plain(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : path.split("_")) {
            if (!word.isEmpty()) {
                out.append(out.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.length() == 0 ? JelloText.t("atlas.biomes.unknown", "Unknown") : out.toString();
    }

    static int color(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        if (path.contains("cherry")) {
            return 0xFFE8508F;
        }
        if (path.contains("snow") || path.contains("frozen") || path.contains("ice") || path.contains("grove")
                || path.contains("peaks")) {
            return 0xFF9DB6DC;
        }
        if (path.contains("badlands")) {
            return 0xFFE88A12;
        }
        if (path.contains("desert") || path.contains("beach")) {
            return 0xFFD9C27A;
        }
        if (path.contains("ocean") || path.contains("river")) {
            return 0xFF3D7FD6;
        }
        if (path.contains("jungle")) {
            return 0xFF0F6B1F;
        }
        if (path.contains("swamp")) {
            return 0xFF6B7A2E;
        }
        if (path.contains("taiga")) {
            return 0xFF2E7A6B;
        }
        if (path.contains("crimson")) {
            return 0xFFC2343A;
        }
        if (path.contains("warped")) {
            return 0xFF14998A;
        }
        if (path.contains("soul")) {
            return 0xFF8A6A52;
        }
        if (path.contains("basalt") || path.contains("wastes")) {
            return 0xFF8C8590;
        }
        if (path.contains("forest") || path.contains("birch")) {
            return 0xFF1C7A2A;
        }
        if (path.contains("plains") || path.contains("meadow") || path.contains("savanna")) {
            return 0xFFB7C94A;
        }
        if (path.contains("mushroom")) {
            return 0xFF8E3FE0;
        }
        return 0xFF6F8AA8;
    }
}
