package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.mixin.player.MinecraftRightClickDelayAccessor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * FastPlace (1.16 row, name, setting and behaviour): while holding a block and aiming at a block, the right-click
 * delay counts down twice as fast with "Reduce Delay" on (a block every 2 ticks instead of 4), or is cleared with it off
 * (a block every tick).
 * <p>FastEat's "Fast Place" (CR-M3-3) runs the same code, {@link #placeFaster}. With both on, the delay still changes
 * once per tick, by the faster of the two: one with "Reduce Delay" off clears it whichever runs first, and two with it
 * on take one tick off between them, not two.
 * <p>Upstream decremented without a floor; below 0 vanilla stops repeating the held use key (it waits for exactly 0),
 * so the delay stops at 0 here.
 */
public class FastPlace extends Module {
    /** The player tick {@link #placeFaster} last changed the delay in (each tick posts a new event), and how. */
    private static EventUpdate lastTick;
    private static boolean lastTickCleared;

    public FastPlace() {
        super(ModuleCategory.WORLD, "FastPlace", "Allows you to place blocks faster");
        this.registerSetting(new BooleanSetting("Reduce Delay", "Makes block placement faster, but not too much!", true));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (this.isEnabled() && mc.player != null) {
            placeFaster(event, mc.player, this.getBooleanValueFromSettingName("Reduce Delay"));
        }
    }

    /**
     * Shortens the right-click delay for {@code tick} if {@code player} holds a block and aims at one: by a tick with
     * {@code reduceDelay}, else to 0. A second call in the same tick only clears a delay the first one reduced.
     */
    public static void placeFaster(EventUpdate tick, LocalPlayer player, boolean reduceDelay) {
        if (!(player.getMainHandItem().getItem() instanceof BlockItem) || mc.hitResult == null
                || mc.hitResult.getType() != HitResult.Type.BLOCK) {
            return;
        }
        boolean sameTick = tick == lastTick;
        if (sameTick && (lastTickCleared || reduceDelay)) {
            return;
        }

        MinecraftRightClickDelayAccessor delay = (MinecraftRightClickDelayAccessor) mc;
        delay.sigmaPlayer$setRightClickDelay(reduceDelay ? Math.max(0, delay.sigmaPlayer$getRightClickDelay() - 1) : 0);
        lastTick = tick;
        lastTickCleared = !reduceDelay;
    }
}
