package com.mentalfrostbyte.jello.ai.mine;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which items a mining job counts for its target blocks: an ore's drop ("minecraft:diamond_ore" counts diamonds), the
 * block itself for everything else and with Silk Touch. Ids are registry id strings.
 */
public final class Drops {
    private static final Map<String, String> ORE_DROPS = Map.ofEntries(
            Map.entry("coal_ore", "coal"),
            Map.entry("iron_ore", "raw_iron"),
            Map.entry("copper_ore", "raw_copper"),
            Map.entry("gold_ore", "raw_gold"),
            Map.entry("redstone_ore", "redstone"),
            Map.entry("lapis_ore", "lapis_lazuli"),
            Map.entry("diamond_ore", "diamond"),
            Map.entry("emerald_ore", "emerald"),
            Map.entry("nether_quartz_ore", "quartz"),
            Map.entry("nether_gold_ore", "gold_nugget"),
            Map.entry("gilded_blackstone", "gold_nugget"),
            Map.entry("glowstone", "glowstone_dust"),
            Map.entry("amethyst_cluster", "amethyst_shard"),
            Map.entry("clay", "clay_ball"),
            Map.entry("stone", "cobblestone"),
            Map.entry("deepslate", "cobbled_deepslate"),
            Map.entry("grass_block", "dirt"));

    private Drops() {
    }

    /** The item a block drops without Silk Touch (namespace kept; "deepslate_" ore variants drop the same). */
    public static String drop(String blockId) {
        int colon = blockId.indexOf(':');
        String ns = colon >= 0 ? blockId.substring(0, colon + 1) : "minecraft:";
        String path = colon >= 0 ? blockId.substring(colon + 1) : blockId;
        String base = path.startsWith("deepslate_") && path.endsWith("_ore") ? path.substring("deepslate_".length()) : path;
        String drop = ORE_DROPS.get(base);
        return drop != null ? ns + drop : ns + path;
    }

    /** Item ids a job mining {@code blocks} counts: each block's drop, and the block itself with Silk Touch. */
    public static Set<String> counted(List<String> blocks, List<String> silkTouch) {
        Set<String> out = new LinkedHashSet<>();
        for (String block : blocks) {
            out.add(silkTouch.contains(block) ? block : drop(block));
        }
        return out;
    }

    /** The id shown and counted as the job's target: the first block's item. */
    public static String target(List<String> blocks, List<String> silkTouch) {
        return blocks.isEmpty() ? "" : counted(List.of(blocks.get(0)), silkTouch).iterator().next();
    }
}
