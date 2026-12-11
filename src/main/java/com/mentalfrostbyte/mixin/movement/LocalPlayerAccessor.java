package com.mentalfrostbyte.mixin.movement;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lane M2 access to the last position reported to the server (upstream {@code lastReportedPosY}; Jesus Dolphin forces
 * a position packet by zeroing it).
 */
@Mixin(LocalPlayer.class)
public interface LocalPlayerAccessor {
    @Accessor("yLast")
    void sigma$setYLast(double yLast);

    /** Horse jump charge, 0..1 (EntitySpeed charges it fully). */
    @Accessor("jumpRidingScale")
    void sigma$setJumpRidingScale(float jumpRidingScale);

    /** Food, vehicle and mobility part of the sprint start (ViaFabricPlus swaps in the old rules on 1.21.9 and older). */
    @Invoker("isSprintingPossible")
    boolean sigma$isSprintingPossible(boolean flying);

    /** The item-use sprint block (NoSlow lifts it through lane A's hook). */
    @Invoker("isSlowDueToUsingItem")
    boolean sigma$isSlowDueToUsingItem();
}
