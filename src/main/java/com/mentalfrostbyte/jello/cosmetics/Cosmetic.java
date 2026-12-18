package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One wearable cosmetic. Every model and texture is drawn in code ({@link CosmeticModels}, {@link CosmeticTextures})
 * from these colours: {@code light} and {@code dark} are the two ends of its gradient (top to bottom of a cape, root
 * to tip of a wing), {@code accent} a detail colour (a hat band, a crown's gems, a bee's stripes).
 *
 * @param id    stable key saved in {@code sigma5/cosmetics.json}
 * @param model which shape draws it, within its category
 */
public record Cosmetic(String id, String name, CosmeticCategory category, String model, int light, int dark, int accent) {
    private static final Map<CosmeticCategory, List<Cosmetic>> BY_CATEGORY = new EnumMap<>(CosmeticCategory.class);

    static {
        cape("jello_blue", "Jello Blue", 0xFF5AA9FF, 0xFF2F6FD6, 0xFFFFFFFF);
        cape("sunset", "Sunset", 0xFFFF9A5A, 0xFFD6456B, 0xFFFFE3B0);
        cape("mint", "Mint", 0xFF7EE8C6, 0xFF2AA58A, 0xFFFFFFFF);
        cape("night_sky", "Night Sky", 0xFF22264A, 0xFF5B4BB3, 0xFFFFF4C8);
        cape("snow", "Snow", 0xFFFFFFFF, 0xFFCFD8E3, 0xFF8FB8E8);
        cape("ember", "Ember", 0xFFFFCF5A, 0xFFE0492B, 0xFFFFF1B8);

        add("feather", "Feather", CosmeticCategory.WINGS, "feather", 0xFFFBFCFE, 0xFFD9E0EA, 0xFFE9EEF4);
        add("dragon", "Dragon", CosmeticCategory.WINGS, "dragon", 0xFF5B4BB3, 0xFF22264A, 0xFF2A2540);
        add("butterfly", "Butterfly", CosmeticCategory.WINGS, "butterfly", 0xFFFF9A5A, 0xFF3D99F6, 0xFF26262B);
        add("frost", "Frost", CosmeticCategory.WINGS, "frost", 0xFFCFEFFF, 0xFF6FB7FF, 0xFFFFFFFF);
        add("ember_wings", "Ember", CosmeticCategory.WINGS, "ember", 0xFFFFCF5A, 0xFFE0492B, 0xFF7A2414);
        add("leaf", "Leaf", CosmeticCategory.WINGS, "leaf", 0xFFA6E36B, 0xFF3E8F3A, 0xFF2D6B2A);

        add("beanie", "Beanie", CosmeticCategory.HATS, "beanie", 0xFF3D99F6, 0xFF2A78D0, 0xFFFFFFFF);
        add("top_hat", "Top Hat", CosmeticCategory.HATS, "top_hat", 0xFF2E2E34, 0xFF1C1C21, 0xFFD6456B);
        add("crown", "Crown", CosmeticCategory.HATS, "crown", 0xFFF5C542, 0xFFD9A21E, 0xFFD6456B);
        add("cap", "Cap", CosmeticCategory.HATS, "cap", 0xFFD6456B, 0xFFB13456, 0xFFFFFFFF);
        add("party", "Party", CosmeticCategory.HATS, "party", 0xFFFF9A5A, 0xFFD6456B, 0xFFFFE066);
        add("headphones", "Headphones", CosmeticCategory.HATS, "headphones", 0xFF55555C, 0xFF2A2A2E, 0xFF3D99F6);

        add("gold", "Gold", CosmeticCategory.HALOS, "halo", 0xFFFFE08A, 0xFFF5C542, 0xFFFFF6D6);
        add("ice", "Ice", CosmeticCategory.HALOS, "halo", 0xFFD2F0FF, 0xFF8FD3FF, 0xFFFFFFFF);
        add("rose", "Rose", CosmeticCategory.HALOS, "halo", 0xFFFFC2D4, 0xFFFF8FB1, 0xFFFFFFFF);

        add("slime", "Slime", CosmeticCategory.PETS, "slime", 0xFF9CF0A6, 0xFF5BC46A, 0xFF2F6B37);
        add("bee", "Bee", CosmeticCategory.PETS, "bee", 0xFFF5C542, 0xFFE0A526, 0xFF2A2A2E);
        add("axolotl", "Axolotl", CosmeticCategory.PETS, "axolotl", 0xFFFFC2D2, 0xFFFF9AB8, 0xFFD94C86);
    }

    private static void cape(String id, String name, int light, int dark, int accent) {
        add(id, name, CosmeticCategory.CAPES, "cape", light, dark, accent);
    }

    private static void add(String id, String name, CosmeticCategory category, String model, int light, int dark, int accent) {
        BY_CATEGORY.computeIfAbsent(category, c -> new ArrayList<>()).add(new Cosmetic(id, name, category, model, light, dark, accent));
    }

    /** The name shown to players, in the current language; {@code name} stays the English fallback. */
    public String label() {
        return JelloText.t("wardrobe.item." + this.id, this.name);
    }

    /** The cosmetics of a category in Wardrobe order (empty for {@link CosmeticCategory#EMOTES}: see {@link Emote}). */
    public static List<Cosmetic> of(CosmeticCategory category) {
        return Collections.unmodifiableList(BY_CATEGORY.getOrDefault(category, List.of()));
    }

    public static @Nullable Cosmetic byId(CosmeticCategory category, @Nullable String id) {
        if (id == null) {
            return null;
        }
        for (Cosmetic cosmetic : of(category)) {
            if (cosmetic.id.equals(id)) {
                return cosmetic;
            }
        }
        return null;
    }
}
