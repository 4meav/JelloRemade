package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.storage.KindBook;
import com.mentalfrostbyte.jello.ai.storage.RoomPlan;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StoragePlanner;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageScan;
import com.mentalfrostbyte.jello.ai.storage.StorageStore;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Fetches what is missing of the things the player keeps on them, from chests that were opened before. Asked to, it
 * first puts the rest of the bag in the storage room: more than is kept of something, and what a job doesn't need
 * (tools, food, torches, building blocks and locked slots stay).
 */
final class RestockJob extends Job {
    private final JobSpec.Restock restock;
    private final Map<String, Integer> keep = new LinkedHashMap<>();
    /** Chests that were no use: gone, out of reach, or without what they had. */
    private final Set<BlockPos> skip = new HashSet<>();
    private boolean started;
    private boolean away;
    private boolean full;
    private int fetched;
    private int put;
    private @Nullable ChestTrip chest;
    private @Nullable ChestHands hands;
    private @Nullable BlockPos at;
    /** The only chests it takes from; null for every known one. */
    private final @Nullable StorageRoom only;

    RestockJob(JelloAiEngine ai, JobSpec.Restock restock) {
        super(ai, restock);
        this.restock = restock;
        this.away = restock.putAway();
        this.only = null;
    }

    /** A part of another job: only {@code keep}, and only from the storage room. The player's list stays as it is. */
    RestockJob(JelloAiEngine ai, Map<String, Integer> keep, StorageRoom only) {
        super(ai, new JobSpec.Restock(List.of(), false));
        this.restock = (JobSpec.Restock) this.spec;
        this.keep.putAll(keep);
        this.only = only;
        this.started = true;
    }

    /** Something is missing, and a chest that is known has some of it. */
    static boolean worthIt(LocalPlayer player, Map<String, Integer> keep) {
        for (Map.Entry<String, Integer> e : keep.entrySet()) {
            if (Storage.onPlayer(player, e.getKey()) < e.getValue() && source(player, Set.of(e.getKey()), Set.of(), null) != null) {
                return true;
            }
        }
        return false;
    }

    private static ContainerCache.@Nullable Entry source(LocalPlayer player, Set<String> ids, Set<BlockPos> skip, @Nullable StorageRoom only) {
        ContainerCache.Entry best = null;
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if (!skip.contains(e.pos()) && (only == null || only.contains(e.pos())) && Storage.fetchable(player, e) && e.items().stream().anyMatch(s -> ids.contains(Bag.id(s)))
                    && (best == null || e.pos().distSqr(player.blockPosition()) < best.pos().distSqr(player.blockPosition()))) {
                best = e;
            }
        }
        return best;
    }

    @Override
    Tick tick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return Tick.RUNNING;
        }
        if (!this.started) {
            this.started = true;
            StorageStore store = StorageStore.current();
            if (store == null) {
                return Tick.failed(JelloText.t("ai.end.notInWorld", "Not in a world"));
            }
            for (JobSpec.Restock.Keep k : this.restock.keep()) {
                store.setKeep(k.item(), k.count());
            }
            this.keep.putAll(store.keep());
            if (this.keep.isEmpty()) {
                return Tick.failed(noList());
            }
        }
        ChestTrip going = this.chest;
        if (going != null) {
            switch (going.tick()) {
                case DONE -> this.visited();
                case FAILED -> {
                    going.stop();
                    this.skip.add(java.util.Objects.requireNonNull(this.at));
                    this.count();
                    this.leave();
                }
                default -> {
                }
            }
            return Tick.RUNNING;
        }
        if (this.away) {
            if (this.putAway(player)) {
                return Tick.RUNNING;
            }
            this.away = false;
        }
        Map<String, Integer> missing = this.missing(player);
        ContainerCache.Entry from = missing.isEmpty() || this.full ? null : source(player, missing.keySet(), this.skip, this.only);
        if (from == null) {
            return this.finish(missing);
        }
        this.go(KnownChests.place(from), slots -> {
            List<ChestHands.Move> out = new ArrayList<>();
            this.missing(player).forEach((id, n) -> out.add(new ChestHands.Move(true, s -> Bag.id(s).equals(id), n)));
            return out;
        });
        return Tick.RUNNING;
    }

    static String noList() {
        return JelloText.t("ai.restock.noList", "Say what to keep on you first, such as .ai keep 64 torches");
    }

    private Map<String, Integer> missing(LocalPlayer player) {
        Map<String, Integer> out = new LinkedHashMap<>();
        this.keep.forEach((id, n) -> {
            int less = n - Storage.onPlayer(player, id);
            if (less > 0) {
                out.put(id, less);
            }
        });
        return out;
    }

    private void go(JobSpec.Place place, java.util.function.Function<List<ItemStack>, List<ChestHands.Move>> plan) {
        this.at = place.pos();
        this.hands = new ChestHands(plan);
        this.chest = ChestTrip.with(this.ai, place, this.hands);
    }

    private void visited() {
        ChestHands h = java.util.Objects.requireNonNull(this.hands);
        int moved = this.count();
        LocalPlayer player = Minecraft.getInstance().player;
        if (moved == 0 || !this.away) { // it gave what it had
            this.skip.add(java.util.Objects.requireNonNull(this.at));
        }
        if (!this.away && player != null && h.opened()) {
            Set<String> missing = this.missing(player).keySet();
            this.full = h.after().stream().anyMatch(s -> !s.isEmpty() && missing.contains(Bag.id(s)));
        }
        this.leave();
    }

    /** Items that changed sides in the chest that was open. */
    private int count() {
        ChestHands h = this.hands;
        if (h == null || !h.opened()) {
            return 0;
        }
        int before = h.before().stream().mapToInt(ItemStack::getCount).sum();
        int after = h.after().stream().mapToInt(ItemStack::getCount).sum();
        this.fetched += Math.max(0, before - after);
        this.put += Math.max(0, after - before);
        return Math.abs(before - after);
    }

    private void leave() {
        this.chest = null;
        this.hands = null;
        this.at = null;
    }

    private Tick finish(Map<String, Integer> missing) {
        List<String> said = new ArrayList<>();
        if (this.put > 0) {
            said.add(JelloText.t("ai.restock.put", "Put {0} items away.", this.put));
        }
        if (this.fetched > 0) {
            said.add(JelloText.t("ai.restock.fetched", "Fetched {0} items.", this.fetched));
        }
        String why = null;
        if (!missing.isEmpty()) {
            why = this.full ? JelloText.t("ai.restock.full", "Your bag is full. Still missing: {0}", SortJob.items(missing))
                    : JelloText.t("ai.restock.missing", "No chest you have opened has more of this: {0}", SortJob.items(missing));
            said.add(why);
        } else if (said.isEmpty()) {
            said.add(JelloText.t("ai.restock.all", "You have all of it on you."));
        }
        this.ai.say(String.join(" ", said));
        return why != null && this.fetched + this.put == 0 ? Tick.failed(why) : Tick.done(why);
    }

    // ---- putting the rest away ----

    /** Walks to the next container with a place for what isn't kept; false when there is nothing more to put away. */
    private boolean putAway(LocalPlayer player) {
        KindBook book = new KindBook();
        Map<String, Integer> rest = this.rest(player, book);
        if (rest.isEmpty()) {
            return false;
        }
        StorageRoom room = Storage.room();
        List<StorageScan.Found> boxes = new ArrayList<>();
        Map<BlockPos, Map<String, Integer>> holds = new HashMap<>();
        Map<BlockPos, Integer> sizes = new HashMap<>();
        if (room != null) {
            for (StorageScan.Found f : StorageScan.find(player.level(), room)) {
                ContainerCache.Entry e = Storage.known(f);
                if (f.usable() && e != null && !this.skip.contains(f.pos())) {
                    boxes.add(f);
                    holds.put(f.pos(), book.counts(e.items()));
                    sizes.put(f.pos(), e.size());
                }
            }
        }
        if (boxes.isEmpty()) {
            // No room set, or nothing in it was ever opened: the stash or the nearest chest with a slot free.
            JobSpec.Place place = KnownChests.withRoom(player, this.skip::contains);
            if (place == null) {
                return false;
            }
            this.go(place, slots -> this.moves(rest, book));
            return true;
        }
        StoragePlanner planner = new StoragePlanner(book.kinds());
        StoragePlanner.Plan plan = planner.putAway(RoomPlan.boxes(boxes, holds, sizes), rest, room == null ? Map.of() : RoomPlan.rules(room, boxes),
                Storage.freeSlots(player) + planner.slots(rest), player.getX(), player.getY(), player.getZ());
        if (plan.visits().isEmpty()) {
            return false;
        }
        StoragePlanner.Visit visit = plan.visits().getFirst();
        StorageScan.Found to = boxes.get(visit.box());
        Map<String, Integer> here = new TreeMap<>();
        visit.ops().forEach(op -> here.merge(op.key(), op.count(), Integer::sum));
        this.go(new JobSpec.Place(to.block(), to.pos(), java.util.Objects.requireNonNull(this.ai.dimension())), slots -> this.moves(here, book));
        return true;
    }

    private List<ChestHands.Move> moves(Map<String, Integer> what, KindBook book) {
        List<ChestHands.Move> out = new ArrayList<>();
        what.forEach((key, n) -> out.add(new ChestHands.Move(false, s -> book.key(s).equals(key), n)));
        return out;
    }

    /** What may go: by kind, out of slots that aren't locked. */
    private Map<String, Integer> rest(LocalPlayer player, KindBook book) {
        LockSlots locks = LockSlots.active();
        Map<String, Integer> over = new HashMap<>();
        this.keep.forEach((id, n) -> over.put(id, Math.max(0, Storage.onPlayer(player, id) - n)));
        Map<String, Integer> out = new TreeMap<>();
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.isEmpty() || locks != null && locks.isLocked(i)) {
                continue;
            }
            String id = Bag.id(s);
            int n = this.keep.containsKey(id) ? Math.min(s.getCount(), over.get(id)) : Bag.keeps(s) ? 0 : s.getCount();
            if (n > 0) {
                out.merge(book.key(s), n, Integer::sum);
                over.computeIfPresent(id, (k, left) -> left - n);
            }
        }
        return out;
    }

    // ---- the rest of a job ----

    @Override
    void end() {
        super.end();
        if (this.chest != null) {
            this.chest.stop();
            this.leave();
        }
    }

    @Override
    @Nullable Trip trip() {
        return this.chest == null ? null : this.chest.trip();
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    @Nullable Long goal() {
        return this.at == null ? null : Pos.pack(this.at.getX(), this.at.getY(), this.at.getZ());
    }

    @Override
    RouteView route() {
        return this.chest == null || this.at == null ? RouteView.NONE : StashJob.route(this.ai, this.chest.trip(), this.at);
    }
}
