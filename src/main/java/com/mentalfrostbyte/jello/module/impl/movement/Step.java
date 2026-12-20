package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventStep;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.step.AACStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.NCPStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.SpiderStep;
import com.mentalfrostbyte.jello.module.impl.movement.step.VanillaStep;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.EventBus;

/**
 * Port of upstream {@code movement/Step}. Step height is the {@code STEP_HEIGHT} attribute on 26.x (upstream wrote
 * {@code stepHeight}); modes set its base value and the parent restores the default on disable.
 * <ul>
 *   <li>Mode "Hypixel" is dropped (an exact copy of NCP plus chat spam, 02 §6.1); an old config with it falls back to
 *       Vanilla.</li>
 *   <li>NCP, AAC and Spider are P2 and stay F3's stubs; the {@code StepEnum} classifier moves here with SpiderStep.</li>
 * </ul>
 * {@link #updateTicksBeforeStep} (ticks since the last real step-up) is read by Speed/LongJump/Criticals modes.
 */
public class Step extends ModuleWithModuleSettings {
    public static int updateTicksBeforeStep;

    static {
        // Once, not per instance: a mode switch or a new module builds Step again, and each counter adds to the same number.
        EventBus.register(new StepCounter());
    }

    public Step() {
        super(ModuleCategory.MOVEMENT, "Step", "Allows you to step up more than 0.5 block",
                new VanillaStep(),
                new NCPStep(),
                new AACStep(),
                new SpiderStep()
        );
    }

    @Override
    public void onDisable() {
        super.onDisable();
        resetStepHeight();
    }

    /**
     * Keeps {@link #updateTicksBeforeStep} counting while Step is off (upstream's always-on listener, an annotation the
     * rebase commented out): LongJump NCP's auto jump and Criticals wait on it. Registered once, for every instance.
     */
    public static final class StepCounter {
        @EventTarget
        public void onStep(EventStep event) {
            if (event.getHeight() >= 0.1) {
                updateTicksBeforeStep = 0;
            }
        }

        @EventTarget
        public void onMotion(EventMotion event) {
            if (event.isPre()) {
                updateTicksBeforeStep++;
            }
        }
    }

    /** Sets the local player's step height (upstream {@code mc.player.stepHeight = height}). */
    public static void setStepHeight(double height) {
        AttributeInstance attribute = mc.player != null ? mc.player.getAttribute(Attributes.STEP_HEIGHT) : null;
        if (attribute != null && attribute.getBaseValue() != height) {
            attribute.setBaseValue(height);
        }
    }

    public static void resetStepHeight() {
        setStepHeight(Attributes.STEP_HEIGHT.value().getDefaultValue());
    }
}
