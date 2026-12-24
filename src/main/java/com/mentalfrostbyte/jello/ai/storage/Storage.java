package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The storage manager, for a screen and for chat: what the room holds ({@link #view}), what a sort would do
 * ({@link #preview}), and the few things a player can change. Everything is for the world and dimension the player is in.
 * Setters answer with what is wrong, or null when it is done. Client thread only.
 */
public final class Storage {
    private Storage() {
    }

    // ---- reading ----

    /** The room as last seen. Scans the loaded blocks: call it when a screen opens or a job ends, not every frame. */
    public static StorageView view() {
        StorageStore store = StorageStore.current();
        LocalPlayer player = Minecraft.getInstance().player;
        if (store == null || player == null) {
            return new StorageView(null, false, List.of(), List.of(), 0, 0, 0, List.of(), false, Set.of());
        }
        StorageRoom room = store.room(dimension(player.level()));
        List<StorageView.Container> containers = new ArrayList<>();
        Map<String, int[]> totals = new TreeMap<>();
        int free = 0;
        int slots = 0;
        int never = 0;
        if (room != null) {
            for (StorageScan.Found f : StorageScan.find(player.level(), room)) {
                ContainerCache.Entry e = known(f);
                Map<String, Integer> items = new TreeMap<>();
                if (e != null) {
                    e.items().forEach(s -> items.merge(KindBook.id(s), s.getCount(), Integer::sum));
                }
                int used = e == null ? 0 : e.items().size();
                int size = e == null ? f.size() : e.size();
                Set<String> rules = new LinkedHashSet<>();
                room.rules().forEach((what, pos) -> {
                    if (f.covers(pos)) {
                        rules.add(what);
                    }
                });
                containers.add(new StorageView.Container(f.pos(), f.otherHalf(), f.block(), f.labels(), rules, f.leftOut(), f.shut(), e != null, used,
                        size, Map.copyOf(items), e == null ? 0 : e.seenAt()));
                if (!f.usable()) {
                    continue;
                }
                if (e == null) {
                    never++;
                    continue;
                }
                free += size - used;
                slots += size;
                items.forEach((id, n) -> {
                    int[] t = totals.computeIfAbsent(id, i -> new int[2]);
                    t[0] += n;
                    t[1]++;
                });
            }
        }
        List<StorageView.Total> list = new ArrayList<>();
        totals.forEach((id, t) -> list.add(new StorageView.Total(id, t[0], t[1])));
        list.sort(Comparator.comparingInt(t -> -t.count()));
        List<StorageView.Keep> keep = new ArrayList<>();
        store.keep().forEach((id, n) -> keep.add(new StorageView.Keep(id, n, onPlayer(player, id), stored(player, id, null), room == null ? 0 : stored(player, id, room))));
        return new StorageView(room, room != null && StorageScan.loaded(player.level(), room), List.copyOf(containers), List.copyOf(list), free, slots,
                never, List.copyOf(keep), store.restockFirst(), store.switches());
    }

    /** What a sort would move, from what is known now. Nothing moves. */
    public static StoragePreview preview() {
        LocalPlayer player = Minecraft.getInstance().player;
        StorageRoom room = room();
        if (player == null || room == null) {
            return StoragePreview.none(noRoom());
        }
        KindBook book = new KindBook();
        List<StorageScan.Found> boxes = new ArrayList<>();
        List<double[]> look = new ArrayList<>();
        Map<BlockPos, Map<String, Integer>> holds = new HashMap<>();
        Map<BlockPos, Integer> sizes = new HashMap<>();
        int never = 0;
        for (StorageScan.Found f : StorageScan.find(player.level(), room)) {
            ContainerCache.Entry e = known(f);
            if (!f.usable()) {
                continue;
            }
            look.add(spot(f));
            if (e == null) {
                never++;
                continue;
            }
            boxes.add(f);
            holds.put(f.pos(), book.counts(e.items()));
            sizes.put(f.pos(), e.size());
        }
        if (boxes.isEmpty() && never == 0) {
            return StoragePreview.none(noContainers());
        }
        Map<String, Integer> carry = Leftover.now(player, book);
        StoragePlanner planner = new StoragePlanner(book.kinds());
        int bag = freeSlots(player) + planner.slots(carry);
        if (carry.isEmpty() && bag < StoragePlanner.LEAST_BAG) {
            return StoragePreview.none(bagFull());
        }
        List<StoragePlanner.Box> planned = RoomPlan.boxes(boxes, holds, sizes);
        Map<String, Integer> rules = RoomPlan.rules(room, boxes);
        StoragePlanner.Plan plan = planner.plan(planned, carry, rules, bag,
                player.getX(), player.getY(), player.getZ());
        List<StoragePreview.Move> moves = new ArrayList<>();
        int items = 0;
        for (StoragePlanner.Move m : StoragePlanner.moves(planned, carry, plan)) {
            moves.add(new StoragePreview.Move(KindBook.idOf(m.key()), m.count(), m.from() < 0 ? null : boxes.get(m.from()).pos(), boxes.get(m.to()).pos()));
            items += m.count();
        }
        Map<String, List<BlockPos>> homes = new TreeMap<>();
        plan.homes().forEach((what, to) -> homes.put(what, to.stream().map(b -> boxes.get(b).pos()).toList()));
        List<StoragePreview.Row> rows = new ArrayList<>();
        for (SortRows.Row r : SortRows.of(planner, planned, boxes.stream().map(StorageScan.Found::framed).toList(), rules, plan)) {
            StorageScan.Found f = boxes.get(r.box());
            rows.add(new StoragePreview.Row(f.pos(), f.block(), r.words(), r.reason(), r.of(), r.items(), r.in(), r.out()));
        }
        int stacks = plan.visits().stream().flatMap(v -> v.ops().stream()).mapToInt(op -> planner.slots(Map.of(op.key(), op.count()))).sum();
        int ticks = SortTime.ticks(player.getX(), player.getY(), player.getZ(), look, plan.visits().stream().map(v -> spot(boxes.get(v.box()))).toList(), stacks);
        return new StoragePreview(List.copyOf(moves), homes, items, plan.trips(), plan.visits().size(), never, null, List.copyOf(rows), ticks);
    }

    private static double[] spot(StorageScan.Found f) {
        return new double[]{f.pos().getX() + 0.5, f.pos().getY(), f.pos().getZ() + 0.5};
    }

    /** This dimension's room, or null. */
    public static @Nullable StorageRoom room() {
        StorageStore store = StorageStore.current();
        Level level = Minecraft.getInstance().level;
        return store == null || level == null ? null : store.room(dimension(level));
    }

    // ---- what a player can change ----

    /** The room is everything within {@code radius} blocks of the player. */
    public static @Nullable String setRoom(int radius) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return notInWorld();
        }
        BlockPos at = player.blockPosition();
        return setRoom(at.offset(-radius, -radius, -radius), at.offset(radius, radius, radius));
    }

    /** The room is the box between two corners. Rules and containers left out stay. */
    public static @Nullable String setRoom(BlockPos a, BlockPos b) {
        StorageStore store = StorageStore.current();
        Level level = Minecraft.getInstance().level;
        if (store == null || level == null) {
            return notInWorld();
        }
        StorageRoom old = store.room(dimension(level));
        String name = old != null ? old.name() : JelloText.t("ai.storage.name", "Storage");
        StorageRoom next = old != null ? old.moved(name, a, b) : StorageRoom.of(name, a, b);
        if (next.tooBig()) {
            return JelloText.t("ai.storage.tooBig", "That room is too big ({0} blocks across at most)", StorageRoom.MAX_ACROSS);
        }
        store.setRoom(dimension(level), next);
        return null;
    }

    public static @Nullable String rename(String name) {
        return change(r -> new StorageRoom(name.strip(), r.min(), r.max(), r.leftOut(), r.rules()));
    }

    /** Forgets the room, its rules and what was left out. Items stay where they are. */
    public static void forgetRoom() {
        StorageStore store = StorageStore.current();
        Level level = Minecraft.getInstance().level;
        if (store != null && level != null) {
            store.setRoom(dimension(level), null);
        }
    }

    /** Leaves the container at {@code pos} out of sorts and counts, or takes it back in. */
    public static @Nullable String leaveOut(BlockPos pos, boolean out) {
        BlockPos main = container(pos);
        if (main == null) {
            return notAContainer();
        }
        return change(r -> {
            StorageRoom next = r;
            for (BlockPos p : r.leftOut()) { // a double chest may have been left out by its other half, or while it was single
                next = main.equals(p) || main.equals(container(p)) ? next.leaveOut(p, false) : next;
            }
            return out ? next.leaveOut(main, true) : next;
        });
    }

    /** {@code what} (an item id, or a group of {@link StorageGroups}) goes in the container at {@code pos}; null: no rule. */
    public static @Nullable String setRule(String what, @Nullable BlockPos pos) {
        BlockPos main = pos == null ? null : container(pos);
        if (pos != null && main == null) {
            return notAContainer();
        }
        return change(r -> r.rule(what, main));
    }

    /** Keep {@code count} of an item on the player; 0 takes it off the list. */
    public static @Nullable String setKeep(String item, int count) {
        StorageStore store = StorageStore.current();
        if (store == null) {
            return notInWorld();
        }
        store.setKeep(item, count);
        return null;
    }

    /** Puts everything in the bag and the offhand on the list, as many as there are now. How many kinds that was. */
    public static int keepCarried() {
        StorageStore store = StorageStore.current();
        LocalPlayer player = Minecraft.getInstance().player;
        if (store == null || player == null) {
            return 0;
        }
        Map<String, Integer> now = new java.util.LinkedHashMap<>();
        for (int i = 0; i <= Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = i < Inventory.INVENTORY_SIZE ? player.getInventory().getItem(i) : player.getItemBySlot(EquipmentSlot.OFFHAND);
            if (!s.isEmpty()) {
                now.merge(KindBook.id(s), s.getCount(), Integer::sum);
            }
        }
        store.addKeep(now);
        return now.size();
    }

    /** How many containers a room of {@code radius} blocks around the player would have. Looks at the loaded blocks. */
    public static int containersAround(int radius) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        BlockPos at = player.blockPosition();
        return StorageScan.find(player.level(), StorageRoom.of("", at.offset(-radius, -radius, -radius), at.offset(radius, radius, radius))).size();
    }

    /** Mining, farming, building and goals fetch what is missing before they start (never in Jello Legit). Off by default. */
    public static @Nullable String setRestockFirst(boolean on) {
        return set(StorageSwitch.RESTOCK_FIRST, on);
    }

    /** Any of the switches. */
    public static @Nullable String set(StorageSwitch what, boolean on) {
        StorageStore store = StorageStore.current();
        if (store == null) {
            return notInWorld();
        }
        store.set(what, on);
        return null;
    }

    public static boolean is(StorageSwitch what) {
        StorageStore store = StorageStore.current();
        return store != null && store.is(what);
    }

    /** What the container at {@code pos} is for, in place of any rule it had: an item id or a group, null for no rule. */
    public static @Nullable String setPurpose(BlockPos pos, @Nullable String what) {
        BlockPos main = container(pos);
        if (main == null) {
            return notAContainer();
        }
        return change(r -> {
            StorageRoom next = r;
            for (Map.Entry<String, BlockPos> e : r.rules().entrySet()) {
                next = main.equals(e.getValue()) || main.equals(container(e.getValue())) ? next.rule(e.getKey(), null) : next;
            }
            return what == null ? next : next.rule(what, main);
        });
    }

    /** Starts the sort. */
    public static StartResult sort() {
        return JelloAi.get().start(new JobSpec.Sort(label()), Origin.PLAYER);
    }

    /** Opens the containers nobody has opened, only to see what is in them. Nothing moves. */
    public static StartResult look() {
        return JelloAi.get().start(new JobSpec.Sort(label(), true), Origin.PLAYER);
    }

    /** Fetches what is missing; {@code putAway} first puts the rest of the bag in the room (not tools, food, torches or blocks). */
    public static StartResult restock(boolean putAway) {
        return JelloAi.get().start(new JobSpec.Restock(List.of(), putAway), Origin.PLAYER);
    }

    // ---- shared with the jobs ----

    /** The room's name for a job, "Storage" without one. */
    public static String label() {
        StorageRoom room = room();
        return room != null ? room.name() : JelloText.t("ai.storage.name", "Storage");
    }

    public static String dimension(Level level) {
        return level.dimension().identifier().toString();
    }

    /** What was in it when it was last open, or null. */
    public static ContainerCache.@Nullable Entry known(StorageScan.Found f) {
        ContainerCache.Entry e = ContainerCache.at(f.pos());
        return e != null || f.otherHalf() == null ? e : ContainerCache.at(f.otherHalf());
    }

    /** How many of {@code item} the player carries, the offhand included. */
    public static int onPlayer(LocalPlayer player, String item) {
        int n = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack s = player.getInventory().getItem(i);
            n += !s.isEmpty() && KindBook.id(s).equals(item) ? s.getCount() : 0;
        }
        ItemStack off = player.getItemBySlot(EquipmentSlot.OFFHAND);
        return n + (!off.isEmpty() && KindBook.id(off).equals(item) ? off.getCount() : 0);
    }

    /** A remembered container a restock may use: storage, near enough, and not left out of the room. */
    public static boolean fetchable(LocalPlayer player, ContainerCache.Entry e) {
        if (!e.dimension().equals(player.level().dimension()) || e.size() < 27 || !e.pos().closerThan(player.blockPosition(), KnownStock.RANGE)) {
            return false;
        }
        StorageRoom room = room();
        return (!player.level().isLoaded(e.pos()) || StorageScan.storage(player.level().getBlockState(e.pos())))
                && (room == null || room.leftOut().stream().noneMatch(e::covers));
    }

    /** How many of {@code item} the known chests in reach hold; only those in {@code room}, when there is one. */
    public static int stored(LocalPlayer player, String item, @Nullable StorageRoom room) {
        int n = 0;
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if ((room == null || room.contains(e.pos())) && fetchable(player, e)) {
                for (ItemStack s : e.items()) {
                    n += KindBook.id(s).equals(item) ? s.getCount() : 0;
                }
            }
        }
        return n;
    }

    /** Empty slots of the bag. */
    public static int freeSlots(LocalPlayer player) {
        int n = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            n += player.getInventory().getItem(i).isEmpty() ? 1 : 0;
        }
        return n;
    }

    private static @Nullable String change(java.util.function.UnaryOperator<StorageRoom> to) {
        StorageStore store = StorageStore.current();
        Level level = Minecraft.getInstance().level;
        StorageRoom room = room();
        if (store == null || level == null) {
            return notInWorld();
        }
        if (room == null) {
            return noRoom();
        }
        store.setRoom(dimension(level), to.apply(room));
        return null;
    }

    private static @Nullable BlockPos container(BlockPos pos) {
        Level level = Minecraft.getInstance().level;
        return level != null && StorageScan.storage(level.getBlockState(pos)) ? StorageScan.main(level, pos) : null;
    }

    private static String notInWorld() {
        return JelloText.t("ai.end.notInWorld", "Not in a world");
    }

    private static String notAContainer() {
        return JelloText.t("ai.storage.lookAt", "Look at a chest, a barrel or a shulker box");
    }

    public static String noRoom() {
        return JelloText.t("ai.storage.noRoom", "Set your storage room first: stand in it and say .ai storage set 12");
    }

    public static String noContainers() {
        return JelloText.t("ai.storage.noContainers", "No chests, barrels or shulker boxes in your storage room");
    }

    public static String bagFull() {
        return JelloText.t("ai.storage.bagFull", "Your bag is too full to carry anything: free 2 slots");
    }
}
