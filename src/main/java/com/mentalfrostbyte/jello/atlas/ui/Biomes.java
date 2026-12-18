package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Names and tints of biomes for the map. */
final class Biomes {
    /** Minecraft's words in a language other than the game's, by Minecraft's code ("de_de"): loaded once each. */
    private static final Map<String, Language> OTHER = new ConcurrentHashMap<>();

    private Biomes() {
    }

    /**
     * "minecraft:cherry_grove" as Minecraft names it in Jello's language ("Cherry Grove", "Kirschblütenhain"); a biome
     * with no translation (modded) by its id, "Cherry Grove".
     */
    static String name(String id) {
        Identifier key = Identifier.tryParse(id);
        String plain = plain(id);
        return key != null ? words().getOrDefault(Util.makeDescriptionId("biome", key), plain) : plain;
    }

    /**
     * Minecraft's words in Jello's language: the game's own when Jello follows it or both are the same language,
     * otherwise Minecraft's file for Jello's language, so a German Atlas in an English game still says "Verschneite Ebene".
     */
    private static Language words() {
        JelloLanguage jello = JelloText.language();
        Minecraft mc = Minecraft.getInstance();
        if (jello == JelloLanguage.forMinecraft(JelloText.minecraftCode()) || mc == null || mc.getResourceManager() == null) {
            return Language.getInstance();
        }

        return OTHER.computeIfAbsent(minecraftCode(jello),
                code -> ClientLanguage.loadFrom(mc.getResourceManager(), List.of(Language.DEFAULT, code), false));
    }

    /** Minecraft's code for each of Jello's languages. */
    static String minecraftCode(JelloLanguage language) {
        return switch (language) {
            case ENGLISH -> "en_us";
            case GERMAN -> "de_de";
            case SPANISH -> "es_es";
            case FRENCH -> "fr_fr";
            case PORTUGUESE_BRAZIL -> "pt_br";
            case POLISH -> "pl_pl";
            case RUSSIAN -> "ru_ru";
            case CHINESE_SIMPLIFIED -> "zh_cn";
            case JAPANESE -> "ja_jp";
        };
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
