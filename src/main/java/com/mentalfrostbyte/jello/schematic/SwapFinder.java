package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.ai.jobs.AiItems;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.BlockFamilies;
import net.minecraft.data.BlockFamily;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * What "swap this for that" means for the blocks a schematic uses, as pairs for {@link Swaps}:
 * <ul>
 * <li>two blocks ("oak stairs", "spruce stairs"): that one, with its wall version (torches, signs);</li>
 * <li>two kinds of wood or two colours ("oak", "spruce"; "red", "blue"): every block of that kind that has a
 * counterpart, logs and stems, wood and hyphae included. The ones without are {@link Found#without()};</li>
 * <li>two blocks and {@code all}: the blocks made of them too ("stone bricks" with their stairs, slabs and walls).</li>
 * </ul>
 */
public final class SwapFinder {
    /**
     * @param blocks  what becomes what, blocks as they look now
     * @param without blocks of that kind in the schematic with no counterpart: they stay as they are
     * @param others  blocks made of the same stuff that a swap of one block leaves alone (it would take {@code all})
     * @param problem why nothing can be swapped, or null
     */
    public record Found(Map<Block, Block> blocks, List<Block> without, List<Block> others, @Nullable String problem) {
        public Found {
            blocks = Collections.unmodifiableMap(new LinkedHashMap<>(blocks));
            without = List.copyOf(without);
            others = List.copyOf(others);
        }

        static Found refuse(String problem) {
            return new Found(Map.of(), List.of(), List.of(), problem);
        }
    }

    /** Endings that mean the same part of different trees. */
    private static final List<List<String>> SAME_PART = List.of(List.of("_log", "_stem", "_block"), List.of("_wood", "_hyphae"),
            List.of("_sapling", "_propagule"));

    /** Kinds that name whole families: the woods, then the colours. From the game's own blocks, so new ones count. */
    private static final class Kinds {
        static final List<String> WOODS = before("_planks");
        static final List<String> COLOURS = before("_wool");

        private static List<String> before(String ending) {
            List<String> out = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                String path = path(block);
                if (path.endsWith(ending)) {
                    out.add(path.substring(0, path.length() - ending.length()));
                }
            }
            out.sort((a, b) -> b.length() - a.length()); // "dark_oak" before "oak"
            return List.copyOf(out);
        }
    }

    private SwapFinder() {
    }

    /**
     * @param used the blocks the schematic shows now
     * @param all  also swap what is made of them, when two blocks are named
     */
    public static Found find(String from, String to, boolean all, Collection<Block> used) {
        String a = clean(from);
        String b = clean(to);
        if (a.isEmpty() || b.isEmpty()) {
            return Found.refuse(JelloText.t("schematic.swap.two", "Say two blocks: what is there, and what it becomes"));
        }
        for (List<String> kind : List.of(Kinds.WOODS, Kinds.COLOURS)) {
            String wordA = kindWord(a, kind, used);
            String wordB = kindWord(b, kind, List.of());
            if (wordA != null && wordB != null) {
                return family(wordA, wordB, kind, used);
            }
            if (wordA != null && block(a) == null) {
                Block other = block(b);
                return Found.refuse(other == null ? unknown(to) : JelloText.t("schematic.swap.kind",
                        "“{0}” is many blocks: name one of them, or another kind like “{1}”", words(a), words(kind.getLast().equals(wordA) ? kind.getFirst() : kind.getLast())));
            }
        }
        Block source = block(a);
        Block target = block(b);
        if (source == null || target == null) {
            return Found.refuse(unknown(source == null ? from : to));
        }
        if (source == target) {
            return Found.refuse(JelloText.t("schematic.swap.same", "Those are the same block"));
        }
        if (all) {
            for (List<String> kind : List.of(Kinds.WOODS, Kinds.COLOURS)) {
                String wordA = wordIn(path(source), kind);
                String wordB = wordIn(path(target), kind);
                if (wordA != null && wordB != null && !wordA.equals(wordB)) {
                    return family(wordA, wordB, kind, used);
                }
            }
            return madeOf(source, target, used);
        }
        String problem = problem(source, target);
        if (problem != null) {
            return Found.refuse(problem);
        }
        Map<Block, Block> pairs = new LinkedHashMap<>();
        for (Block block : used) {
            if (block == source || sameItem(block, source)) {
                pairs.put(block, block == source ? target : like(block, target));
            }
        }
        if (pairs.isEmpty()) {
            return Found.refuse(noneHere(name(source)));
        }
        List<Block> others = new ArrayList<>(madeOf(source, target, used).blocks().keySet());
        others.removeAll(pairs.keySet());
        return new Found(pairs, List.of(), others, null);
    }

    /** Every block of one wood or colour as the same block of another. */
    private static Found family(String from, String to, List<String> kind, Collection<Block> used) {
        if (from.equals(to)) {
            return Found.refuse(JelloText.t("schematic.swap.same", "Those are the same block"));
        }
        Map<Block, Block> pairs = new LinkedHashMap<>();
        List<Block> without = new ArrayList<>();
        for (Block block : used) {
            String path = path(block);
            // Colour words also stand in names that aren't dyed: red tulips, red mushrooms, blue ice.
            if (!from.equals(wordIn(path, kind)) || kind == Kinds.COLOURS && !dyed(path, from)) {
                continue;
            }
            Block target = counterpart(path, from, to);
            if (target != null && problem(block, target) == null) {
                pairs.put(block, target);
            } else {
                without.add(block);
            }
        }
        if (pairs.isEmpty()) {
            return Found.refuse(without.isEmpty() ? noneHere(words(from))
                    : JelloText.t("schematic.swap.noCounterpart", "No {0} version of: {1}", words(to), names(without)));
        }
        return new Found(pairs, without, List.of(), null);
    }

    // ---- for the Swap blocks tab ----

    /** The woods by the word in their blocks' names ("oak", "dark_oak"), in the game's order. */
    public static List<String> woods() {
        List<String> out = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (path(block).endsWith("_planks")) {
                out.add(path(block).substring(0, path(block).length() - "_planks".length()));
            }
        }
        return out;
    }

    /** The wood {@code block} is made of, or null. */
    static @Nullable String woodOf(Block block) {
        return wordIn(path(block), Kinds.WOODS);
    }

    /** A wooden block in another wood: itself where it has that one already, null where that wood has none. */
    static @Nullable Block inWood(Block block, String wood) {
        String own = woodOf(block);
        Block out = own == null ? null : own.equals(wood) ? block : counterpart(path(block), own, wood);
        return out != null && (out == block || problem(block, out) == null) ? out : null;
    }

    /** {@code to} can stand where {@code from} is. */
    public static boolean fits(Block from, Block to) {
        return from != to && problem(from, to) == null;
    }

    /** {@code to} for {@code own}, and for the others of {@code used} its item places too (a torch on a wall). */
    static Map<Block, Block> withWallOnes(Block own, Block to, Collection<Block> used) {
        Map<Block, Block> out = new LinkedHashMap<>();
        for (Block block : used) {
            if (block == own || sameItem(block, own)) {
                out.put(block, block == own ? to : sameItem(own, to) ? block : like(block, to));
            }
        }
        return out;
    }

    /** {@code from} and what is made of it, as {@code to} and the same things made of that. */
    private static Found madeOf(Block from, Block to, Collection<Block> used) {
        BlockFamily a = familyOf(from);
        BlockFamily b = familyOf(to);
        Map<Block, Block> pairs = new LinkedHashMap<>();
        List<Block> without = new ArrayList<>();
        for (Block block : used) {
            if (block == from) {
                if (problem(block, to) == null) {
                    pairs.put(block, to);
                } else {
                    without.add(block);
                }
            } else if (a != null) {
                boolean base = a.getBaseBlock() == block;
                BlockFamily.Variant variant = a.getVariants().entrySet().stream().filter(e -> e.getValue() == block)
                        .map(Map.Entry::getKey).findFirst().orElse(null);
                if (!base && variant == null) {
                    continue;
                }
                Block target = b == null ? null : base ? b.getBaseBlock() : b.getVariants().get(variant);
                if (target != null && problem(block, target) == null) {
                    pairs.put(block, target);
                } else {
                    without.add(block);
                }
            }
        }
        return pairs.isEmpty() ? new Found(Map.of(), without, List.of(), without.isEmpty() ? noneHere(name(from))
                : JelloText.t("schematic.swap.noCounterpart", "No {0} version of: {1}", name(to), names(without)))
                : new Found(pairs, without, List.of(), null);
    }

    private static @Nullable BlockFamily familyOf(Block block) {
        List<BlockFamily> all = BlockFamilies.getAllFamilies().toList();
        return all.stream().filter(f -> f.getBaseBlock() == block).findFirst()
                .orElseGet(() -> all.stream().filter(f -> f.getVariants().containsValue(block)).findFirst().orElse(null));
    }

    private static @Nullable Block counterpart(String path, String from, String to) {
        String same = ("_" + path + "_").replace("_" + from + "_", "_" + to + "_");
        same = same.substring(1, same.length() - 1);
        Block block = Swaps.block(same);
        if (block != null) {
            return block;
        }
        for (List<String> endings : SAME_PART) {
            for (String ending : endings) {
                if (!same.endsWith(ending)) {
                    continue;
                }
                for (String other : endings) {
                    block = Swaps.block(same.substring(0, same.length() - ending.length()) + other);
                    if (block != null) {
                        return block;
                    }
                }
            }
        }
        return null;
    }

    /** Why {@code to} can't stand where {@code from} is, or null. */
    private static @Nullable String problem(Block from, Block to) {
        if (from.defaultBlockState().isAir()) {
            return JelloText.t("schematic.swap.air", "Air can't be swapped");
        }
        BlockState state = to.defaultBlockState();
        if (!placeable(to) && (placeable(from) || state.isAir())) {
            return JelloText.t("schematic.swap.notPlaced", "{0} is nothing you can place", name(to));
        }
        for (Property<?> half : List.of(BlockStateProperties.DOUBLE_BLOCK_HALF, BlockStateProperties.BED_PART)) {
            if (state.hasProperty(half) && !from.defaultBlockState().hasProperty(half)) {
                return JelloText.t("schematic.swap.twoBlocks", "{0} takes two blocks of room, {1} only one", name(to), name(from));
            }
        }
        return null;
    }

    private static boolean placeable(Block block) {
        return Materials.itemFor(block.defaultBlockState()) instanceof BlockItem;
    }

    private static boolean sameItem(Block a, Block b) {
        return Materials.itemFor(a.defaultBlockState()) != null
                && Materials.itemFor(a.defaultBlockState()) == Materials.itemFor(b.defaultBlockState());
    }

    /** Of the blocks {@code target}'s item places (a torch, a wall torch), the one shaped like {@code source}. */
    private static Block like(Block source, Block target) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (sameItem(block, target) && block.getStateDefinition().getProperties().equals(source.getStateDefinition().getProperties())) {
                return block;
            }
        }
        return target;
    }

    /** "oak" and "oak wood" name the kind, unless the schematic has blocks of oak wood. */
    private static @Nullable String kindWord(String typed, List<String> kind, Collection<Block> used) {
        String word = typed.endsWith("_wood") && kind == Kinds.WOODS && used.stream().noneMatch(b -> path(b).equals(typed))
                ? typed.substring(0, typed.length() - "_wood".length()) : typed;
        return kind.contains(word) ? word : null;
    }

    private static @Nullable String wordIn(String path, List<String> kind) {
        for (String word : kind) {
            if (("_" + path + "_").contains("_" + word + "_")) {
                return word;
            }
        }
        return null;
    }

    /** It comes in every colour. */
    private static boolean dyed(String path, String colour) {
        return Kinds.COLOURS.stream().allMatch(c -> counterpart(path, colour, c) != null);
    }

    /** "Minecraft:Oak Planks " to "oak_planks". */
    private static String clean(String typed) {
        String word = typed.strip().toLowerCase(Locale.ROOT).replaceAll("[\\s_]+", "_").replace("grey", "gray");
        return word.startsWith("minecraft:") ? word.substring("minecraft:".length()) : word;
    }

    /** The block a cleaned word names, one or many of them ("torches", "cobble"), or null. */
    private static @Nullable Block block(String word) {
        Optional<Block> direct = AiItems.forms(word).stream().map(Swaps::block).filter(b -> b != null).findFirst();
        if (direct.isPresent()) {
            return direct.get();
        }
        List<String> ids = AiItems.ids(word);
        return ids.size() == 1 ? Swaps.block(ids.getFirst()) : null;
    }

    private static String unknown(String typed) {
        return JelloText.t("schematic.swap.unknown", "No block is called “{0}”", typed.strip());
    }

    private static String noneHere(String what) {
        return JelloText.t("schematic.swap.none", "The schematic has no {0}", what);
    }

    private static String words(String word) {
        return word.replace('_', ' ');
    }

    private static String path(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }

    public static String name(Block block) {
        return block.getName().getString();
    }

    /** "Oak Leaves, Oak Sapling and 2 more". */
    public static String names(Collection<Block> blocks) {
        List<String> names = blocks.stream().map(SwapFinder::name).distinct().toList();
        return names.size() <= 4 ? String.join(", ", names) : JelloText.t("schematic.swap.andMore", "{0} and {1} more",
                String.join(", ", names.subList(0, 3)), names.size() - 3);
    }
}
