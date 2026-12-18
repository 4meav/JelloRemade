package com.mentalfrostbyte.jello.module.impl.gui.info;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;

/**
 * What a block drops, for Block info. Loot tables live on the server, so this is the vanilla table for the blocks
 * people ask about (ores, stone, grass, glowstone, ...) and "the block itself" for the rest. Fortune follows the
 * vanilla formulas: ore drops multiply up to (level + 1) times, the "uniform bonus" blocks add up to one per level,
 * up to their cap.
 */
final class Drops {
    /** How Fortune changes a drop. */
    enum Fortune {
        /** No effect. */
        NONE,
        /** Vanilla's ore_drops: up to (level + 1) times the count. */
        ORE,
        /** Vanilla's uniform_bonus_count: up to +level, capped. */
        UNIFORM
    }

    record Rule(Item item, int min, int max, Fortune fortune, int cap) {
    }

    /** One line of the card: the item it shows, and the text. */
    record Result(ItemStack icon, String text, String detail, boolean warn) {
    }

    private static final Map<Block, Rule> RULES = new HashMap<>();

    private static void rule(Item item, int min, int max, Fortune fortune, int cap, Block... blocks) {
        for (Block block : blocks) {
            RULES.put(block, new Rule(item, min, max, fortune, cap));
        }
    }

    static {
        rule(Items.COAL, 1, 1, Fortune.ORE, 0, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE);
        rule(Items.RAW_IRON, 1, 1, Fortune.ORE, 0, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE);
        rule(Items.RAW_COPPER, 2, 5, Fortune.ORE, 0, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE);
        rule(Items.RAW_GOLD, 1, 1, Fortune.ORE, 0, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE);
        rule(Items.REDSTONE, 4, 5, Fortune.UNIFORM, 0, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE);
        rule(Items.LAPIS_LAZULI, 4, 9, Fortune.ORE, 0, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE);
        rule(Items.DIAMOND, 1, 1, Fortune.ORE, 0, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE);
        rule(Items.EMERALD, 1, 1, Fortune.ORE, 0, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE);
        rule(Items.QUARTZ, 1, 1, Fortune.ORE, 0, Blocks.NETHER_QUARTZ_ORE);
        rule(Items.GOLD_NUGGET, 2, 6, Fortune.ORE, 0, Blocks.NETHER_GOLD_ORE);
        rule(Items.GLOWSTONE_DUST, 2, 4, Fortune.UNIFORM, 4, Blocks.GLOWSTONE);
        rule(Items.MELON_SLICE, 3, 7, Fortune.UNIFORM, 9, Blocks.MELON);
        rule(Items.PRISMARINE_CRYSTALS, 2, 3, Fortune.UNIFORM, 5, Blocks.SEA_LANTERN);
        rule(Items.COBBLESTONE, 1, 1, Fortune.NONE, 0, Blocks.STONE);
        rule(Items.COBBLED_DEEPSLATE, 1, 1, Fortune.NONE, 0, Blocks.DEEPSLATE);
        rule(Items.DIRT, 1, 1, Fortune.NONE, 0, Blocks.GRASS_BLOCK, Blocks.MYCELIUM, Blocks.PODZOL, Blocks.DIRT_PATH);
        rule(Items.CLAY_BALL, 4, 4, Fortune.NONE, 0, Blocks.CLAY);
        rule(Items.BOOK, 3, 3, Fortune.NONE, 0, Blocks.BOOKSHELF);
        rule(Items.SNOWBALL, 4, 4, Fortune.NONE, 0, Blocks.SNOW_BLOCK);
    }

    private Drops() {
    }

    /** Blocks that drop nothing unless mined with Silk Touch. */
    private static boolean silkOnly(BlockState state) {
        return state.is(BlockTags.IMPERMEABLE) || state.is(Blocks.GLASS_PANE) || state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE)
                || state.is(Blocks.BLUE_ICE);
    }

    /**
     * @param harvests whether the held item harvests the block at all (right tool, or no tool needed)
     * @param fortune  the held item's Fortune level
     * @param silk     whether the held item has Silk Touch
     */
    static Result of(BlockState state, boolean harvests, int fortune, boolean silk) {
        Block block = state.getBlock();
        ItemStack self = new ItemStack(block.asItem());
        if (!harvests) {
            return new Result(ItemStack.EMPTY, JelloText.t("modtext.lookinfo.noDrops", "No drops"), JelloText.t("modtext.lookinfo.wrongTool", "wrong tool"), true);
        }
        if (silk && !self.isEmpty()) {
            return new Result(self, JelloText.t("modtext.lookinfo.dropsOne", "Drops 1 {0}", name(self)), JelloText.t("modtext.lookinfo.silkTouch", "Silk Touch"), false);
        }
        if (silkOnly(state)) {
            return new Result(ItemStack.EMPTY, JelloText.t("modtext.lookinfo.noDrops", "No drops"), JelloText.t("modtext.lookinfo.needsSilk", "needs Silk Touch"), false);
        }

        Rule rule = RULES.get(block);
        if (rule == null) {
            return self.isEmpty() ? new Result(ItemStack.EMPTY, JelloText.t("modtext.lookinfo.noDrops", "No drops"), "", false) : new Result(self, JelloText.t("modtext.lookinfo.dropsOne", "Drops 1 {0}", name(self)), "", false);
        }

        ItemStack item = new ItemStack(rule.item());
        String count = rule.min() == rule.max() ? String.valueOf(rule.min()) : rule.min() + "-" + rule.max();
        String text = JelloText.t("modtext.lookinfo.dropsMany", "Drops {0} {1}", count, name(item));
        if (fortune <= 0 || rule.fortune() == Fortune.NONE) {
            return new Result(item, text, "", false);
        }
        int max = switch (rule.fortune()) {
            case ORE -> rule.max() * (fortune + 1);
            case UNIFORM -> rule.max() + fortune;
            case NONE -> rule.max();
        };
        if (rule.cap() > 0) {
            max = Math.min(max, rule.cap());
        }
        return new Result(item, text, JelloText.t("modtext.lookinfo.fortune", "Fortune {0} up to {1}", roman(fortune), max), false);
    }

    private static String name(ItemStack stack) {
        return stack.getHoverName().getString();
    }

    static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(level);
        };
    }
}
