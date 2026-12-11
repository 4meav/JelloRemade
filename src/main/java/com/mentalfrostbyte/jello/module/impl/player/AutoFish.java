package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Reels in when a fish bites and casts again. A bite is the server's bobber-splash sound at your hook; after
 * "Reel Delay" ticks it reels in with the rod you hold (main hand first), and with "Recast" it casts again after
 * "Recast Delay" ticks. It only recasts after its own reel, so it never casts for you on its own. New module
 * (no upstream).
 */
public class AutoFish extends Module {
    private static final double BITE_RANGE_SQ = 2.0 * 2.0;
    private static final int NONE = -1;

    private volatile boolean bite;
    private int reelIn = NONE;
    private int recastIn = NONE;

    public AutoFish() {
        super(ModuleCategory.PLAYER, "AutoFish", "Reels in and recasts your fishing rod");
        this.registerSetting(new NumberSetting<Float>("Reel Delay", "Ticks to wait before reeling in", 2.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(new BooleanSetting("Recast", "Casts again after reeling in", true));
        this.registerSetting(new NumberSetting<Float>("Recast Delay", "Ticks to wait before casting again", 15.0F, 5.0F, 40.0F, 1.0F));
    }

    @Override
    public void onEnable() {
        this.bite = false;
        this.reelIn = NONE;
        this.recastIn = NONE;
    }

    /** Network thread: only notes the bite. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || !(event.getPacket() instanceof ClientboundSoundPacket sound)
                || !sound.getSound().value().equals(SoundEvents.FISHING_BOBBER_SPLASH)) {
            return;
        }
        FishingHook hook = player.fishing;
        if (hook != null && hook.distanceToSqr(sound.getX(), sound.getY(), sound.getZ()) < BITE_RANGE_SQ) {
            this.bite = true;
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }

        InteractionHand hand = player.getMainHandItem().is(Items.FISHING_ROD) ? InteractionHand.MAIN_HAND
                : player.getOffhandItem().is(Items.FISHING_ROD) ? InteractionHand.OFF_HAND : null;
        if (hand == null || !player.isAlive()) {
            this.onEnable();
            return;
        }

        if (this.bite) {
            this.bite = false;
            if (player.fishing != null && this.reelIn == NONE) {
                this.reelIn = (int) this.getNumberValueBySettingName("Reel Delay");
            }
        }

        if (this.reelIn != NONE && this.reelIn-- <= 0) {
            this.reelIn = NONE;
            if (player.fishing != null) {
                mc.gameMode.useItem(player, hand);
                if (this.getBooleanValueFromSettingName("Recast")) {
                    this.recastIn = (int) this.getNumberValueBySettingName("Recast Delay");
                }
            }
        }

        if (this.recastIn != NONE && this.recastIn-- <= 0) {
            this.recastIn = NONE;
            if (player.fishing == null && mc.gui.screen() == null) {
                mc.gameMode.useItem(player, hand);
            }
        }
    }
}
