package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveFlying;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HighestPriority;

/**
 * Port of upstream {@code movement/CorrectMovement} ("movement fix"): input, jump and acceleration follow the silent
 * server yaw ({@link RotationService#getYaw()}, was {@code RotationCore.currentYaw}) so a server-side rotation does
 * not change where the player walks. Needs lane D's {@code MoveEvents.silentStrafe(EventMoveInput, float)}.
 */
@InDevelopment
public class CorrectMovement extends Module {
    public CorrectMovement() {
        super(ModuleCategory.MOVEMENT, "CorrectMovement", "Correct your movement.");
    }

    @EventTarget
    @HighestPriority
    public void onInput(EventMoveInput event) {
        MoveEvents.silentStrafe(event, RotationService.getYaw());
    }

    @EventTarget
    @HighestPriority
    public void onJump(EventJump event) {
        event.setYaw(RotationService.getYaw());
    }

    @EventTarget
    @HighestPriority
    public void onMoveFlying(EventMoveFlying event) {
        event.yaw = RotationService.getYaw();
    }
}
