package com.mentalfrostbyte.jello.ai.tell;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Everything from the game that goes into a request, and nothing else (PLAN.md section 3): place names in this
 * dimension (no coordinates), recent place names, the dimension, and the inventory summary only when the player
 * switched it on. The name of the building design that is up, when there is one.
 */
public record GameFacts(String dimension, List<String> places, List<String> recent, @Nullable String inventory,
                        @Nullable String design) {
    public static final int MAX_PLACES = 40;
    public static final int MAX_PLACE_NAME = 32;
    public static final int MAX_RECENT = 5;

    public GameFacts {
        places = List.copyOf(places);
        recent = List.copyOf(recent);
    }

    /** Reads {@code world} on the client thread. */
    public static GameFacts of(TellWorld world, boolean inventory) {
        ResourceKey<Level> dimension = world.dimension();
        Set<String> names = new LinkedHashSet<>();
        Set<String> seen = new LinkedHashSet<>();
        for (TellWorld.Place place : world.places()) {
            if (place.dimension() != dimension || names.size() >= MAX_PLACES) {
                continue;
            }
            String name = TellText.cut(place.name(), MAX_PLACE_NAME);
            if (!name.isEmpty() && seen.add(name.toLowerCase(Locale.ROOT))) {
                names.add(name);
            }
        }
        List<String> recent = new ArrayList<>();
        for (String name : world.recentPlaces()) {
            String cut = TellText.cut(name, MAX_PLACE_NAME);
            // Only names of saved places: a recent go-to label may be coordinates, and coordinates are never sent.
            if (seen.contains(cut.toLowerCase(Locale.ROOT)) && recent.stream().noneMatch(cut::equalsIgnoreCase)) {
                recent.add(names.stream().filter(cut::equalsIgnoreCase).findFirst().orElse(cut));
                if (recent.size() >= MAX_RECENT) {
                    break;
                }
            }
        }
        return new GameFacts(dimensionName(dimension), new ArrayList<>(names), recent,
                inventory ? world.inventorySummary() : null, world.design());
    }

    /** "overworld", "the_nether", "the_end", or "other" (a modded dimension's name is not sent). */
    public static String dimensionName(ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) {
            return "overworld";
        } else if (dimension == Level.NETHER) {
            return "the_nether";
        } else if (dimension == Level.END) {
            return "the_end";
        }
        return "other";
    }
}
