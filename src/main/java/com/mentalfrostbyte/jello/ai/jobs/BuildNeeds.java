package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** The {@link NeedsPlan} of the placed schematic, from the bag, the known chests and the loaded chunks. Client thread. */
public final class BuildNeeds {
    /** Dug out of the ground anywhere in the Overworld, seen or not. */
    static final Set<String> UNDERGROUND = Set.of("minecraft:cobblestone", "minecraft:cobbled_deepslate");

    private BuildNeeds() {
    }

    /** What the placed schematic still needs and where it comes from; null without one, or without Jello AI. */
    public static @Nullable NeedsPlan now() {
        LocalPlayer player = Minecraft.getInstance().player;
        PlacementView view = SchematicManager.get().activeView();
        if (player == null || view == null || !(JelloAi.get() instanceof JelloAiEngine ai)) {
            return null;
        }
        Map<String, Integer> needs = new LinkedHashMap<>();
        for (Materials.Entry e : SchematicManager.get().materials()) {
            if (e.need() > 0) {
                needs.put(id(e.item()), (int) Math.min(Integer.MAX_VALUE, e.need()));
            }
        }
        Finder finder = new Finder(ai, player, view, Set.of());
        NeedsPlan.Work work = finder.plan(needs);
        return new NeedsPlan(work.plan().rows(), work.plan().steps(), finder.looking || !SchematicManager.get().progress().complete(),
                player.hasInfiniteMaterials() ? java.util.List.of() : KnownChests.unopened(player, p -> false).stream().map(p -> p.name()).toList());
    }

    static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** {@code pos} is a block of the placed schematic: never dug up to build it with. */
    static boolean partOf(@Nullable PlacementView view, long pos) {
        BlockState want = view == null ? null : view.desiredAt(Pos.x(pos), Pos.y(pos), Pos.z(pos));
        return want != null && !want.isAir();
    }

    /** One look at what is at hand. {@code tried}: sources that gave nothing ("mine minecraft:sand", "chest 1 2 3"). */
    static final class Finder {
        private final JelloAiEngine ai;
        private final LocalPlayer player;
        private final PlacementView view;
        private final Set<String> tried;
        /** It asked for blocks nobody has looked for yet: ask again in a moment. */
        boolean looking;

        Finder(JelloAiEngine ai, LocalPlayer player, PlacementView view, Set<String> tried) {
            this.ai = ai;
            this.player = player;
            this.view = view;
            this.tried = tried;
        }

        NeedsPlan.Work plan(Map<String, Integer> needs) {
            Map<String, Integer> bag = this.player.hasInfiniteMaterials() ? needs : this.bag(needs);
            Map<String, Integer> chests = new HashMap<>();
            Map<String, String> names = new HashMap<>();
            KnownStock.near(this.player, this.skipped()).forEach((item, held) -> {
                chests.put(id(item), held.count());
                names.put(id(item), held.name());
            });
            NeedsPlan.Work work = NeedsPlan.of(needs, new NeedsPlan.Known(bag, chests, names,
                    item -> this.tried.contains("make " + item) ? null : RecipeBook.GAME.get(item), this::source), false);
            return this.looking ? new NeedsPlan.Work(new NeedsPlan(work.plan().rows(), work.plan().steps(), true), work.take(), work.mine(), work.make())
                    : work;
        }

        Predicate<BlockPos> skipped() {
            return pos -> this.tried.contains("chest " + GoalSight.xyz(pos));
        }

        private Map<String, Integer> bag(Map<String, Integer> needs) {
            Map<String, Integer> out = Bag.counts(this.player.getInventory());
            // The build counts the other hand too.
            for (String id : needs.keySet()) {
                if (this.player.getOffhandItem().getItem() == BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(id))) {
                    out.merge(id, this.player.getOffhandItem().getCount(), Integer::sum);
                }
            }
            return out;
        }

        /** Where to dig for {@code item}: ores and stone below any Overworld ground, the rest only where it is seen. */
        private GoalPlan.@Nullable Target source(String item) {
            GoalPlan.Target t = this.tried.contains("mine " + item) ? null : GoalPlan.source(item);
            if (t == null || (t.y() != Integer.MIN_VALUE || UNDERGROUND.contains(item)) && this.player.level().dimension() == Level.OVERWORLD) {
                return t;
            }
            boolean ready = true;
            for (String block : t.blocks()) {
                this.ai.known(block); // it looks for as long as somebody asks
                ready &= this.ai.known().ready(block);
            }
            if (!ready) {
                this.looking = true;
                return null;
            }
            for (long pos : this.ai.known().positions(t.blocks(), this.ai.seenOrNull())) {
                if (!partOf(this.view, pos)) {
                    return t;
                }
            }
            return null;
        }
    }

    /**
     * What the world still lacks of a placement, a slice a tick: items to counts, in the order they are built (one copy
     * after the other, the lowest layers first). Stops
     * once it has {@code stacks} of them, as many as the bag takes in one go.
     */
    static final class Scan {
        private static final int CELLS = 40_000;
        private final PlacementView view;
        private final int stacks;
        private final Map<Item, Integer> found = new LinkedHashMap<>();
        private final BlockPos.MutableBlockPos at;
        private int box;
        private int taken;
        private boolean done;

        Scan(PlacementView view, int stacks) {
            this.view = view;
            this.stacks = stacks;
            this.at = corner(view.boxes().getFirst());
        }

        private static BlockPos.MutableBlockPos corner(BoundingBox box) {
            return new BlockPos.MutableBlockPos(box.minX(), box.minY(), box.minZ());
        }

        /** True once it is through. */
        boolean tick(ClientLevel level) {
            for (int n = 0; n < CELLS && !this.done; n++) {
                BlockState want = this.view.desiredAt(this.at);
                int count = want == null ? 0 : Materials.itemCount(want);
                if (count > 0 && Materials.itemFor(want) instanceof BlockItem item) {
                    BlockState world = level.getBlockState(this.at);
                    if (!BlockMatch.matches(world, want)) {
                        int had = this.found.getOrDefault(item, 0);
                        int now = had + (BlockMatch.grows(world, want) ? Math.max(1, count - Materials.itemCount(world)) : count);
                        int stack = item.getDefaultMaxStackSize();
                        this.taken += GoalPlan.ceilDiv(now, stack) - GoalPlan.ceilDiv(had, stack);
                        if (this.taken > this.stacks) {
                            this.done = true;
                            break;
                        }
                        this.found.put(item, now);
                    }
                }
                BoundingBox in = this.view.boxes().get(this.box);
                if (this.at.getX() < in.maxX()) {
                    this.at.setX(this.at.getX() + 1);
                } else if (this.at.getZ() < in.maxZ()) {
                    this.at.set(in.minX(), this.at.getY(), this.at.getZ() + 1);
                } else if (this.at.getY() < in.maxY()) {
                    this.at.set(in.minX(), this.at.getY() + 1, in.minZ());
                } else if (this.box + 1 < this.view.boxes().size()) {
                    this.at.set(corner(this.view.boxes().get(++this.box)));
                } else {
                    this.done = true;
                }
            }
            return this.done;
        }

        Map<String, Integer> found() {
            Map<String, Integer> out = new LinkedHashMap<>();
            this.found.forEach((item, n) -> out.put(id(item), n));
            return out;
        }
    }

    /** The bag's items by id, for a look before and after. */
    static Map<String, Integer> counts(LocalPlayer player, List<String> ids) {
        Map<String, Integer> all = Bag.counts(player.getInventory());
        Map<String, Integer> out = new HashMap<>();
        ids.forEach(id -> out.put(id, all.getOrDefault(id, 0)));
        return out;
    }
}
