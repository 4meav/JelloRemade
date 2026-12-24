package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.storage.KindBook;
import com.mentalfrostbyte.jello.ai.storage.Leftover;
import com.mentalfrostbyte.jello.ai.storage.RoomPlan;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StoragePlanner;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageScan;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Sorts the storage room: opens every container to see what is in it, plans ({@link StoragePlanner}), then goes round
 * moving things. It counts what each container and the bag held before and after every visit, so it knows at any time
 * which items in the bag belong to the room; the player's own never leave it. When a container turns out different, is
 * full, gone or out of reach, it plans the rest again. It drops nothing: what has no place stays in the bag and is said.
 */
final class SortJob extends Job {
    /** Visits in a row that moved nothing before it stops trying. */
    private static final int MOST_IDLE = 6;

    private final KindBook book = new KindBook();
    /** Only opens what nobody has opened. */
    private final boolean look;
    private final boolean tidy = Storage.is(com.mentalfrostbyte.jello.ai.storage.StorageSwitch.TIDY);
    private @Nullable StorageRoom room;
    private List<StorageScan.Found> boxes = List.of();
    /** By container: what was in it when it was last seen. */
    private final Map<BlockPos, Map<String, Integer>> seen = new HashMap<>();
    private final Map<BlockPos, Integer> sizes = new HashMap<>();
    /** What the room had in all, corrected for what others put in or took out meanwhile. */
    private final Map<String, Integer> total = new TreeMap<>();
    /** What is in the bag and belongs to the room. */
    private final Map<String, Integer> carry = new TreeMap<>();
    private final List<String> notes = new ArrayList<>();
    private @Nullable Map<String, List<Integer>> homes;
    private final Deque<StoragePlanner.Visit> visits = new ArrayDeque<>();
    private @Nullable ChestTrip chest;
    private @Nullable ChestHands hands;
    private StorageScan.@Nullable Found at;
    private List<StoragePlanner.Op> ops = List.of();
    private boolean planned;
    private int trip;
    private int trips;
    private int tripsDone;
    private int moved;
    private int idle;
    /** This visit is to move things, not just to look. */
    private boolean working;
    private boolean started;
    private boolean said;

    SortJob(JelloAiEngine ai, JobSpec.Sort spec) {
        super(ai, spec);
        this.look = spec.look();
    }

    @Override
    Tick tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return Tick.RUNNING;
        }
        if (!this.started) {
            String no = this.begin(player);
            if (no != null) {
                this.said = true;
                return Tick.failed(no);
            }
        }
        ChestTrip going = this.chest;
        if (going == null) {
            return this.next(player);
        }
        switch (going.tick()) {
            case DONE -> this.visited();
            case FAILED -> this.unreachable(going.failure());
            default -> {
            }
        }
        return Tick.RUNNING;
    }

    private @Nullable String begin(LocalPlayer player) {
        this.started = true;
        StorageRoom set = Storage.room();
        if (set == null) {
            return Storage.noRoom();
        }
        if (!StorageScan.loaded(player.level(), set)) {
            return JelloText.t("ai.storage.tooFar", "Go to your storage room first: a part of it is too far away to see");
        }
        this.room = set;
        this.boxes = new ArrayList<>(StorageScan.find(player.level(), set).stream().filter(StorageScan.Found::usable).toList());
        if (this.boxes.isEmpty()) {
            return Storage.noContainers();
        }
        if (this.look) {
            this.boxes.removeIf(f -> Storage.known(f) != null);
            return this.boxes.isEmpty() ? JelloText.t("ai.storage.lookNone", "Every chest in your storage room was opened already") : null;
        }
        // A sort that was stopped left some in the bag: that goes on where it was.
        this.carry.putAll(Leftover.now(player, this.book));
        this.total.putAll(this.carry);
        return this.carry.isEmpty() && Storage.freeSlots(player) < StoragePlanner.LEAST_BAG ? Storage.bagFull() : null;
    }

    private Tick next(LocalPlayer player) {
        StorageScan.Found unseen = null;
        for (StorageScan.Found f : this.boxes) {
            if (!this.seen.containsKey(f.pos()) && (unseen == null || f.pos().distSqr(player.blockPosition()) < unseen.pos().distSqr(player.blockPosition()))) {
                unseen = f;
            }
        }
        if (unseen != null) {
            this.go(unseen, List.of());
            return Tick.RUNNING;
        }
        if (this.boxes.isEmpty()) {
            return this.finish(JelloText.t("ai.storage.noneReached", "Can't reach any of the chests in your storage room"));
        }
        if (this.look) {
            return this.looked();
        }
        if (this.idle > MOST_IDLE) {
            return this.finish(JelloText.t("ai.storage.gaveUp", "The chests kept changing, so it stopped before it was done"));
        }
        if (!this.planned) {
            this.plan(player);
        }
        StoragePlanner.Visit visit = this.visits.poll();
        if (visit == null) {
            return this.finish(null);
        }
        this.trip = this.tripsDone + visit.trip();
        this.go(this.boxes.get(visit.box()), visit.ops());
        return Tick.RUNNING;
    }

    private void go(StorageScan.Found to, List<StoragePlanner.Op> what) {
        this.at = to;
        this.ops = what;
        this.working = !what.isEmpty();
        ChestHands h = new ChestHands(this::opened);
        if (this.tidy && !this.look) {
            h.tidy(com.mentalfrostbyte.jello.ai.storage.ChestOrder.of(this.book));
        }
        this.hands = h;
        this.chest = ChestTrip.with(this.ai, new JobSpec.Place(to.block(), to.pos(), java.util.Objects.requireNonNull(this.ai.dimension())), h);
    }

    /** Plans from what is known now; with homes given out already, everything keeps its own. */
    private void plan(LocalPlayer player) {
        StoragePlanner planner = new StoragePlanner(this.book.kinds());
        List<StoragePlanner.Box> now = RoomPlan.boxes(this.boxes, this.seen, this.sizes);
        int bag = Storage.freeSlots(player) + planner.slots(this.carry);
        StoragePlanner.Plan plan = this.homes != null
                ? planner.again(this.homes, now, this.carry, bag, player.getX(), player.getY(), player.getZ())
                : planner.plan(now, this.carry, RoomPlan.rules(java.util.Objects.requireNonNull(this.room), this.boxes), bag,
                player.getX(), player.getY(), player.getZ());
        this.homes = plan.homes();
        this.visits.clear();
        this.visits.addAll(plan.visits());
        this.tripsDone = Math.max(0, this.trip - (this.carry.isEmpty() ? 0 : 1));
        this.trips = this.tripsDone + plan.trips();
        this.planned = true;
    }

    /** The container is open and this is in it: what to do there. */
    private List<ChestHands.Move> opened(List<ItemStack> slots) {
        StorageScan.Found f = java.util.Objects.requireNonNull(this.at);
        LocalPlayer player = Minecraft.getInstance().player;
        Map<String, Integer> now = this.book.counts(slots);
        Map<String, Integer> was = this.seen.put(f.pos(), now);
        Integer size = this.sizes.put(f.pos(), slots.size());
        if (was == null) {
            now.forEach((k, n) -> this.total.merge(k, n, Integer::sum));
            return List.of();
        }
        if (!was.equals(now) || size == null || size != slots.size()) {
            // Someone else was here since: the count follows, and the rest is planned again, from this very container.
            difference(was, now).forEach((k, n) -> this.total.merge(k, n, Integer::sum));
            this.planned = false;
            this.ops = List.of();
            if (player != null) {
                this.plan(player);
                StoragePlanner.Visit first = this.visits.peek();
                if (first != null && this.boxes.get(first.box()) == f) {
                    this.visits.poll();
                    this.ops = first.ops();
                }
            }
        }
        List<ChestHands.Move> out = new ArrayList<>();
        for (StoragePlanner.Op op : this.ops) {
            out.add(new ChestHands.Move(op.take(), s -> this.book.key(s).equals(op.key()), op.count()));
        }
        return out;
    }

    /** Closed again: what it holds now, what the bag does, and whether that is what was planned. */
    private void visited() {
        if (!java.util.Objects.requireNonNull(this.hands).opened()) {
            this.unreachable(null);
            return;
        }
        this.settle();
        StorageScan.Found f = java.util.Objects.requireNonNull(this.at);
        Map<String, Integer> expected = new TreeMap<>(this.book.counts(java.util.Objects.requireNonNull(this.hands).before()));
        for (StoragePlanner.Op op : this.ops) {
            expected.merge(op.key(), op.take() ? -op.count() : op.count(), Integer::sum);
        }
        expected.values().removeIf(n -> n == 0);
        if (!expected.equals(this.seen.get(f.pos()))) {
            this.planned = false;
        }
        this.chest = null;
        this.hands = null;
        this.at = null;
    }

    /** Books what the open container gained and lost. */
    private void settle() {
        ChestHands h = this.hands;
        StorageScan.Found f = this.at;
        if (h == null || f == null || !h.opened()) {
            return;
        }
        Map<String, Integer> after = this.book.counts(h.after());
        Map<String, Integer> bag = this.book.counts(h.bagAfter());
        Map<String, Integer> gained = difference(this.book.counts(h.before()), after);
        Map<String, Integer> bagGained = difference(this.book.counts(h.bagBefore()), bag);
        int n = 0;
        for (Map.Entry<String, Integer> e : gained.entrySet()) {
            String k = e.getKey();
            int in = e.getValue();
            n += Math.max(0, in);
            // The bag may have got more (it picked something up), but what left the container has to be in it.
            int gone = in < 0 ? Math.max(0, -in - bagGained.getOrDefault(k, 0)) : 0;
            int carried = this.carry.getOrDefault(k, 0) - in - gone;
            if (carried < 0) { // the player put in some of their own
                this.total.merge(k, -carried, Integer::sum);
            }
            this.carry.put(k, Math.max(0, carried));
        }
        this.carry.replaceAll((k, c) -> Math.min(c, bag.getOrDefault(k, 0))); // the player may have used some
        this.carry.values().removeIf(c -> c == 0);
        this.moved += n;
        if (this.working) {
            this.idle = gained.isEmpty() ? this.idle + 1 : 0;
        }
        this.seen.put(f.pos(), after);
    }

    /** {@code b} less {@code a}, only what differs. */
    private static Map<String, Integer> difference(Map<String, Integer> a, Map<String, Integer> b) {
        Map<String, Integer> out = new TreeMap<>(b);
        a.forEach((k, n) -> out.merge(k, -n, Integer::sum));
        out.values().removeIf(n -> n == 0);
        return out;
    }

    /** Can't get to it or it won't open: it is left as it is, and the rest is planned without it. */
    private void unreachable(@Nullable String why) {
        this.settle();
        StorageScan.Found f = java.util.Objects.requireNonNull(this.at);
        java.util.Objects.requireNonNull(this.chest).stop();
        this.boxes.remove(f);
        LocalPlayer player = Minecraft.getInstance().player;
        boolean gone = player != null && !StorageScan.storage(player.level().getBlockState(f.pos()));
        Map<String, Integer> held = this.seen.remove(f.pos());
        if (held != null) {
            held.forEach((k, n) -> this.total.merge(k, -n, Integer::sum));
        }
        this.notes.add(JelloText.t("ai.storage.skipped", "Left out the {0} at {1}, {2}, {3}: {4}", f.block(), f.pos().getX(), f.pos().getY(),
                f.pos().getZ(), gone ? JelloText.t("ai.storage.gone", "it is gone")
                : why != null ? why : JelloText.t("ai.stash.didntOpen", "The stash didn't open")));
        this.homes = null; // they go by number
        this.planned = false;
        this.chest = null;
        this.hands = null;
        this.at = null;
    }

    private Tick looked() {
        this.said = true;
        int all = this.total.values().stream().mapToInt(Integer::intValue).sum();
        this.ai.say(JelloText.t("ai.storage.looked", "Looked into {0}: {1} items in them.", this.seen.size(), AiWords.num(all)));
        this.notes.forEach(this.ai::say);
        return this.notes.isEmpty() ? Tick.DONE : Tick.done(this.notes.getFirst());
    }

    private Tick finish(@Nullable String problem) {
        Map<String, Integer> now = new TreeMap<>(this.carry);
        this.seen.values().forEach(held -> held.forEach((k, n) -> now.merge(k, n, Integer::sum)));
        Map<String, Integer> missing = difference(now, this.total);
        missing.values().removeIf(n -> n < 0);
        this.said = true;
        this.leave();
        List<String> why = new ArrayList<>();
        if (problem != null) {
            why.add(problem);
        }
        why.addAll(this.notes);
        if (!missing.isEmpty()) {
            why.add(JelloText.t("ai.storage.missing", "Not found again: {0}", items(missing)));
        }
        if (!this.carry.isEmpty()) {
            why.add(JelloText.t("ai.storage.stillInBag", "Still in your bag, with no room for it: {0}", items(this.carry)));
        }
        int all = this.total.values().stream().mapToInt(Integer::intValue).sum();
        String line = this.moved == 0 ? JelloText.t("ai.storage.sortedAlready", "Everything is where it belongs.")
                : JelloText.t("ai.storage.sorted", "Sorted {0} items. Trips: {1}.", AiWords.num(this.moved), Math.max(1, this.trip));
        if (missing.isEmpty()) {
            line += " " + JelloText.t("ai.storage.checked", "All {0} are there.", AiWords.num(all));
        }
        this.ai.say(line);
        why.forEach(this.ai::say);
        if (problem != null && this.moved == 0) {
            return Tick.failed(problem);
        }
        return why.isEmpty() ? Tick.DONE : Tick.done(why.getFirst());
    }

    private void leave() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            Leftover.set(player, this.book, this.carry);
        }
    }

    /** "64 Cobblestone, 3 Bread", the most first. */
    static String items(Map<String, Integer> counts) {
        Map<String, Integer> byId = new TreeMap<>();
        counts.forEach((k, n) -> byId.merge(KindBook.idOf(k), n, Integer::sum));
        List<String> ids = new ArrayList<>(new TreeSet<>(byId.keySet()));
        ids.sort(java.util.Comparator.comparingInt(id -> -byId.get(id)));
        List<String> out = new ArrayList<>();
        for (String id : ids.subList(0, Math.min(8, ids.size()))) {
            out.add(byId.get(id) + " " + GoalPlan.itemName(id));
        }
        if (ids.size() > 8) {
            out.add(JelloText.t("ai.storage.andMore", "and {0} more kinds", ids.size() - 8));
        }
        return String.join(", ", out);
    }

    @Override
    void end() {
        super.end();
        if (this.chest != null) {
            this.chest.stop();
            this.settle();
            this.chest = null;
        }
        if (!this.said && !this.carry.isEmpty()) {
            this.said = true;
            this.leave();
            this.ai.say(JelloText.t("ai.storage.stopped", "Stopped halfway. In your bag from the storage: {0}. The next sort puts it away.",
                    items(this.carry)));
        }
    }

    @Override
    @Nullable Trip trip() {
        return this.chest == null ? null : this.chest.trip();
    }

    @Override
    AiStatus.StepKind stepKind() {
        return this.trip > 0 ? AiStatus.StepKind.TRIP : AiStatus.StepKind.NONE;
    }

    @Override
    int step() {
        return this.trip;
    }

    @Override
    int steps() {
        return this.trips;
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    @Nullable Long goal() {
        StorageScan.Found f = this.at;
        return f == null ? null : Pos.pack(f.pos().getX(), f.pos().getY(), f.pos().getZ());
    }

    @Override
    RouteView route() {
        return this.chest == null || this.at == null ? RouteView.NONE : StashJob.route(this.ai, this.chest.trip(), this.at.pos());
    }
}
