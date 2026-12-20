package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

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
    private final Trip trip;
    private State state = State.GOING;
    private int wait;
    private int opening;
    private boolean clicked;
    private int closed;
    private int moved;
    /** A stack would not go in: the chest is full. */
    private boolean full;
    private int lastSlot = -1;
    private int lastCount;
    private @Nullable String failure;

    ChestTrip(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> keep) {
        this(ai, place, keep, null);
    }

    /** A trip the other way: shift-clicks what {@code want} matches out of the chest into the bag. */
    static ChestTrip take(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> want) {
        return new ChestTrip(ai, place, stack -> true, want);
    }

    private ChestTrip(JelloAiEngine ai, JobSpec.Place place, Predicate<ItemStack> keep, @Nullable Predicate<ItemStack> take) {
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
                    case ARRIVED -> this.state = State.OPENING;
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
            this.fail(JelloText.t("ai.stash.didntOpen", "The stash didn't open"));
            return;
        }
        double ex = player.getX();
        double ey = player.getEyeY();
        double ez = player.getZ();
        double dx = this.chest.getX() + 0.5 - ex;
        double dy = this.chest.getY() + 0.5 - ey;
        double dz = this.chest.getZ() + 0.5 - ez;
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
        if (this.lastSlot >= 0) {
            Slot last = menu.slots.get(this.lastSlot);
            int now = last.hasItem() ? last.getItem().getCount() : 0;
            this.moved += this.lastCount - now;
            if (now == this.lastCount) {
                // Nothing went in: the chest is full (taking: the bag is).
                this.full = true;
                this.close(player);
                return;
            }
            this.lastSlot = -1;
        }
        for (Slot slot : menu.slots) {
            boolean move = this.take != null
                    ? slot.container != player.getInventory() && slot.hasItem() && this.take.test(slot.getItem())
                    : slot.container == player.getInventory() && slot.getContainerSlot() < Bag.SLOTS && slot.hasItem()
                    && !this.keep.test(slot.getItem());
            if (move) {
                this.lastSlot = slot.index;
                this.lastCount = slot.getItem().getCount();
                ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE);
                this.wait = this.pace();
                return;
            }
        }
        this.close(player);
    }

    private void close(LocalPlayer player) {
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
        if (player != null && this.state == State.MOVING && AiMenu.opened(player) != null) {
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
