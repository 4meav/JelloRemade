package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.function.Predicate;

/**
 * A stash trip's chest part (plan 4.1): walk to the stash, turn to the chest, open it, shift-click everything the
 * job does not keep into it, close it. Turning is human-paced in Jello Legit, like the executor's.
 */
final class ChestTrip {
    enum State {
        GOING, OPENING, MOVING, DONE, FAILED
    }

    static final int OPEN_TICKS = 60;
    /** Times the chest is opened again after the player closed it. */
    static final int REOPEN = 3;

    private final JelloAiEngine ai;
    private final BlockPos chest;
    private final Predicate<ItemStack> keep;
    /** Taking out of the chest instead: what to take; null when putting away. */
    private final @Nullable Predicate<ItemStack> take;
    private final Random random = new Random();
    private final Turner turner;
    private final Intent still = new Intent();
    private Trip trip;
    /** Within reach but behind something: it went on to stand right beside the chest. */
    private boolean beside;
    private State state = State.GOING;
    private int wait;
    private int opening;
    private boolean clicked;
    private int closed;
    private int moved;
    /** Items to move in all; {@link Integer#MAX_VALUE} for every one that fits. */
    private final int most;
    /** Clicks left that move part of a stack: slot and mouse button; {@link #part} items once they are through. */
    private final java.util.ArrayDeque<int[]> clicks = new java.util.ArrayDeque<>();
    private int part;
    /** A stack would not go in: the chest is full. */
    private boolean full;
    private int lastSlot = -1;
    private int lastCount;
    private @Nullable String failure;
    /** Moves things its own way while the chest is open (a sort, a restock); null for the plain put and take. */
    private @Nullable ChestHands hands;

    /** Goes to the chest and lets {@code hands} do the moving. */
    static ChestTrip with(JelloAiEngine ai, JobSpec.Place place, ChestHands hands) {
        ChestTrip out = new ChestTrip(ai, place, stack -> true);
        out.hands = hands;
        return out;
    }

    ChestTrip(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> keep) {
        this(ai, place, keep, null, Integer.MAX_VALUE);
    }

    /** A trip the other way: shift-clicks what {@code want} matches out of the chest into the bag. */
    static ChestTrip take(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> want) {
        return take(ai, place, want, Integer.MAX_VALUE);
    }

    /** The same, {@code most} items at most (counted exactly while there is a free slot to split a stack into). */
    static ChestTrip take(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> want, int most) {
        return new ChestTrip(ai, place, stack -> true, want, most);
    }

    /** Puts away what {@code put} matches, {@code most} items at most. */
    static ChestTrip put(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> put, int most) {
        return new ChestTrip(ai, place, put.negate(), null, most);
    }

    private ChestTrip(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> keep, @Nullable Predicate<ItemStack> take, int most) {
        this.most = most;
        this.ai = ai;
        this.chest = place.pos();
        this.keep = keep;
        this.take = take;
        this.turner = new Turner(ai.legit() ? Turner.Mode.HUMAN : ai.turning(), this.random);
        int x = this.chest.getX();
        int y = this.chest.getY();
        int z = this.chest.getZ();
        this.trip = new Trip(ai, (radius, column) -> Goals.reach(x, y, z, 3.5), false, false, false, false);
    }

    State tick() {
        switch (this.state) {
            case GOING -> {
                switch (this.trip.tick()) {
                    case ARRIVED -> {
                        if (this.beside || this.sees()) {
                            this.state = State.OPENING;
                        } else {
                            this.goBeside();
                        }
                    }
                    case FAILED, SAFETY -> this.fail(JelloText.t("ai.stash.cantReach", "Can't reach the stash"));
                    default -> {
                    }
                }
            }
            case OPENING -> this.opening();
            case MOVING -> this.moving();
            default -> {
            }
        }
        return this.state;
    }

    /** Nothing between the eyes and the chest, which is where it will look to open it. */
    private boolean sees() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && this.lookAt(player) != null;
    }

    /** Where on the chest to look: its middle, else past the sign or item frame on its front; null when none of it is in sight. */
    private @Nullable Vec3 lookAt(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 middle = Vec3.atCenterOf(this.chest);
        if (this.clear(player, eye, middle)) {
            return middle;
        }
        for (double y : new double[]{0.04, 0.45, 0.82}) {
            for (double x : new double[]{0.08, 0.5, 0.92}) {
                for (double z : new double[]{0.08, 0.5, 0.92}) {
                    Vec3 at = new Vec3(this.chest.getX() + x, this.chest.getY() + y, this.chest.getZ() + z);
                    if (this.clear(player, eye, at)) {
                        return at;
                    }
                }
            }
        }
        return null;
    }

    private boolean clear(LocalPlayer player, Vec3 eye, Vec3 at) {
        BlockHitResult hit = player.level().clip(new ClipContext(eye, at, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(this.chest)) {
            return false;
        }
        for (HangingEntity frame : player.level().getEntitiesOfClass(HangingEntity.class, new AABB(this.chest).inflate(1))) {
            if (frame.getBoundingBox().clip(eye, at).isPresent()) {
                return false;
            }
        }
        return true;
    }

    /** From the tunnel under a chest there is reach but no view of it: on to one of its sides, digging if it has to. */
    private void goBeside() {
        this.beside = true;
        this.opening = 0;
        this.ai.executor().input().release();
        List<Goal> sides = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos p = this.chest.relative(side);
            for (int y = -1; y <= 1; y++) {
                sides.add(Goals.block(p.getX(), p.getY() + y, p.getZ()));
            }
        }
        this.trip = new Trip(this.ai, (radius, column) -> Goals.anyOf(sides), false, false, false, false);
        this.state = State.GOING;
    }

    private void opening() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            this.fail(JelloText.t("ai.stash.didntOpen", "The stash didn't open"));
            return;
        }
        if (!this.clicked && AiMenu.playersOwn(player)) {
            // Only one container can be open: the player's (a chest, a server's menu) first.
            this.ai.executor().input().release();
            return;
        }
        if (this.clicked && AiMenu.opened(player) != null) {
            this.ai.executor().input().release();
            this.state = State.MOVING;
            this.wait = this.pace();
            return;
        }
        if (++this.opening > OPEN_TICKS) {
            if (!this.clicked && !this.beside) {
                this.goBeside();
                return;
            }
            this.fail(JelloText.t("ai.stash.didntOpen", "The stash didn't open"));
            return;
        }
        double ex = player.getX();
        double ey = player.getEyeY();
        double ez = player.getZ();
        Vec3 look = Objects.requireNonNullElse(this.lookAt(player), Vec3.atCenterOf(this.chest));
        double dx = look.x - ex;
        double dy = look.y - ey;
        double dz = look.z - ez;
        float yaw = Aim.yaw(dx, dz);
        float pitch = Aim.pitch(dx, dy, dz);
        this.turner.turn(player.getYRot(), player.getXRot(), yaw, pitch);
        this.still.clear();
        this.ai.executor().input().drive(player, this.still, this.turner.yaw(), this.turner.pitch());
        HitResult hit = mc.hitResult;
        if (!this.clicked && hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                && block.getBlockPos().equals(this.chest)) {
            AiMenu.expect(true);
            if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, block).consumesAction()) {
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
            }
            this.clicked = true;
        }
    }

    private void moving() {
        LocalPlayer player = Minecraft.getInstance().player;
        AbstractContainerMenu menu = player == null ? null : AiMenu.opened(player);
        if (player == null || menu == null) {
            if (player != null && ++this.closed <= REOPEN) {
                // The player closed it (Esc, or their own inventory): open it again and go on.
                this.state = State.OPENING;
                this.opening = 0;
                this.clicked = false;
                this.lastSlot = -1;
                this.clicks.clear();
                if (this.hands != null) {
                    this.hands.closed();
                }
                return;
            }
            this.state = this.moved > 0 ? State.DONE : State.FAILED;
            if (this.failure == null && this.state == State.FAILED) {
                this.failure = JelloText.t("ai.stash.closed", "The stash closed");
            }
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        if (this.hands != null) {
            if (this.hands.tick(player, menu)) {
                this.close(player, menu);
            }
            return;
        }
        if (!this.clicks.isEmpty()) {
            int[] click = this.clicks.poll();
            ItemModuleUtil.click(menu.containerId, click[0], click[1], ContainerInput.PICKUP);
            this.wait = this.pace();
            if (this.clicks.isEmpty()) {
                this.moved += this.part;
            }
            return;
        }
        if (this.lastSlot >= 0) {
            Slot last = menu.slots.get(this.lastSlot);
            int now = last.hasItem() ? last.getItem().getCount() : 0;
            this.moved += this.lastCount - now;
            if (now == this.lastCount) {
                // Nothing went in: the chest is full (taking: the bag is).
                this.full = true;
                this.close(player, menu);
                return;
            }
            this.lastSlot = -1;
        }
        for (Slot slot : menu.slots) {
            boolean move = this.take != null
                    ? slot.container != player.getInventory() && slot.hasItem() && this.take.test(slot.getItem())
                    : slot.container == player.getInventory() && slot.getContainerSlot() < Bag.SLOTS && slot.hasItem()
                    && !this.keep.test(slot.getItem());
            if (move && this.moved >= this.most) {
                break;
            }
            if (move && this.split(player, menu, slot)) {
                return;
            }
            if (move) {
                this.lastSlot = slot.index;
                this.lastCount = slot.getItem().getCount();
                ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE);
                this.wait = this.pace();
                return;
            }
        }
        this.close(player, menu);
    }

    /** More in {@code from} than is still wanted: moves only that many, when there is a free slot on the other side. */
    private boolean split(LocalPlayer player, AbstractContainerMenu menu, Slot from) {
        int has = from.getItem().getCount();
        int want = this.most - this.moved;
        if (has <= want) {
            return false;
        }
        for (Slot to : menu.slots) {
            boolean bag = to.container == player.getInventory();
            if (to.hasItem() || bag != (this.take != null) || bag && to.getContainerSlot() >= Bag.SLOTS || !to.mayPlace(from.getItem())) {
                continue;
            }
            this.clicks.addAll(partClicks(from.index, to.index, has, want));
            this.part = want;
            return true;
        }
        return false;
    }

    /** The clicks (slot, button) that move {@code want} of the {@code has} items in {@code from} to the empty {@code to}. */
    static List<int[]> partClicks(int from, int to, int has, int want) {
        List<int[]> out = new ArrayList<>();
        if (want == (has + 1) / 2) {
            out.add(new int[]{from, 1}); // a right click takes half
            out.add(new int[]{to, 0});
            return out;
        }
        boolean back = has - want < want;
        out.add(new int[]{from, 0});
        for (int i = back ? has - want : want; i > 0; i--) {
            out.add(new int[]{back ? from : to, 1});
        }
        out.add(new int[]{back ? to : from, 0});
        return out;
    }

    private void close(LocalPlayer player, AbstractContainerMenu menu) {
        com.mentalfrostbyte.jello.containersearch.ContainerCache.saw(this.chest, menu);
        player.closeContainer();
        this.state = State.DONE;
    }

    private int pace() {
        return this.ai.legit() ? 3 + this.random.nextInt(4) : 1;
    }

    private void fail(String why) {
        this.failure = why;
        this.state = State.FAILED;
        AiMenu.expect(false);
        this.ai.executor().input().release();
    }

    void stop() {
        this.trip.stop();
        this.ai.executor().input().release();
        AiMenu.expect(false);
        LocalPlayer player = Minecraft.getInstance().player;
        AbstractContainerMenu menu = player != null && this.state == State.MOVING ? AiMenu.opened(player) : null;
        if (player != null && menu != null) {
            if (this.hands != null && this.hands.opened()) {
                this.hands.look(player, menu);
                com.mentalfrostbyte.jello.containersearch.ContainerCache.saw(this.chest, menu);
            }
            player.closeContainer();
        }
    }

    Trip trip() {
        return this.trip;
    }

    int moved() {
        return this.moved;
    }

    /** It stopped because the chest was full (taking: because the bag was). */
    boolean full() {
        return this.full;
    }

    @Nullable String failure() {
        return this.failure;
    }
}
