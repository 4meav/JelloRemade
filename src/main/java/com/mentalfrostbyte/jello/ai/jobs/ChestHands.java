package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Moves exact amounts while a container is open: looks at what is in it, asks what to do, does it one stack a tick, waits
 * for the server to have its say and looks again. A stack is only ever on the cursor within one tick, so nothing falls
 * out when the container closes, and nothing is ever dropped. What doesn't fit stays where it is.
 */
final class ChestHands {
    /** Take {@code count} of what {@code of} matches out of the container, or put them in. */
    record Move(boolean take, Predicate<ItemStack> of, int count) {
    }

    /** Ticks to wait for the contents after the container opened. */
    private static final int FILL_TICKS = 60;
    private static final int MOST_SETTLE = 40;
    private static final int HELD_TICKS = 100;
    /** One click or swap for every slot of a double chest, twice over: more is a server that puts things back. */
    private static final int MOST_TIDY = 108;

    /** Asked once the contents are there, with a copy of each slot. */
    private final Function<List<ItemStack>, List<Move>> plan;
    private @Nullable List<Move> moves;
    private int at;
    /** What the container holds of the current move's items once it is done; -1 before it began. */
    private int goal = -1;
    private int waited;
    private int settle = -1;
    private int held;
    /** The order to leave the container in, or null: as it comes. */
    private java.util.@Nullable Comparator<ItemStack> order;
    private int tidied;
    private List<ItemStack> before = List.of();
    private List<ItemStack> after = List.of();
    private List<ItemStack> bagBefore = List.of();
    private List<ItemStack> bagAfter = List.of();

    ChestHands(Function<List<ItemStack>, List<Move>> plan) {
        this.plan = plan;
    }

    /** Once all is moved: full stacks in the container, in this order. */
    ChestHands tidy(java.util.Comparator<ItemStack> order) {
        this.order = order;
        return this;
    }

    /** True when all is done and the container can close; {@link #opened} is false when its contents never came. */
    boolean tick(LocalPlayer player, AbstractContainerMenu menu) {
        if (menu.getStateId() == 0) {
            return ++this.waited > FILL_TICKS; // it is open, but what is in it is still on the way
        }
        boolean done = this.work(player, menu);
        this.look(player, menu);
        return done;
    }

    private boolean work(LocalPlayer player, AbstractContainerMenu menu) {
        if (this.moves == null) {
            this.before = contents(player, menu);
            this.bagBefore = bag(player);
            this.moves = this.plan.apply(this.before);
        }
        if (!menu.getCarried().isEmpty() && ++this.held < HELD_TICKS) {
            return false; // the player has something on the cursor
        }
        while (this.at < this.moves.size() && menu.getCarried().isEmpty()) {
            Move move = this.moves.get(this.at);
            int now = count(player, menu, move, false);
            if (this.goal < 0) {
                this.goal = Math.max(0, move.take ? now - move.count : now + move.count);
            }
            int left = move.take ? now - this.goal : this.goal - now;
            if (left > 0 && this.step(player, menu, move, left)) {
                return false;
            }
            this.at++;
            this.goal = -1;
        }
        if (this.order != null && this.tidied < MOST_TIDY && menu.getCarried().isEmpty() && this.settle < 0) {
            if (tidy(player, menu, false, null) || this.swap(player, menu, this.order)) {
                this.tidied++;
                return false;
            }
            this.order = null;
        }
        if (this.settle < 0) {
            this.settle = this.moves.isEmpty() && this.tidied == 0 ? 0 : settleTicks(player);
        }
        return this.settle-- <= 0;
    }

    /** What is in it and in the bag now. */
    void look(LocalPlayer player, AbstractContainerMenu menu) {
        if (menu.getStateId() == 0) {
            return;
        }
        this.after = contents(player, menu);
        this.bagAfter = bag(player);
    }

    /** The player closed it halfway; it is opened again and goes on where it was. */
    void closed() {
        this.waited = 0;
        this.settle = -1;
    }

    /** Its contents were seen. */
    boolean opened() {
        return this.moves != null;
    }

    /** The slots as they were when it opened, and as they were last seen. */
    List<ItemStack> before() {
        return this.before;
    }

    List<ItemStack> after() {
        return this.after;
    }

    List<ItemStack> bagBefore() {
        return this.bagBefore;
    }

    List<ItemStack> bagAfter() {
        return this.bagAfter;
    }

    /** A server that disagrees with a click says so within a round trip. */
    private static int settleTicks(LocalPlayer player) {
        PlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
        return Math.min(MOST_SETTLE, 3 + (info == null ? 0 : Math.max(0, info.getLatency()) / 50));
    }

    private static boolean inBag(LocalPlayer player, Slot slot) {
        return slot.container == player.getInventory();
    }

    /** One of the 36 slots of the bag, or one of the container's. */
    private static boolean usable(LocalPlayer player, Slot slot) {
        return !inBag(player, slot) || slot.getContainerSlot() < Bag.SLOTS;
    }

    private static List<ItemStack> contents(LocalPlayer player, AbstractContainerMenu menu) {
        List<ItemStack> out = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (!inBag(player, slot)) {
                out.add(slot.getItem().copy());
            }
        }
        return out;
    }

    static List<ItemStack> bag(LocalPlayer player) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < Bag.SLOTS; i++) {
            out.add(player.getInventory().getItem(i).copy());
        }
        return out;
    }

    private static int count(LocalPlayer player, AbstractContainerMenu menu, Move move, boolean bag) {
        int n = 0;
        for (Slot slot : menu.slots) {
            if (inBag(player, slot) == bag && usable(player, slot) && slot.hasItem() && move.of.test(slot.getItem())) {
                n += slot.getItem().getCount();
            }
        }
        return n;
    }

    /** Moves a stack or a part of one, or makes room for it; false when nothing more can be done. */
    private boolean step(LocalPlayer player, AbstractContainerMenu menu, Move move, int left) {
        boolean fromBag = !move.take;
        LockSlots locks = LockSlots.active();
        Slot whole = null;
        Slot part = null;
        for (Slot slot : menu.slots) {
            if (inBag(player, slot) != fromBag || !usable(player, slot) || !slot.hasItem() || !move.of.test(slot.getItem())) {
                continue;
            }
            int n = slot.getItem().getCount();
            boolean locked = fromBag && locks != null && locks.isLocked(slot.getContainerSlot());
            if (n <= left && !locked) {
                whole = whole == null || n > whole.getItem().getCount() ? slot : whole;
            } else {
                part = part == null || n < part.getItem().getCount() ? slot : part;
            }
        }
        if (whole != null) {
            int had = count(player, menu, move, false);
            ItemModuleUtil.click(menu.containerId, whole.index, 0, ContainerInput.QUICK_MOVE);
            if (count(player, menu, move, false) != had) {
                return true;
            }
            return tidy(player, menu, !fromBag, locks);
        }
        if (part == null) {
            return false;
        }
        ItemStack stack = part.getItem();
        Slot to = null;
        int room = 0;
        for (Slot slot : menu.slots) {
            if (inBag(player, slot) == fromBag || !usable(player, slot) || !slot.mayPlace(stack)) {
                continue;
            }
            int fits = !slot.hasItem() ? stack.getMaxStackSize() : ItemStack.isSameItemSameComponents(slot.getItem(), stack)
                    ? stack.getMaxStackSize() - slot.getItem().getCount() : 0;
            if (fits > 0 && (to == null || slot.hasItem() && !to.hasItem())) { // on top of the same before a new slot
                to = slot;
                room = fits;
            }
        }
        if (to == null) {
            return tidy(player, menu, !fromBag, locks);
        }
        int n = Math.min(Math.min(left, room), stack.getCount());
        for (int[] click : ChestTrip.partClicks(part.index, to.index, stack.getCount(), n)) {
            ItemModuleUtil.click(menu.containerId, click[0], click[1], ContainerInput.PICKUP);
        }
        return menu.getCarried().isEmpty();
    }

    /** Swaps two of the container's slots, the cursor empty again after it; false when all are in order. */
    private boolean swap(LocalPlayer player, AbstractContainerMenu menu, java.util.Comparator<ItemStack> by) {
        List<Slot> slots = menu.slots.stream().filter(s -> !inBag(player, s)).toList();
        List<@Nullable ItemStack> stacks = new ArrayList<>();
        slots.forEach(s -> stacks.add(s.hasItem() ? s.getItem() : null));
        int[] next = com.mentalfrostbyte.jello.ai.storage.ChestOrder.swap(stacks, by);
        if (next == null) {
            return false;
        }
        int to = slots.get(next[0]).index;
        int from = slots.get(next[1]).index;
        boolean empty = !slots.get(next[0]).hasItem();
        ItemModuleUtil.click(menu.containerId, from, 0, ContainerInput.PICKUP);
        ItemModuleUtil.click(menu.containerId, to, 0, ContainerInput.PICKUP);
        if (!empty) {
            ItemModuleUtil.click(menu.containerId, from, 0, ContainerInput.PICKUP);
        }
        return true;
    }

    /** Pours two half stacks of the same together on one side, which may free a slot; false when there are none. */
    private static boolean tidy(LocalPlayer player, AbstractContainerMenu menu, boolean bag, @Nullable LockSlots locks) {
        List<Slot> half = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (inBag(player, slot) != bag || !usable(player, slot) || !slot.hasItem() || slot.getItem().getCount() >= slot.getItem().getMaxStackSize()
                    || bag && locks != null && locks.isLocked(slot.getContainerSlot())) {
                continue;
            }
            for (Slot other : half) {
                if (ItemStack.isSameItemSameComponents(other.getItem(), slot.getItem())) {
                    int over = slot.getItem().getCount() + other.getItem().getCount() - slot.getItem().getMaxStackSize();
                    ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.PICKUP);
                    ItemModuleUtil.click(menu.containerId, other.index, 0, ContainerInput.PICKUP);
                    if (over > 0) {
                        ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.PICKUP);
                    }
                    return menu.getCarried().isEmpty();
                }
            }
            half.add(slot);
        }
        return false;
    }
}
