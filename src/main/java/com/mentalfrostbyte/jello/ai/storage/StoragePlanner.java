package com.mentalfrostbyte.jello.ai.storage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Decides which container each kind of item belongs in, and the way round the room that gets it there. Plain numbers and
 * names, no game: a kind is what stacks together, a box is a container with a number of slots.
 *
 * <p>Where a kind goes, first match wins: a frame or sign on a box that names the item, a rule for the item, a frame or
 * sign that names its group, a rule for the group, a box that mostly holds the group already, an empty or loosely used
 * box, and last a shared one. The amounts are always such that they fit: what a box can't take stays where it is.
 *
 * <p>The way round ({@link Plan#visits}) opens one box after the other; each {@link Op} is done in its order. It never
 * uses more than the bag's slots, and what it takes out it puts back in: nothing is dropped, nothing is left over unless
 * {@link Plan#left} says so.
 */
public final class StoragePlanner {
    /**
     * @param key    what stacks together
     * @param id     its item id
     * @param group  one of {@link StorageGroups#ALL}
     * @param max    a full stack
     * @param noBox  can't go into a shulker box
     */
    public record Kind(String key, String id, String group, int max, boolean noBox) {
        public Kind {
            max = Math.max(1, max);
        }

        int slots(int count) {
            return (count + this.max - 1) / this.max;
        }
    }

    /**
     * @param slots  all its slots less those that can't be used
     * @param labels item ids and groups its frame or sign names
     * @param holds  how many of each kind (by key)
     */
    public record Box(int slots, boolean shulker, Set<String> labels, Map<String, Integer> holds, double x, double y, double z) {
        Box with(Map<String, Integer> next) {
            return new Box(this.slots, this.shulker, this.labels, next, this.x, this.y, this.z);
        }
    }

    /** Take {@code count} of a kind out of the box that is open, or put them in. */
    public record Op(boolean take, String key, int count) {
    }

    /** @param trip which load of the bag this belongs to, from 1 */
    public record Visit(int box, List<Op> ops, int trip) {
    }

    /** What goes where: {@code from} is -1 for what is in the bag already. */
    public record Move(String key, int from, int to, int count) {
    }

    /**
     * @param homes  the boxes for an item id or a group
     * @param target how many of each kind every box has in the end
     * @param left   what no box has room for: it stays in the bag
     * @param trips  how often the bag is filled
     */
    public record Plan(Map<String, List<Integer>> homes, List<Map<String, Integer>> target, List<Visit> visits,
                       Map<String, Integer> left, int trips) {
    }

    /** Slots of the bag a sort needs: one to carry in, one to swap with. */
    public static final int LEAST_BAG = 2;
    private static final int SETTLE = 6;

    private final Map<String, Kind> kinds = new HashMap<>();

    public StoragePlanner(Collection<Kind> kinds) {
        for (Kind k : kinds) {
            this.kinds.put(k.key(), k);
        }
    }

    // =================================================================================================================
    // Plans
    // =================================================================================================================

    /**
     * The whole plan.
     *
     * @param carry what the bag holds for the room
     * @param rules the player's rules: item id or group to box
     * @param bag   slots of the bag it may use, those {@code carry} fills included
     */
    public Plan plan(List<Box> boxes, Map<String, Integer> carry, Map<String, Integer> rules, int bag, double x, double y, double z) {
        List<Map<String, Integer>> left = new ArrayList<>();
        Map<String, List<Integer>> homes = this.assign(boxes, carry, rules);
        List<Map<String, Integer>> target = this.allocate(homes, boxes, carry, false);
        // What it decides must be what it would decide again in the sorted room, or every sort would move things.
        for (int i = 0; i < SETTLE; i++) {
            List<Box> sorted = with(boxes, target);
            Map<String, List<Integer>> again = this.assign(sorted, Map.of(), rules);
            List<Map<String, Integer>> next = this.allocate(again, sorted, Map.of(), false);
            homes = again;
            boolean same = next.equals(target);
            target = next;
            if (same) {
                break;
            }
        }
        return this.route(homes, target, boxes, carry, bag, x, y, z);
    }

    /** The rest of a plan from how things are now, everything keeping its home. */
    public Plan again(Map<String, List<Integer>> homes, List<Box> boxes, Map<String, Integer> carry, int bag, double x, double y, double z) {
        return this.route(homes, this.allocate(homes, boxes, carry, false), boxes, carry, bag, x, y, z);
    }

    /** Only puts away what the bag holds; what is in the boxes stays. */
    public Plan putAway(List<Box> boxes, Map<String, Integer> carry, Map<String, Integer> rules, int bag, double x, double y, double z) {
        Map<String, List<Integer>> homes = this.assign(boxes, carry, rules);
        return this.route(homes, this.allocate(homes, boxes, carry, true), boxes, carry, bag, x, y, z);
    }

    /** A plan as what goes from where to where. */
    public static List<Move> moves(List<Box> boxes, Map<String, Integer> carry, Plan plan) {
        List<Move> out = new ArrayList<>();
        Set<String> keys = new java.util.TreeSet<>(carry.keySet());
        boxes.forEach(b -> keys.addAll(b.holds().keySet()));
        for (String key : keys) {
            int[] over = new int[boxes.size() + 1];
            over[boxes.size()] = carry.getOrDefault(key, 0);
            for (int b = 0; b < boxes.size(); b++) {
                over[b] = boxes.get(b).holds().getOrDefault(key, 0) - plan.target().get(b).getOrDefault(key, 0);
            }
            for (int to = 0; to < boxes.size(); to++) {
                for (int from = 0; from <= boxes.size() && over[to] < 0; from++) {
                    int n = Math.min(over[from], -over[to]);
                    if (n > 0) {
                        out.add(new Move(key, from == boxes.size() ? -1 : from, to, n));
                        over[from] -= n;
                        over[to] += n;
                    }
                }
            }
        }
        return out;
    }

    private static List<Box> with(List<Box> boxes, List<Map<String, Integer>> holds) {
        List<Box> out = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            out.add(boxes.get(i).with(holds.get(i)));
        }
        return out;
    }

    // =================================================================================================================
    // Homes
    // =================================================================================================================

    /** The boxes each item id or group belongs in. */
    Map<String, List<Integer>> assign(List<Box> boxes, Map<String, Integer> carry, Map<String, Integer> rules) {
        Map<String, Integer> totals = new TreeMap<>(carry);
        boxes.forEach(b -> b.holds().forEach((k, n) -> totals.merge(k, n, Integer::sum)));
        Map<String, Integer> need = new TreeMap<>(); // slots by item id
        Map<String, String> groupOf = new HashMap<>();
        Set<String> noBoxGroups = new HashSet<>();
        totals.forEach((key, n) -> {
            Kind k = this.kinds.get(key);
            need.merge(k.id(), k.slots(n), Integer::sum);
            groupOf.put(k.id(), k.group());
            if (k.noBox()) {
                noBoxGroups.add(k.group());
            }
        });

        Map<String, List<Integer>> homes = new HashMap<>();
        boolean[] taken = new boolean[boxes.size()];
        int[] room = new int[boxes.size()];
        for (int b = 0; b < boxes.size(); b++) {
            room[b] = boxes.get(b).slots();
            for (String label : boxes.get(b).labels()) {
                homes.computeIfAbsent(label, w -> new ArrayList<>()).add(b);
                taken[b] = true;
            }
        }
        rules.forEach((word, b) -> {
            if (!homes.containsKey(word)) {
                homes.put(word, new ArrayList<>(List.of(b)));
                taken[b] = true;
            }
        });

        Map<String, Integer> groups = new TreeMap<>(); // slots a group's items need that have no home of their own
        need.forEach((id, n) -> {
            List<Integer> own = homes.get(id);
            if (own == null) {
                groups.merge(groupOf.get(id), n, Integer::sum);
            } else {
                reserve(room, own, n);
            }
        });
        for (String g : groups.keySet()) {
            if (homes.containsKey(g)) {
                groups.put(g, reserve(room, homes.get(g), groups.get(g)));
            }
        }

        // What a box mostly holds. The group that has the most in one box chooses first.
        List<String> order = new ArrayList<>(groups.keySet());
        Map<String, int[]> held = new HashMap<>();
        for (String g : order) {
            held.put(g, this.held(boxes, g));
        }
        order.sort(Comparator.comparingInt((String g) -> -Arrays.stream(held.get(g)).max().orElse(0)).thenComparing(g -> -groups.get(g)).thenComparing(g -> g));
        int[] used = new int[boxes.size()];
        for (int b = 0; b < used.length; b++) {
            used[b] = this.slots(boxes.get(b).holds());
        }
        for (String g : order) {
            int[] h = held.get(g);
            List<Integer> mostly = new ArrayList<>();
            for (int b = 0; b < used.length; b++) {
                if (!taken[b] && h[b] > 0 && h[b] * 2 >= used[b]) {
                    mostly.add(b);
                }
            }
            mostly.sort(Comparator.comparingInt((Integer b) -> -h[b]).thenComparing(b -> b));
            for (int b : mostly) {
                if (groups.get(g) > 0 && !(boxes.get(b).shulker() && noBoxGroups.contains(g))) {
                    this.claim(homes, groups, room, taken, g, b);
                }
            }
        }
        // Boxes nobody has: one for each group without a home, then more for those that need them.
        List<String> bySize = new ArrayList<>(groups.keySet());
        bySize.sort(Comparator.comparingInt((String g) -> -groups.get(g)).thenComparing(g -> g));
        for (boolean more : new boolean[]{false, true}) {
            for (String g : bySize) {
                while (groups.get(g) > 0 && (more || !homes.containsKey(g))) {
                    int best = -1;
                    for (int b = 0; b < used.length; b++) {
                        if (taken[b] || boxes.get(b).shulker() && noBoxGroups.contains(g)) {
                            continue;
                        }
                        int[] h = held.get(g);
                        if (best < 0 || h[b] > h[best] || h[b] == h[best] && used[b] < used[best]) {
                            best = b;
                        }
                    }
                    if (best < 0) {
                        break;
                    }
                    this.claim(homes, groups, room, taken, g, best);
                }
            }
        }
        // None left: it shares the one with the most room, not a box with a label of its own if that can be.
        for (String g : bySize) {
            if (homes.containsKey(g)) {
                continue;
            }
            int best = -1;
            long bestScore = Long.MIN_VALUE;
            for (int b = 0; b < used.length; b++) {
                Box box = boxes.get(b);
                boolean open = box.labels().isEmpty() || box.labels().contains(StorageGroups.MISC);
                long score = (open ? 1_000_000L : 0) + (box.labels().contains(StorageGroups.MISC) ? 500_000L : 0)
                        - (box.shulker() && noBoxGroups.contains(g) ? 2_000_000L : 0) + Math.min(room[b], groups.get(g)) * 1000L
                        + held.get(g)[b] * 100L + room[b];
                if (score > bestScore) {
                    best = b;
                    bestScore = score;
                }
            }
            if (best >= 0) {
                this.claim(homes, groups, room, taken, g, best);
            }
        }
        return homes;
    }

    private void claim(Map<String, List<Integer>> homes, Map<String, Integer> groups, int[] room, boolean[] taken, String group, int box) {
        homes.computeIfAbsent(group, w -> new ArrayList<>()).add(box);
        taken[box] = true;
        groups.put(group, reserve(room, List.of(box), groups.get(group)));
    }

    /** Takes {@code need} slots out of {@code room}; what is left over. */
    private static int reserve(int[] room, List<Integer> boxes, int need) {
        for (int b : boxes) {
            int n = Math.min(room[b], need);
            room[b] -= n;
            need -= n;
        }
        return need;
    }

    private int[] held(List<Box> boxes, String group) {
        int[] out = new int[boxes.size()];
        for (int b = 0; b < out.length; b++) {
            for (Map.Entry<String, Integer> e : boxes.get(b).holds().entrySet()) {
                Kind k = this.kinds.get(e.getKey());
                out[b] += k.group().equals(group) ? k.slots(e.getValue()) : 0;
            }
        }
        return out;
    }

    /** Slots these fill once stacked up. */
    public int slots(Map<String, Integer> counts) {
        int n = 0;
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            n += this.kinds.get(e.getKey()).slots(e.getValue());
        }
        return n;
    }

    // =================================================================================================================
    // Amounts
    // =================================================================================================================

    /** How many of each kind every box gets. {@code stay}: what is in the boxes is not moved. */
    List<Map<String, Integer>> allocate(Map<String, List<Integer>> homes, List<Box> boxes, Map<String, Integer> carry, boolean stay) {
        int n = boxes.size();
        List<Map<String, Integer>> target = new ArrayList<>();
        int[] spare = new int[n];
        Map<String, Map<String, Integer>> rest = new TreeMap<>(); // by item id, then kind: still to be given a place
        for (int b = 0; b < n; b++) {
            target.add(new TreeMap<>());
            spare[b] = boxes.get(b).slots();
            for (Map.Entry<String, Integer> e : boxes.get(b).holds().entrySet()) {
                if (stay) {
                    target.get(b).put(e.getKey(), e.getValue());
                    spare[b] -= this.kinds.get(e.getKey()).slots(e.getValue());
                } else {
                    this.add(rest, e.getKey(), e.getValue());
                }
            }
        }
        carry.forEach((key, count) -> this.add(rest, key, count));

        List<String> ids = new ArrayList<>(rest.keySet());
        Map<String, Integer> size = new HashMap<>();
        ids.forEach(id -> size.put(id, this.slots(rest.get(id))));
        ids.sort(Comparator.comparing((String id) -> !homes.containsKey(id)).thenComparing(id -> -size.get(id)).thenComparing(id -> id));
        // What can't go into a shulker box first, all of it: it has the fewest places, and so everything always fits.
        for (boolean noBox : new boolean[]{true, false}) {
            for (boolean anywhere : new boolean[]{false, true}) {
                for (String id : ids) {
                    Map<String, Integer> keys = rest.get(id);
                    if (this.noBox(keys) != noBox) {
                        continue;
                    }
                    if (anywhere) {
                        this.place(keys, id, all(n), boxes, target, spare);
                    } else {
                        this.place(keys, id, homes.getOrDefault(id, List.of()), boxes, target, spare);
                        this.place(keys, id, homes.getOrDefault(this.group(keys, id), List.of()), boxes, target, spare);
                    }
                }
            }
        }
        target.forEach(t -> t.values().removeIf(v -> v == 0));
        return target;
    }

    private void add(Map<String, Map<String, Integer>> rest, String key, int count) {
        if (count > 0) {
            rest.computeIfAbsent(this.kinds.get(key).id(), id -> new TreeMap<>()).merge(key, count, Integer::sum);
        }
    }

    private boolean noBox(Map<String, Integer> keys) {
        return keys.keySet().stream().anyMatch(k -> this.kinds.get(k).noBox());
    }

    private String group(Map<String, Integer> keys, String id) {
        return keys.isEmpty() ? "" : this.kinds.get(keys.keySet().iterator().next()).group();
    }

    private static List<Integer> all(int n) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(i);
        }
        return out;
    }

    /** Gives {@code keys} (one item) places in {@code among}: one box that takes it all when there is one, best where most of it is. */
    private void place(Map<String, Integer> keys, String id, List<Integer> among, List<Box> boxes, List<Map<String, Integer>> target, int[] spare) {
        while (!keys.isEmpty()) {
            int need = this.slots(keys);
            boolean noBox = this.noBox(keys);
            int best = -1;
            int bestHeld = 0;
            boolean bestFits = false;
            for (int b : among) {
                if (this.takes(keys, target.get(b), spare[b]) == 0 || noBox && boxes.get(b).shulker()) {
                    continue;
                }
                int held = 0;
                for (Map.Entry<String, Integer> e : boxes.get(b).holds().entrySet()) {
                    held += this.kinds.get(e.getKey()).id().equals(id) ? e.getValue() : 0;
                }
                boolean fits = spare[b] >= need;
                if (best < 0 || fits && !bestFits || fits == bestFits && (held > bestHeld || held == bestHeld && !fits && spare[b] > spare[best])) {
                    best = b;
                    bestHeld = held;
                    bestFits = fits;
                }
            }
            if (best < 0) {
                return;
            }
            for (String key : List.copyOf(keys.keySet())) {
                Kind k = this.kinds.get(key);
                int has = target.get(best).getOrDefault(key, 0);
                int count = Math.min(keys.get(key), k.slots(has) * k.max() - has + spare[best] * k.max());
                if (count <= 0) {
                    continue;
                }
                target.get(best).put(key, has + count);
                spare[best] -= k.slots(has + count) - k.slots(has);
                if (keys.merge(key, -count, Integer::sum) == 0) {
                    keys.remove(key);
                }
            }
        }
    }

    /** How many of {@code keys} go on top of {@code in} with {@code spare} slots free. */
    private int takes(Map<String, Integer> keys, Map<String, Integer> in, int spare) {
        int out = 0;
        for (Map.Entry<String, Integer> e : keys.entrySet()) {
            Kind k = this.kinds.get(e.getKey());
            int has = in.getOrDefault(e.getKey(), 0);
            out += Math.min(e.getValue(), k.slots(has) * k.max() - has + spare * k.max());
        }
        return out;
    }

    // =================================================================================================================
    // The way round
    // =================================================================================================================

    private Plan route(Map<String, List<Integer>> homes, List<Map<String, Integer>> target, List<Box> boxes, Map<String, Integer> carry,
                       int bag, double x, double y, double z) {
        Walk walk = new Walk(target, boxes, carry, bag);
        List<Visit> visits = new ArrayList<>();
        int filled = 0;
        int load = Math.max(1, bag - 1);
        int carried = this.slots(carry);
        while (true) {
            List<Integer> order = walk.best(x, y, z);
            List<Op> ops = List.of();
            int at = -1;
            for (int b : order) {
                ops = walk.visit(b);
                if (!ops.isEmpty()) {
                    at = b;
                    break;
                }
            }
            if (at < 0) {
                break;
            }
            for (Op op : ops) {
                filled += op.take() ? this.kinds.get(op.key()).slots(op.count()) : 0;
            }
            visits.add(new Visit(at, merged(ops), Math.max(1, (carried + filled + load - 1) / load)));
            Box box = boxes.get(at);
            x = box.x();
            y = box.y();
            z = box.z();
        }
        return new Plan(homes, target, List.copyOf(visits), walk.left(), visits.isEmpty() ? 0 : visits.getLast().trip());
    }

    /** The same kind twice in a row is one. */
    private static List<Op> merged(List<Op> ops) {
        List<Op> out = new ArrayList<>();
        for (Op op : ops) {
            Op last = out.isEmpty() ? null : out.getLast();
            if (last != null && last.take() == op.take() && last.key().equals(op.key())) {
                out.set(out.size() - 1, new Op(op.take(), op.key(), last.count() + op.count()));
            } else {
                out.add(op);
            }
        }
        return List.copyOf(out);
    }

    /** The room and the bag as the way round goes on. */
    private final class Walk {
        private final Kind[] kind;
        private final List<Box> boxes;
        /** By box: the kinds whose count there changes, with what is there and what should be. */
        private final int[][] keys;
        private final int[][] has;
        private final int[][] want;
        private final int[] free;
        private final int[] carry;
        /** What the boxes still miss of each kind, all together. */
        private final int[] missing;
        private final int bag;
        private int bagUsed;

        Walk(List<Map<String, Integer>> target, List<Box> boxes, Map<String, Integer> carry, int bag) {
            Map<String, Integer> index = new LinkedHashMap<>();
            for (String key : new java.util.TreeSet<>(carry.keySet())) {
                index.putIfAbsent(key, index.size());
            }
            int n = boxes.size();
            for (int b = 0; b < n; b++) {
                for (String key : new java.util.TreeSet<>(boxes.get(b).holds().keySet())) {
                    index.putIfAbsent(key, index.size());
                }
            }
            this.kind = index.keySet().stream().map(StoragePlanner.this.kinds::get).toArray(Kind[]::new);
            this.boxes = boxes;
            this.bag = bag;
            this.carry = new int[this.kind.length];
            this.missing = new int[this.kind.length];
            carry.forEach((key, count) -> this.carry[index.get(key)] = count);
            this.bagUsed = StoragePlanner.this.slots(carry);
            this.keys = new int[n][];
            this.has = new int[n][];
            this.want = new int[n][];
            this.free = new int[n];
            for (int b = 0; b < n; b++) {
                Map<String, Integer> holds = boxes.get(b).holds();
                Map<String, Integer> to = target.get(b);
                this.free[b] = boxes.get(b).slots() - StoragePlanner.this.slots(holds);
                Set<String> all = new java.util.TreeSet<>(holds.keySet());
                all.addAll(to.keySet());
                all.removeIf(key -> holds.getOrDefault(key, 0).equals(to.getOrDefault(key, 0)));
                this.keys[b] = all.stream().mapToInt(index::get).toArray();
                this.has[b] = all.stream().mapToInt(key -> holds.getOrDefault(key, 0)).toArray();
                this.want[b] = all.stream().mapToInt(key -> to.getOrDefault(key, 0)).toArray();
                for (int i = 0; i < this.keys[b].length; i++) {
                    this.missing[this.keys[b][i]] += Math.max(0, this.want[b][i] - this.has[b][i]);
                }
            }
        }

        Map<String, Integer> left() {
            Map<String, Integer> out = new TreeMap<>();
            for (int k = 0; k < this.carry.length; k++) {
                if (this.carry[k] > 0) {
                    out.put(this.kind[k].key(), this.carry[k]);
                }
            }
            return out;
        }

        /** The boxes worth opening next, the best first. */
        List<Integer> best(double x, double y, double z) {
            Map<Integer, Double> score = new HashMap<>();
            for (int b = 0; b < this.keys.length; b++) {
                int puts = 0;
                int takes = 0;
                boolean finishes = true;
                for (int i = 0; i < this.keys[b].length; i++) {
                    int k = this.keys[b][i];
                    int d = this.want[b][i] - this.has[b][i];
                    if (d > 0) {
                        puts += this.kind[k].slots(Math.min(d, this.carry[k]));
                        finishes &= this.carry[k] >= d;
                    } else if (d < 0) {
                        takes += this.kind[k].slots(this.wanted(k, -d));
                    }
                }
                int room = Math.max(0, this.bag - this.bagUsed - 1 + puts);
                finishes &= takes <= room;
                takes = Math.min(takes, room);
                if (puts + takes > 0 || !finishes) {
                    Box box = this.boxes.get(b);
                    double dx = box.x() - x;
                    double dy = box.y() - y;
                    double dz = box.z() - z;
                    score.put(b, puts + takes + (finishes ? 10 : 0) - Math.sqrt(dx * dx + dy * dy + dz * dz) / 8);
                }
            }
            List<Integer> out = new ArrayList<>(score.keySet());
            out.sort(Comparator.comparingDouble((Integer b) -> -score.get(b)).thenComparing(b -> b));
            return out;
        }

        /** Of {@code over} too many here, how many another box still waits for. */
        private int wanted(int k, int over) {
            return Math.max(0, Math.min(over, this.missing[k] - this.carry[k]));
        }

        /** What is done with box {@code b} open, and does it. */
        List<Op> visit(int b) {
            List<Op> ops = new ArrayList<>();
            boolean going = true;
            while (going) {
                going = false;
                boolean blocked = false;
                for (int i = 0; i < this.keys[b].length; i++) {
                    int k = this.keys[b][i];
                    int give = Math.min(this.carry[k], this.want[b][i] - this.has[b][i]);
                    if (give <= 0) {
                        continue;
                    }
                    Kind kd = this.kind[k];
                    int fits = kd.slots(this.has[b][i]) * kd.max() - this.has[b][i] + this.free[b] * kd.max();
                    int n = Math.min(give, fits);
                    if (n > 0) {
                        this.move(b, i, n);
                        ops.add(new Op(false, kd.key(), n));
                        going = true;
                    }
                    blocked |= n < give;
                }
                if (blocked) {
                    going |= this.swapOut(b, ops);
                    continue;
                }
                for (int i : this.takeOrder(b)) {
                    int k = this.keys[b][i];
                    Kind kd = this.kind[k];
                    int slots = Math.max(0, this.bag - this.bagUsed - 1);
                    int fits = kd.slots(this.carry[k]) * kd.max() - this.carry[k] + slots * kd.max();
                    int n = Math.min(this.wanted(k, this.has[b][i] - this.want[b][i]), fits);
                    if (n > 0) {
                        this.move(b, i, -n);
                        ops.add(new Op(true, kd.key(), n));
                        going = true;
                    }
                }
            }
            return ops;
        }

        /** The box is full and more should go in: takes out one stack that has to leave anyway, with the bag's spare slot. */
        private boolean swapOut(int b, List<Op> ops) {
            for (int i = 0; i < this.keys[b].length; i++) {
                int k = this.keys[b][i];
                Kind kd = this.kind[k];
                int n = (this.has[b][i] - 1) % kd.max() + 1;
                int fits = kd.slots(this.carry[k]) * kd.max() - this.carry[k] + Math.max(0, this.bag - this.bagUsed) * kd.max();
                if (this.has[b][i] > 0 && n <= fits && this.wanted(k, this.has[b][i] - this.want[b][i]) >= n) {
                    this.move(b, i, -n);
                    ops.add(new Op(true, kd.key(), n));
                    return true;
                }
            }
            return false;
        }

        /** What goes to a box something is carried to already first, then the most. */
        private List<Integer> takeOrder(int b) {
            Set<Integer> going = new HashSet<>();
            for (int o = 0; o < this.keys.length; o++) {
                for (int i = 0; i < this.keys[o].length; i++) {
                    if (this.carry[this.keys[o][i]] > 0 && this.want[o][i] > this.has[o][i]) {
                        going.add(o);
                    }
                }
            }
            Map<Integer, Integer> rank = new HashMap<>();
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < this.keys[b].length; i++) {
                int over = this.has[b][i] - this.want[b][i];
                if (over <= 0) {
                    continue;
                }
                int k = this.keys[b][i];
                boolean along = false;
                for (int o : going) {
                    for (int j = 0; j < this.keys[o].length && !along; j++) {
                        along = this.keys[o][j] == k && this.want[o][j] > this.has[o][j];
                    }
                }
                rank.put(i, (along ? 100_000 : 0) + this.kind[k].slots(over));
                out.add(i);
            }
            out.sort(Comparator.comparingInt((Integer i) -> -rank.get(i)).thenComparing(i -> i));
            return out;
        }

        /** {@code n} into the box from the bag; negative: out of it. */
        private void move(int b, int i, int n) {
            int k = this.keys[b][i];
            Kind kd = this.kind[k];
            int before = this.has[b][i];
            this.missing[k] -= Math.max(0, this.want[b][i] - before) - Math.max(0, this.want[b][i] - before - n);
            this.has[b][i] = before + n;
            this.free[b] -= kd.slots(before + n) - kd.slots(before);
            this.bagUsed += kd.slots(this.carry[k] - n) - kd.slots(this.carry[k]);
            this.carry[k] -= n;
        }
    }
}
