package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Items as Minecraft names them, in Jello's language: "Goldener Apfel" for {@code golden_apple} in German. The script
 * keeps the item's id; only the words the card, the tests and the scenarios show change.
 */
final class ScriptItemNames {
    /** Minecraft's words in a language other than the game's, by Minecraft's code ("de_de"): loaded once each. */
    private static final Map<String, Language> OTHER = new ConcurrentHashMap<>();

    private ScriptItemNames() {
    }

    /**
     * Minecraft's name for the item ({@code golden_apple}, {@code minecraft:golden_apple}, {@code mod:gem}) in Jello's
     * language, or null when Minecraft has none (a modded item, a typo). English reads it in the sentence's lower case,
     * as the card always has ("Eat a golden apple"); other languages keep Minecraft's own spelling.
     */
    static @Nullable String name(String item) {
        String id = ScriptValues.itemId(item).replace(' ', '_');
        int colon = id.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
        String path = (colon < 0 ? id : id.substring(colon + 1)).replace('/', '.');
        if (path.isEmpty()) {
            return null;
        }
        Language words = words();
        String name = null;
        for (String kind : new String[]{"item.", "block."}) {
            String key = kind + namespace + "." + path;
            if (words.has(key)) {
                name = words.getOrDefault(key, path);
                break;
            }
        }
        if (name == null || name.isBlank()) {
            return null;
        }
        return JelloText.language() == JelloLanguage.ENGLISH ? name.toLowerCase(Locale.ROOT) : name;
    }

    /**
     * Minecraft's words in Jello's language: the game's own when Jello follows it or both are the same language,
     * otherwise Minecraft's file for Jello's language, so a German card in an English game still says "Goldener Apfel".
     */
    private static Language words() {
        JelloLanguage jello = JelloText.language();
        if (jello == JelloLanguage.forMinecraft(JelloText.minecraftCode())) {
            return Language.getInstance();
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getResourceManager() != null) {
                return OTHER.computeIfAbsent(minecraftCode(jello),
                        code -> ClientLanguage.loadFrom(mc.getResourceManager(), List.of(Language.DEFAULT, code), false));
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Tests and early start-up: the game's own words.
        }
        return Language.getInstance();
    }

    /** Minecraft's code for each of Jello's languages. */
    private static String minecraftCode(JelloLanguage language) {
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
}
