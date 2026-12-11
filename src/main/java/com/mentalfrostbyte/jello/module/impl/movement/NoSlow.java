package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSlowDown;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code movement/NoSlow}. Cancelling {@link EventSlowDown} skips the item-use input multiplier
 * ({@code USE_EFFECTS.speedMultiplier} on 26.x) and, per CR-M2-4, the item-use sprint block.
 * <p>The "Mode" setting keeps its three values so old configs load, but all behave as Vanilla:
 * <ul>
 *   <li>NCP was the 1.8 sword-block unblock/reblock packet dance (02 §6.1: drop); swords cannot block on 26.x.</li>
 *   <li>Blink was dead code upstream (nested inside the NCP branch).</li>
 * </ul>
 */
@InDevelopment
public class NoSlow extends Module {
    public NoSlow() {
        super(ModuleCategory.MOVEMENT, "NoSlow", "Stops slowdown when using an item");
        this.registerSetting(new ModeSetting("Mode", "NoSlow mode", 0, "Vanilla", "NCP", "Blink"));
    }

    @EventTarget
    public void onSlowDown(EventSlowDown event) {
        event.cancelled = true;
    }
}
