package com.mentalfrostbyte.jello.module.impl.item.craft;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plans AutoBrew's reagent chain from a water bottle to the chosen potion.
 * <p>On 26.3 brewing is data-driven: {@code PotionBrewing} is gone and the mixes are {@code BrewingRecipe}s in the
 * server's recipe manager, which is not sent to clients (the client only gets the reagent/input item sets). So the
 * planner carries vanilla's mix table ({@code VanillaBrewingProvider}) and finds the shortest chain with a
 * breadth-first search; the container step (gunpowder for splash, then dragon's breath for lingering) comes last.
 */
final class BrewPlanner {
    /** One brewing state: a bottle item holding a potion. */
    record Stage(Item container, Holder<Potion> potion) {
        boolean matches(ItemStack stack) {
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            return stack.is(this.container) && contents != null && contents.is(this.potion);
        }
    }

    /** {@code stages.get(i)} plus {@code reagents.get(i)} brews {@code stages.get(i + 1)}; the last stage is the goal. */
    record Plan(List<Stage> stages, List<Item> reagents) {
        Stage goal() {
            return this.stages.getLast();
        }

        /** Index of the stage {@code stack} is at, or -1 when it is not part of this plan. */
        int stageOf(ItemStack stack) {
            for (int i = this.stages.size() - 1; i >= 0; i--) {
                if (this.stages.get(i).matches(stack)) {
                    return i;
                }
            }
            return -1;
        }
    }

    private record Mix(Holder<Potion> input, Item reagent, Holder<Potion> output) {
    }

    /** Display name → potion, in the order shown in the ClickGUI. Built on first use (touches the registries). */
    static final List<String> NAMES = List.of(
            "Strength II", "Strength", "Strength (long)", "Swiftness II", "Swiftness", "Swiftness (long)",
            "Fire Resistance", "Fire Resistance (long)", "Healing II", "Healing", "Regeneration II", "Regeneration",
            "Regeneration (long)", "Night Vision", "Night Vision (long)", "Invisibility", "Invisibility (long)",
            "Water Breathing", "Water Breathing (long)", "Leaping II", "Leaping", "Slow Falling", "Slow Falling (long)",
            "Turtle Master II", "Turtle Master", "Poison II", "Harming II", "Harming", "Weakness", "Slowness IV",
            "Awkward");

    private static @Nullable Map<String, Holder<Potion>> potions;
    private static @Nullable List<Mix> mixes;

    private BrewPlanner() {
    }

    private static Map<String, Holder<Potion>> potions() {
        if (potions == null) {
            Map<String, Holder<Potion>> map = new LinkedHashMap<>();
            map.put("Strength II", Potions.STRONG_STRENGTH);
            map.put("Strength", Potions.STRENGTH);
            map.put("Strength (long)", Potions.LONG_STRENGTH);
            map.put("Swiftness II", Potions.STRONG_SWIFTNESS);
            map.put("Swiftness", Potions.SWIFTNESS);
            map.put("Swiftness (long)", Potions.LONG_SWIFTNESS);
            map.put("Fire Resistance", Potions.FIRE_RESISTANCE);
            map.put("Fire Resistance (long)", Potions.LONG_FIRE_RESISTANCE);
            map.put("Healing II", Potions.STRONG_HEALING);
            map.put("Healing", Potions.HEALING);
            map.put("Regeneration II", Potions.STRONG_REGENERATION);
            map.put("Regeneration", Potions.REGENERATION);
            map.put("Regeneration (long)", Potions.LONG_REGENERATION);
            map.put("Night Vision", Potions.NIGHT_VISION);
            map.put("Night Vision (long)", Potions.LONG_NIGHT_VISION);
            map.put("Invisibility", Potions.INVISIBILITY);
            map.put("Invisibility (long)", Potions.LONG_INVISIBILITY);
            map.put("Water Breathing", Potions.WATER_BREATHING);
            map.put("Water Breathing (long)", Potions.LONG_WATER_BREATHING);
            map.put("Leaping II", Potions.STRONG_LEAPING);
            map.put("Leaping", Potions.LEAPING);
            map.put("Slow Falling", Potions.SLOW_FALLING);
            map.put("Slow Falling (long)", Potions.LONG_SLOW_FALLING);
            map.put("Turtle Master II", Potions.STRONG_TURTLE_MASTER);
            map.put("Turtle Master", Potions.TURTLE_MASTER);
            map.put("Poison II", Potions.STRONG_POISON);
            map.put("Harming II", Potions.STRONG_HARMING);
            map.put("Harming", Potions.HARMING);
            map.put("Weakness", Potions.WEAKNESS);
            map.put("Slowness IV", Potions.STRONG_SLOWNESS);
            map.put("Awkward", Potions.AWKWARD);
            potions = map;
        }
        return potions;
    }

    /** Vanilla 26.3's mixes ({@code VanillaBrewingProvider.buildMixes}); start mixes go from awkward. */
    private static List<Mix> mixes() {
        if (mixes == null) {
            List<Mix> list = new ArrayList<>();
            list.add(new Mix(Potions.WATER, Items.GLOWSTONE_DUST, Potions.THICK));
            list.add(new Mix(Potions.WATER, Items.REDSTONE, Potions.MUNDANE));
            list.add(new Mix(Potions.WATER, Items.NETHER_WART, Potions.AWKWARD));
            start(list, Items.BREEZE_ROD, Potions.WIND_CHARGED);
            start(list, Items.SLIME_BLOCK, Potions.OOZING);
            start(list, Items.STONE, Potions.INFESTED);
            start(list, Items.COBWEB, Potions.WEAVING);
            list.add(new Mix(Potions.AWKWARD, Items.GOLDEN_CARROT, Potions.NIGHT_VISION));
            list.add(new Mix(Potions.NIGHT_VISION, Items.REDSTONE, Potions.LONG_NIGHT_VISION));
            list.add(new Mix(Potions.NIGHT_VISION, Items.FERMENTED_SPIDER_EYE, Potions.INVISIBILITY));
            list.add(new Mix(Potions.LONG_NIGHT_VISION, Items.FERMENTED_SPIDER_EYE, Potions.LONG_INVISIBILITY));
            list.add(new Mix(Potions.INVISIBILITY, Items.REDSTONE, Potions.LONG_INVISIBILITY));
            start(list, Items.MAGMA_CREAM, Potions.FIRE_RESISTANCE);
            list.add(new Mix(Potions.FIRE_RESISTANCE, Items.REDSTONE, Potions.LONG_FIRE_RESISTANCE));
            start(list, Items.RABBIT_FOOT, Potions.LEAPING);
            list.add(new Mix(Potions.LEAPING, Items.REDSTONE, Potions.LONG_LEAPING));
            list.add(new Mix(Potions.LEAPING, Items.GLOWSTONE_DUST, Potions.STRONG_LEAPING));
            list.add(new Mix(Potions.LEAPING, Items.FERMENTED_SPIDER_EYE, Potions.SLOWNESS));
            list.add(new Mix(Potions.LONG_LEAPING, Items.FERMENTED_SPIDER_EYE, Potions.LONG_SLOWNESS));
            list.add(new Mix(Potions.SLOWNESS, Items.REDSTONE, Potions.LONG_SLOWNESS));
            list.add(new Mix(Potions.SLOWNESS, Items.GLOWSTONE_DUST, Potions.STRONG_SLOWNESS));
            list.add(new Mix(Potions.AWKWARD, Items.TURTLE_HELMET, Potions.TURTLE_MASTER));
            list.add(new Mix(Potions.TURTLE_MASTER, Items.REDSTONE, Potions.LONG_TURTLE_MASTER));
            list.add(new Mix(Potions.TURTLE_MASTER, Items.GLOWSTONE_DUST, Potions.STRONG_TURTLE_MASTER));
            list.add(new Mix(Potions.SWIFTNESS, Items.FERMENTED_SPIDER_EYE, Potions.SLOWNESS));
            list.add(new Mix(Potions.LONG_SWIFTNESS, Items.FERMENTED_SPIDER_EYE, Potions.LONG_SLOWNESS));
            start(list, Items.SUGAR, Potions.SWIFTNESS);
            list.add(new Mix(Potions.SWIFTNESS, Items.REDSTONE, Potions.LONG_SWIFTNESS));
            list.add(new Mix(Potions.SWIFTNESS, Items.GLOWSTONE_DUST, Potions.STRONG_SWIFTNESS));
            list.add(new Mix(Potions.AWKWARD, Items.PUFFERFISH, Potions.WATER_BREATHING));
            list.add(new Mix(Potions.WATER_BREATHING, Items.REDSTONE, Potions.LONG_WATER_BREATHING));
            start(list, Items.GLISTERING_MELON_SLICE, Potions.HEALING);
            list.add(new Mix(Potions.HEALING, Items.GLOWSTONE_DUST, Potions.STRONG_HEALING));
            list.add(new Mix(Potions.HEALING, Items.FERMENTED_SPIDER_EYE, Potions.HARMING));
            list.add(new Mix(Potions.STRONG_HEALING, Items.FERMENTED_SPIDER_EYE, Potions.STRONG_HARMING));
            list.add(new Mix(Potions.HARMING, Items.GLOWSTONE_DUST, Potions.STRONG_HARMING));
            list.add(new Mix(Potions.POISON, Items.FERMENTED_SPIDER_EYE, Potions.HARMING));
            list.add(new Mix(Potions.LONG_POISON, Items.FERMENTED_SPIDER_EYE, Potions.HARMING));
            list.add(new Mix(Potions.STRONG_POISON, Items.FERMENTED_SPIDER_EYE, Potions.STRONG_HARMING));
            start(list, Items.SPIDER_EYE, Potions.POISON);
            list.add(new Mix(Potions.POISON, Items.REDSTONE, Potions.LONG_POISON));
            list.add(new Mix(Potions.POISON, Items.GLOWSTONE_DUST, Potions.STRONG_POISON));
            start(list, Items.GHAST_TEAR, Potions.REGENERATION);
            list.add(new Mix(Potions.REGENERATION, Items.REDSTONE, Potions.LONG_REGENERATION));
            list.add(new Mix(Potions.REGENERATION, Items.GLOWSTONE_DUST, Potions.STRONG_REGENERATION));
            start(list, Items.BLAZE_POWDER, Potions.STRENGTH);
            list.add(new Mix(Potions.STRENGTH, Items.REDSTONE, Potions.LONG_STRENGTH));
            list.add(new Mix(Potions.STRENGTH, Items.GLOWSTONE_DUST, Potions.STRONG_STRENGTH));
            list.add(new Mix(Potions.WATER, Items.FERMENTED_SPIDER_EYE, Potions.WEAKNESS));
            list.add(new Mix(Potions.WEAKNESS, Items.REDSTONE, Potions.LONG_WEAKNESS));
            list.add(new Mix(Potions.AWKWARD, Items.PHANTOM_MEMBRANE, Potions.SLOW_FALLING));
            list.add(new Mix(Potions.SLOW_FALLING, Items.REDSTONE, Potions.LONG_SLOW_FALLING));
            mixes = list;
        }
        return mixes;
    }

    /** Vanilla's {@code buildStartMix}: awkward + reagent → potion (water + reagent → mundane is a dead end here). */
    private static void start(List<Mix> list, Item reagent, Holder<Potion> output) {
        list.add(new Mix(Potions.AWKWARD, reagent, output));
    }

    /** The plan for {@code name} (one of {@link #NAMES}) in {@code type} ("Drinkable", "Splash", "Lingering"); null if unknown. */
    static @Nullable Plan plan(String name, String type) {
        Holder<Potion> target = potions().get(name);
        if (target == null) {
            return null;
        }

        // Breadth-first over potions from water, so the chain uses the fewest reagents.
        Map<Holder<Potion>, Mix> via = new HashMap<>();
        Deque<Holder<Potion>> queue = new ArrayDeque<>();
        queue.add(Potions.WATER);
        via.put(Potions.WATER, null);
        while (!queue.isEmpty() && !via.containsKey(target)) {
            Holder<Potion> potion = queue.poll();
            for (Mix mix : mixes()) {
                if (mix.input() == potion && !via.containsKey(mix.output())) {
                    via.put(mix.output(), mix);
                    queue.add(mix.output());
                }
            }
        }
        if (!via.containsKey(target)) {
            return null;
        }

        List<Mix> chain = new ArrayList<>();
        for (Mix mix = via.get(target); mix != null; mix = via.get(mix.input())) {
            chain.add(mix);
        }
        Collections.reverse(chain);

        List<Stage> stages = new ArrayList<>();
        List<Item> reagents = new ArrayList<>();
        stages.add(new Stage(Items.POTION, Potions.WATER));
        for (Mix mix : chain) {
            reagents.add(mix.reagent());
            stages.add(new Stage(Items.POTION, mix.output()));
        }
        if ("Splash".equals(type) || "Lingering".equals(type)) {
            reagents.add(Items.GUNPOWDER);
            stages.add(new Stage(Items.SPLASH_POTION, target));
        }
        if ("Lingering".equals(type)) {
            reagents.add(Items.DRAGON_BREATH);
            stages.add(new Stage(Items.LINGERING_POTION, target));
        }
        return new Plan(List.copyOf(stages), List.copyOf(reagents));
    }
}
