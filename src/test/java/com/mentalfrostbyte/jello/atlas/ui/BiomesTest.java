package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Atlas's biome names: Minecraft's own name when the game has one, the id as words when it doesn't. */
class BiomesTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void minecraftBiomesUseTheGamesName() {
        assertEquals("Snowy Plains", Biomes.name("minecraft:snowy_plains"));
        assertEquals("Cherry Grove", Biomes.name("minecraft:cherry_grove"));
        // The game's name, not the id's words.
        assertEquals("Mushroom Fields", Biomes.name("minecraft:mushroom_fields"));
        assertEquals("Nether Wastes", Biomes.name("minecraft:nether_wastes"));
    }

    @Test
    void theNameFollowsTheGamesLanguage() {
        Language before = Language.getInstance();
        Map<String, String> german = Map.of("biome.minecraft.snowy_plains", "Verschneite Ebene");
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return german.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return german.containsKey(key);
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return before.getVisualOrder(text);
            }
        });
        try {
            assertEquals("Verschneite Ebene", Biomes.name("minecraft:snowy_plains"));
            assertEquals("Cherry Grove", Biomes.name("minecraft:cherry_grove"));
        } finally {
            Language.inject(before);
        }
    }

    @Test
    void everyJelloLanguageMapsToTheLanguageMinecraftShowsItFor() {
        for (com.mentalfrostbyte.jello.i18n.JelloLanguage language : com.mentalfrostbyte.jello.i18n.JelloLanguage.values()) {
            assertEquals(language, com.mentalfrostbyte.jello.i18n.JelloLanguage.forMinecraft(Biomes.minecraftCode(language)));
        }
    }

    @Test
    void biomesWithoutATranslationUseTheId() {
        assertEquals("Glow Marsh", Biomes.name("examplemod:glow_marsh"));
        assertEquals("Glow Marsh", Biomes.plain("examplemod:glow_marsh"));
        assertEquals("Unknown", Biomes.name("minecraft:"));
        assertEquals("Not An Id", Biomes.name("Not An Id"));
    }
}
