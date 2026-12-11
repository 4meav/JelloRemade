package com.mentalfrostbyte.jello.module.impl.combat.criticals;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventStep;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

/**
 * Reports the player as airborne (with a small first hop) while on the ground, so the server counts every hit as a
 * critical. Same state machine and settings as upstream.
 * <p>
 * Changes from upstream: the state machine runs on the pre-motion event only (upstream ran it for pre and post, so
 * every stage advanced twice a tick and the post call edited a packet already built); the "walking on liquid" check
 * reads the fluid under the player instead of Jesus's static.
 * <p>
 * Does not work on a 26.3 server (checked in game, M1DevCheck): the packets reach the server as intended (rise 0.065,
 * fall back with {@code onGround=false}, fall distance 0.065), but the server's own player tick
 * ({@code ServerGamePacketListenerImpl.tickPlayer} → {@code ServerPlayer.doTick}) sets {@code onGround} again while the
 * player rests on a block, so hits a tick or more later are not critical. Packet criticals work because their fall and
 * the attack arrive in the same tick. A rework would have to hover above the block (upstream's "Hover" idea).
 */
// Ported, but a 26.3 server does not give these crits (see the class javadoc). Kept for old configs; P2: rework.
@InDevelopment
public class NoGroundCriticals extends Module {
    private int stage;
    private boolean oldHypixel;
    private boolean jumpPending;
    private boolean fallSpoofed;

    public NoGroundCriticals() {
        super(ModuleCategory.COMBAT, "NoGround", "NoGround criticals");
        this.registerSetting(new ModeSetting("Offset", "The way you will fake no ground", 0, "Vanilla", "OldHypixel"));
        this.registerSetting(new BooleanSetting("Avoid Fall Damage", "Avoid fall damages.", true));
    }

    @Override
    public void onEnable() {
        if (mc.player != null && BlockUtil.isAboveBounds(mc.player, 0.001F)) {
            this.oldHypixel = this.isOldHypixel();
            this.stage = this.oldHypixel ? 2 : 1;
        }
        this.jumpPending = false;
    }

    @EventTarget
    @HigherPriority
    public void onStep(EventStep event) {
        if (event.getHeight() >= 0.625 && this.stage == 0 && this.oldHypixel) {
            event.cancelled = true;
        }
    }

    @EventTarget
    public void onJump(EventJump event) {
        if (this.stage == 1) {
            event.cancelled = true;
            this.jumpPending = true;
        }
    }

    @EventTarget
    @HigherPriority
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (!event.isPre() || player == null) {
            return;
        }

        boolean avoidFall = this.getBooleanValueFromSettingName("Avoid Fall Damage");
        if (!player.onGround()) {
            this.stage = avoidFall && !this.oldHypixel ? 3 : 0;
            if (avoidFall && this.oldHypixel && !this.fallSpoofed && player.getDeltaMovement().y < -0.1) {
                this.fallSpoofed = true;
                event.setOnGround(true);
            }
            return;
        }

        this.fallSpoofed = false;
        if (this.jumpPending && this.stage != 1) {
            this.jumpPending = false;
            player.jumpFromGround();
        }
        if (this.isOldHypixel() != this.oldHypixel) {
            this.oldHypixel = this.isOldHypixel();
            this.stage = 2;
        }

        double offset = this.oldHypixel ? 1.0E-14 : 0.0;
        boolean onGround = false;
        boolean aimingAtBlock = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
        boolean mining = (mc.gameMode != null && mc.gameMode.isDestroying()) || (mc.options.keyAttack.isDown() && aimingAtBlock);
        if (!mining && !isOnLiquid(player)) {
            switch (this.stage) {
                case 0 -> {
                    event.setMoving(true);
                    this.stage--;
                }
                case 1 -> {
                    offset = 0.065;
                    this.stage--;
                }
                case 2 -> {
                    event.setMoving(true);
                    offset = 0.065;
                    this.stage--;
                    if (!this.oldHypixel) {
                        offset = 1.0E-14;
                        this.stage--;
                    }
                }
                case 3 -> {
                    event.setMoving(true);
                    offset = 0.0;
                    onGround = true;
                    this.stage--;
                }
                default -> {
                }
            }
        } else {
            this.stage = 2;
            onGround = true;
        }

        event.setY(event.getY() + offset);
        event.setOnGround(onGround);
    }

    private boolean isOldHypixel() {
        return "OldHypixel".equals(this.getStringSettingValueByName("Offset"));
    }

    private static boolean isOnLiquid(LocalPlayer player) {
        return player.isInWater() || player.isInLava()
                || !player.level().getFluidState(player.blockPosition().below()).isEmpty();
    }
}
