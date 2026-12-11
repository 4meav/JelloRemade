package com.mentalfrostbyte.jello.event.impl.player;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * First-person item animation (OldHitting). Pre (cancel skips the vanilla swing/equip transforms) and post.
 */
public class EventHandAnimation extends CancellableEvent {
    private final boolean pre;
    private boolean blocking;
    private final float swingProgress;
    private final float equipProgress;
    private final HumanoidArm hand;
    private final ItemStack itemStack;
    private final PoseStack matrix;

    public EventHandAnimation(boolean pre, float swingProgress, float equipProgress, HumanoidArm hand, ItemStack itemStack, PoseStack matrix) {
        this.pre = pre;
        this.swingProgress = swingProgress;
        this.equipProgress = equipProgress;
        this.hand = hand;
        this.itemStack = itemStack;
        this.matrix = matrix;
        this.blocking = true;
    }

    public float getSwingProgress() {
        return this.swingProgress;
    }

    public float getEquipProgress() {
        return this.equipProgress;
    }

    public boolean isPre() {
        return this.pre;
    }

    public HumanoidArm getHand() {
        return this.hand;
    }

    public ItemStack getItemStack() {
        return this.itemStack;
    }

    public PoseStack getMatrix() {
        return this.matrix;
    }

    public boolean isBlocking() {
        return this.blocking;
    }

    public void renderBlocking(boolean blocking) {
        this.blocking = blocking;
    }
}
