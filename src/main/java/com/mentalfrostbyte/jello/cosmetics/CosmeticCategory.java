package com.mentalfrostbyte.jello.cosmetics;

import java.util.Locale;

/** The Wardrobe's sidebar, in order. One cosmetic per category is equipped at a time; emotes are picked for the wheel. */
public enum CosmeticCategory {
    CAPES("Capes", "Shown on your back. One at a time."),
    WINGS("Wings", "Fold while you walk, open when you jump."),
    HATS("Hats", "Sit on your head over the skin layer."),
    HALOS("Halos", "A soft ring that floats above you."),
    PETS("Pets", "Follow you around. Hidden in PvP."),
    EMOTES("Emotes", "Hold B in game to open the wheel. Pick up to 16, 8 to a page.");

    public final String title;
    public final String hint;

    CosmeticCategory(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    /** The key in {@code sigma5/cosmetics.json}. */
    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }
}
