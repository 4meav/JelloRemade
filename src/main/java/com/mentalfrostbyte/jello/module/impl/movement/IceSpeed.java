package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Walks at a set speed on ice (any block in the ice tag: ice, packed, blue and frosted). The speed stays for a few
 * ticks after leaving the ice, so a jump on ice keeps it. "Grip" stops the slide as soon as no key is held.
 */
public class IceSpeed extends Module {
    /** Ticks the ice speed is kept after leaving the ice (a jump lasts about 12). */
    private static final int AIR_TICKS = 12;

    private int airTicks;

    public IceSpeed() {
        super(ModuleCategory.MOVEMENT, "IceSpeed", "Move faster on ice");
        this.registerSetting(new NumberSetting<>("Speed", "Speed on ice", 0.5F, 0.2F, 1.5F, 0.05F));
        this.registerSetting(new BooleanSetting("Grip", "Stop sliding when you let go of the keys", true));
    }

    @Override
    public void onEnable() {
        this.airTicks = AIR_TICKS;
    }

    @EventTarget
    public void onMove(EventMove event) {
        if (mc.player == null || mc.player.isInLiquid() || mc.player.isFallFlying() || mc.player.isPassenger()
                || mc.player.getAbilities().flying) {
            return;
        }

        if (mc.player.onGround()) {
            this.airTicks = this.onIce() ? 0 : AIR_TICKS;
        } else if (this.airTicks < AIR_TICKS) {
            this.airTicks++;
        }

        if (this.airTicks >= AIR_TICKS) {
            return;
        }

        if (MovementUtil.isMoving()) {
            MovementUtil.setMotion(event, this.getNumberValueBySettingName("Speed"));
        } else if (this.getBooleanValueFromSettingName("Grip") && mc.player.onGround()) {
            MovementUtil.setMotion(event, 0.0);
        }
    }

    private boolean onIce() {
        BlockPos below = BlockPos.containing(mc.player.getX(), mc.player.getBoundingBox().minY - 0.5, mc.player.getZ());
        return mc.level.getBlockState(below).is(BlockTags.ICE);
    }
}
