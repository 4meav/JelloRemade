package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Port of upstream {@code player/AutoSprint}. It keeps its 1.16 name and ClickGUI row (parity decision); "Sprint",
 * its name in earlier builds of this client, is a config alias. 1.16's setting comes first, then the new ones.
 * <ul>
 *   <li>Upstream bug not ported: it read an unregistered "Sprint" setting while BlockFly was on (always false), which
 *       forced sprint off. Here BlockFly's own "No Sprint" setting decides.</li>
 *   <li>New (Meteor parity): "Omni" sprints in every direction ({@code ClientInputMixin}), "Keep Sprint" keeps sprint
 *       and speed after hitting ({@code PlayerKeepSprintMixin}). Both mixins read {@link #omni()}/{@link #keepSprint()}.</li>
 * </ul>
 */
public class AutoSprint extends Module {
    public AutoSprint() {
        super(ModuleCategory.PLAYER, "AutoSprint", "Sprints for you");
        this.addLegacyName("Sprint");
        this.registerSetting(new BooleanSetting("NoJumpDelay", "Removes delay onJump.", false));
        this.registerSetting(new BooleanSetting("Omni", "Sprint in every direction", false));
        this.registerSetting(new BooleanSetting("Keep Sprint", "Keep sprinting and your speed after hitting", false));
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null) {
            return;
        }

        BlockFly blockFly = Client.getInstance().getModule(BlockFly.class);
        boolean blockFlyNoSprint = blockFly != null && blockFly.isEnabled() && blockFly.getBooleanValueFromSettingName("No Sprint");
        MovementKeys.setDown(mc.options.keySprint, !blockFlyNoSprint);

        if (this.getBooleanValueFromSettingName("NoJumpDelay")) {
            ((LivingEntityAccessor) mc.player).sigma$setNoJumpDelay(0);
        }
    }

    @Override
    public void onDisable() {
        // Hand the key back to its physical state (upstream: setPressed(isKeyDown()), which was a no-op).
        MovementKeys.release(mc.options.keySprint);
    }

    /** Read by {@code ClientInputMixin}. */
    public boolean omni() {
        return this.isEnabled() && this.getBooleanValueFromSettingName("Omni");
    }

    /** Read by {@code PlayerKeepSprintMixin}. */
    public boolean keepSprint() {
        return this.isEnabled() && this.getBooleanValueFromSettingName("Keep Sprint");
    }
}
