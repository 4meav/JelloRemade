package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.jobs.BuildNeeds;
import com.mentalfrostbyte.jello.ai.jobs.NeedsPlan;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.function.Consumer;

/**
 * The placed schematic's swaps, repeat and materials for a screen, {@code .schematic} and Tell Jello: {@link #view()} to
 * read, the rest to do. Every change goes to the active {@link Placement}, is saved with it and shows at once in the
 * preview, the material list and the progress; a running build stops, because what it was building changed. Client
 * thread only.
 */
public final class SchematicHelper {
    private static final SchematicHelper INSTANCE = new SchematicHelper();
    /** The needs plan is worked out again at most this often. */
    private static final int NEEDS_TICKS = 20;

    /** What an action came to; {@code text} says it to the player, done or why not. */
    public record Result(boolean ok, String text) {
    }

    /** Longest wait of {@link #whenReady} for the loaded chunks to be searched. */
    private static final int READY_TICKS = 600;

    /** One swapped block: the file's own and what stands for it. */
    public record Swap(Block from, Block to) {
    }

    /**
     * What a screen shows of the active placement. Read it again when {@link Placement#revision()} changes.
     *
     * @param swaps  every swapped block, in the order they were made
     * @param repeat how often it stands there, {@link Repeat#NONE} for once
     * @param copies copies in all, at least 1
     * @param size   the box of all copies together, in blocks
     * @param blocks blocks to build in all
     */
    public record View(String name, List<Swap> swaps, Repeat repeat, int copies, Vec3i size, long blocks) {
        public View {
            swaps = List.copyOf(swaps);
        }
    }

    private @Nullable NeedsPlan needs;
    private @Nullable PlacementView needsOf;
    private long needsAt;
    private @Nullable Consumer<NeedsPlan> waiting;
    private int waited;

    private SchematicHelper() {
    }

    public static SchematicHelper get() {
        return INSTANCE;
    }

    /** Null with no schematic placed here, or while its file loads. */
    public @Nullable View view() {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return null;
        }
        List<Swap> swaps = new ArrayList<>();
        view.placement().swaps().blocks().forEach((from, to) -> swaps.add(new Swap(from, to)));
        return new View(view.schematic().name(), swaps, view.repeat(), view.repeat().copies(), view.size(), view.visibleBlockCount());
    }

    // ---- swaps ----

    /**
     * Swaps blocks by the names a player types ({@link SwapFinder}): two blocks, two woods or two colours. Names are
     * those of the blocks as they look now, so a swap can be swapped again.
     *
     * @param all with two blocks: their stairs, slabs, walls and so on too
     */
    public Result swap(String from, String to, boolean all) {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return none();
        }
        SwapFinder.Found found = SwapFinder.find(from, to, all, used(view));
        if (found.problem() != null) {
            return new Result(false, found.problem());
        }
        Placement placement = view.placement();
        placement.setSwaps(placement.swaps().with(found.blocks()));
        SchematicManager.get().changed();
        List<String> pairs = found.blocks().entrySet().stream().map(e -> SwapFinder.name(e.getKey()) + " → " + SwapFinder.name(e.getValue())).distinct().toList();
        String text = JelloText.t("schematic.swap.done", "Swapped {0}", pairs.size() <= 4 ? String.join(", ", pairs)
                : JelloText.t("schematic.swap.andMore", "{0} and {1} more", String.join(", ", pairs.subList(0, 3)), pairs.size() - 3));
        if (!found.without().isEmpty()) {
            text += ". " + JelloText.t("schematic.swap.stay", "These stay as they are: {0}", SwapFinder.names(found.without()));
        }
        if (!found.others().isEmpty()) {
            text += ". " + JelloText.t("schematic.swap.others", "Add “all” to swap these too: {0}", SwapFinder.names(found.others()));
        }
        return new Result(true, text);
    }

    /** Swaps one block for another, for a picker: {@code from} as it looks now. */
    public Result swap(Block from, Block to) {
        return this.swap(Swaps.id(from), Swaps.id(to), false);
    }

    /** Takes one swap back: {@code from} is {@link Swap#from()}. */
    public Result unswap(Block from) {
        Placement placement = SchematicManager.get().active();
        if (placement == null) {
            return none();
        }
        placement.setSwaps(placement.swaps().without(from));
        SchematicManager.get().changed();
        return new Result(true, JelloText.t("schematic.swap.back", "{0} is itself again", SwapFinder.name(from)));
    }

    public Result clearSwaps() {
        Placement placement = SchematicManager.get().active();
        if (placement == null) {
            return none();
        }
        placement.setSwaps(Swaps.NONE);
        SchematicManager.get().changed();
        return new Result(true, JelloText.t("schematic.swap.cleared", "The schematic has its own blocks again"));
    }

    /**
     * One of the file's own blocks, for the Swap blocks tab.
     *
     * @param now   what stands for it, itself when it isn't swapped
     * @param count items of it in every copy
     * @param turns it lies, faces or hangs some way, and what stands for it does the same
     */
    public record Part(Block own, Block now, long count, boolean turns) {
        public boolean swapped() {
            return this.own != this.now;
        }
    }

    /** What the file is built of, wood first, then the most of. Blocks of one item (a torch, a torch on a wall) are one. */
    public List<Part> parts() {
        PlacementView view = SchematicManager.get().activeView();
        return view == null ? List.of() : parts(view);
    }

    static List<Part> parts(PlacementView view) {
        Map<Item, Block> first = new LinkedHashMap<>();
        Map<Item, Long> counts = new HashMap<>();
        List<BlockState> palette = view.schematic().palette();
        long[] cells = view.paletteCounts();
        for (int i = 0; i < cells.length; i++) {
            BlockState own = palette.get(i % palette.size());
            Item item = Materials.itemFor(own);
            long n = cells[i] * Materials.itemCount(own);
            if (!(item instanceof BlockItem) || n == 0) {
                continue;
            }
            counts.merge(item, n, Long::sum);
            first.merge(item, own.getBlock(), (a, b) -> ((BlockItem) item).getBlock() == b ? b : a);
        }
        List<Part> out = new ArrayList<>();
        first.forEach((item, own) -> {
            Block now = view.placement().swaps().blocks().getOrDefault(own, own);
            out.add(new Part(own, now, counts.get(item), turns(own, now)));
        });
        out.sort(Comparator.comparing((Part p) -> SwapFinder.woodOf(p.own()) == null).thenComparing(p -> -p.count()).thenComparing(p -> Swaps.id(p.own())));
        return out;
    }

    private static boolean turns(Block own, Block now) {
        BlockState a = own.defaultBlockState();
        BlockState b = now.defaultBlockState();
        for (Property<?> p : List.of(BlockStateProperties.AXIS, BlockStateProperties.HORIZONTAL_AXIS, BlockStateProperties.FACING,
                BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.FACING_HOPPER, BlockStateProperties.ROTATION_16)) {
            if (a.hasProperty(p) && b.hasProperty(p)) {
                return true;
            }
        }
        return false;
    }

    /** Swaps the file's own block {@code own} for {@code to}; itself takes the swap back. Other rows stay as they are. */
    public Result swapOwn(Block own, Block to) {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return none();
        }
        if (own != to && !SwapFinder.fits(own, to)) {
            return this.swap(own, to); // says why
        }
        Placement placement = view.placement();
        placement.setSwaps(placement.swaps().set(SwapFinder.withWallOnes(own, to, owned(view))));
        SchematicManager.get().changed();
        return new Result(true, own == to ? JelloText.t("schematic.swap.back", "{0} is itself again", SwapFinder.name(own))
                : JelloText.t("schematic.swap.done", "Swapped {0}", SwapFinder.name(own) + " → " + SwapFinder.name(to)));
    }

    /** Every wooden block of the file in one wood; what that wood doesn't have stays as the file has it. */
    public Result wholeWood(String wood) {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return none();
        }
        Placement placement = view.placement();
        Map<Block, Block> own = new LinkedHashMap<>();
        List<Block> without = new ArrayList<>();
        for (Block block : owned(view)) {
            if (SwapFinder.woodOf(block) != null) {
                Block to = SwapFinder.inWood(block, wood);
                own.put(block, to == null ? block : to);
                if (to == null) {
                    without.add(block);
                }
            }
        }
        if (own.isEmpty()) {
            return new Result(false, JelloText.t("schematic.swap.noWood", "There is no wood in this build"));
        }
        placement.setSwaps(placement.swaps().set(own));
        SchematicManager.get().changed();
        return new Result(true, without.isEmpty() ? "" : JelloText.t("schematic.swap.stay", "These stay as they are: {0}", SwapFinder.names(without)));
    }

    /** The wood all its wooden blocks are in now, as {@link #wholeWood} leaves them; null for a mix, or without any. */
    public static @Nullable String wood(PlacementView view) {
        List<Block> wooden = owned(view).stream().filter(b -> SwapFinder.woodOf(b) != null).toList();
        if (wooden.isEmpty()) {
            return null;
        }
        Map<Block, Block> swaps = view.placement().swaps().blocks();
        return SwapFinder.woods().stream().filter(wood -> wooden.stream().allMatch(b -> {
            Block to = SwapFinder.inWood(b, wood);
            return swaps.getOrDefault(b, b) == (to == null ? b : to);
        }) && wooden.stream().anyMatch(b -> SwapFinder.inWood(b, wood) != null)).findFirst().orElse(null);
    }

    /** Something in the file is made of wood. */
    public static boolean wooden(PlacementView view) {
        return owned(view).stream().anyMatch(b -> SwapFinder.woodOf(b) != null);
    }

    private static Set<Block> owned(PlacementView view) {
        Set<Block> out = new LinkedHashSet<>();
        for (BlockState state : view.schematic().palette()) {
            if (!Schematic.isAirOrIgnored(state)) {
                out.add(state.getBlock());
            }
        }
        return out;
    }

    /** The blocks it is built of as it looks now, for a picker. */
    public List<Block> blocks() {
        PlacementView view = SchematicManager.get().activeView();
        return view == null ? List.of() : List.copyOf(used(view));
    }

    private static Set<Block> used(PlacementView view) {
        Set<Block> out = new LinkedHashSet<>();
        for (BlockState state : view.schematic().palette()) {
            if (!Schematic.isAirOrIgnored(state)) {
                out.add(view.placement().swaps().apply(state).getBlock());
            }
        }
        return out;
    }

    // ---- repeat ----

    /** Builds it as often as {@code repeat} says; refuses what is too big or leaves the world. */
    public Result repeat(Repeat repeat) {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return none();
        }
        if (repeat.isNone()) {
            return this.repeatOff();
        }
        Placement placement = view.placement();
        int x = view.firstMax().getX() - view.firstMin().getX() + 1;
        int z = view.firstMax().getZ() - view.firstMin().getZ() + 1;
        String problem = repeat.refusal(x, view.schematic().sizeY(), z);
        ClientLevel level = Minecraft.getInstance().level;
        if (problem == null && level != null && (repeat.times(Direction.Axis.Y) > 1)) {
            int top = repeat.step(Direction.Axis.Y, view.schematic().sizeY()) * (repeat.times(Direction.Axis.Y) - 1);
            if (view.firstMin().getY() + Math.min(0, top) < level.getMinY() || view.firstMax().getY() + Math.max(0, top) > level.getMaxY()) {
                problem = JelloText.t("schematic.repeat.height", "That row leaves the world: fewer copies");
            }
        }
        if (problem != null) {
            return new Result(false, problem);
        }
        placement.setRepeat(repeat);
        SchematicManager.get().changed();
        PlacementView now = SchematicManager.get().activeView();
        return new Result(true, describe(repeat) + ": " + JelloText.t("schematic.repeat.blocks", "{0} blocks in all", now == null ? 0 : now.visibleBlockCount()));
    }

    public Result repeatOff() {
        Placement placement = SchematicManager.get().active();
        if (placement == null) {
            return none();
        }
        placement.setRepeat(Repeat.NONE);
        SchematicManager.get().changed();
        return new Result(true, JelloText.t("schematic.repeat.off", "The schematic stands there once"));
    }

    /** "5 in a row, east, 2 blocks apart", "5 × 3, east and south, every other one mirrored". */
    static String describe(Repeat r) {
        String gap = r.gap() == 0 && r.gap2() == 0 ? "" : r.way2() != null && r.gap() != r.gap2()
                ? ", " + JelloText.t("schematic.repeat.gaps", "{0} and {1} blocks apart", r.gap(), r.gap2())
                : ", " + (r.gap() == 1 ? JelloText.t("schematic.repeat.gap.one", "1 block apart") : JelloText.t("schematic.repeat.gap", "{0} blocks apart", r.gap()));
        return (r.way2() == null ? JelloText.t("schematic.repeat.row", "{0} in a row, {1}", r.times(), wayName(r.way()))
                : JelloText.t("schematic.repeat.grid", "{0} × {1}, {2} and {3}", r.times(), r.times2(), wayName(r.way()), wayName(r.way2()))) + gap
                + (r.mirrored() ? ", " + JelloText.t("schematic.repeat.mirrored", "every other one mirrored") : "");
    }

    private static String wayName(Direction way) {
        return switch (way) {
            case NORTH -> JelloText.t("schematic.way.north", "north");
            case SOUTH -> JelloText.t("schematic.way.south", "south");
            case EAST -> JelloText.t("schematic.way.east", "east");
            case WEST -> JelloText.t("schematic.way.west", "west");
            case UP -> JelloText.t("schematic.way.up", "up");
            case DOWN -> JelloText.t("schematic.way.down", "down");
        };
    }

    // ---- materials ----

    /**
     * Where everything the placement still needs comes from; null with nothing placed. Worked out again at most once a
     * second, so a screen may ask every frame. While {@link NeedsPlan#looking()} it may still find more.
     */
    public @Nullable NeedsPlan needs() {
        PlacementView view = SchematicManager.get().activeView();
        ClientLevel level = Minecraft.getInstance().level;
        if (view == null || level == null) {
            return null;
        }
        long now = level.getGameTime();
        if (this.needs == null || this.needsOf != view || Math.abs(now - this.needsAt) >= NEEDS_TICKS) {
            this.needs = BuildNeeds.now();
            this.needsOf = view;
            this.needsAt = now;
        }
        return this.needs;
    }

    /** Hands over {@link #needs()} once everything is looked at, or as it stands after half a minute; not without a placement. */
    public void whenReady(Consumer<NeedsPlan> then) {
        this.waiting = then;
        this.waited = 0;
    }

    /** Each client tick, from {@link SchematicManager}. */
    void tick() {
        Consumer<NeedsPlan> then = this.waiting;
        if (then == null) {
            return;
        }
        NeedsPlan plan = this.needs();
        if (plan == null || !plan.looking() || ++this.waited >= READY_TICKS) {
            this.waiting = null;
            if (plan != null) {
                then.accept(plan);
            }
        }
    }

    /**
     * Gets the materials, then builds. What it can't get it says first and waits for an answer ("Skip them" builds
     * without). {@link SchematicBuilder} tracks it like any build. Not in Jello Legit.
     */
    public Result gather() {
        PlacementView view = SchematicManager.get().activeView();
        if (view == null) {
            return none();
        }
        if (JelloAi.get().legit()) {
            return new Result(false, JelloText.t("ai.gather.notLegit", "Jello gets a build's materials in Jello, not in Jello Legit"));
        }
        if (!SchematicBuilder.get().gather(view)) {
            return new Result(false, JelloText.t("schematic.gather.cant", "Jello AI can't start here"));
        }
        return new Result(true, JelloText.t("schematic.gather.started", "Getting what {0} needs, then building it", view.schematic().name()));
    }

    private static Result none() {
        Placement placement = SchematicManager.get().active();
        String error = placement == null ? null : SchematicManager.get().loadError(placement.file());
        return new Result(false, placement == null ? JelloText.t("ai.build.none", "Load a schematic first")
                : error != null ? error : JelloText.t("command.schematic.stillLoading", "{0} is still loading", placement.file()));
    }
}
