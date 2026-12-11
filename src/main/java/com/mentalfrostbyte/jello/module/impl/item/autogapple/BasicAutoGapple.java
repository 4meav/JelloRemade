package com.mentalfrostbyte.jello.module.impl.item.autogapple;

import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.AutoEat;
import com.mentalfrostbyte.jello.module.impl.item.AutoGapple;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * AutoGapple "Basic": at or below "Health" hearts it eats a golden apple from the hotbar (one from the main inventory
 * is first swapped into hotbar slot 5), then selects the previous slot again.
 * <p>Port notes (upstream {@code autogapple.BasicAutoGapple}):
 * <ul>
 *   <li>Eats through {@code gameMode.useItem} and keeps eating by cancelling {@code EventStopUseItem}, like AutoEat;
 *       upstream right-clicked once and switched back when the absorption metadata (id 14) arrived.</li>
 *   <li>Picking another hotbar slot stops it (upstream: pressing a hotbar key), then it waits a second.</li>
 *   <li>Holds off while AutoEat eats, and AutoEat holds off while this eats.</li>
 * </ul>
 */
public class BasicAutoGapple extends Module {
    private static final int NONE = -1;
    private static final int COOLDOWN_TICKS = 20;

    private static boolean eating;

    private int eatSlot = NONE;
    private int previousSlot = NONE;
    private int cooldown;

    public BasicAutoGapple() {
        super(ModuleCategory.PLAYER, "Basic", "Basic AutoGapple");
    }

    /** True while a golden apple is being eaten. */
    public static boolean isEating() {
        return eating;
    }

    @Override
    public void onEnable() {
        this.cooldown = 0;
    }

    @Override
    public void onDisable() {
        this.stop(true);
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (!this.isEnabled() || player == null || mc.gameMode == null) {
            return;
        }

        if (this.cooldown > 0) {
            this.cooldown--;
        }

        if (eating) {
            if (!player.isAlive() || player.getInventory().getSelectedSlot() != this.eatSlot) {
                this.stop(false);
                this.cooldown = COOLDOWN_TICKS;
            } else if (!player.isUsingItem()) {
                this.stop(true); // eaten, or the server refused
                this.cooldown = COOLDOWN_TICKS;
            }
            return;
        }

        if (this.cooldown > 0 || mc.gui.screen() != null || player.isUsingItem() || AutoEat.isEating() || !this.shouldEat(player)) {
            return;
        }

        int slot = AutoGapple.findHotbarGapple(player);
        if (slot == NONE) {
            AutoGapple.moveGappleToHotbar(player);
        } else {
            this.start(player, slot);
        }
    }

    /** Vanilla releases the use key every tick it is not held; keep eating instead. */
    @EventTarget
    public void onStopUseItem(EventStopUseItem event) {
        if (this.isEnabled() && eating && mc.player != null && mc.player.isUsingItem()) {
            event.setCancelled(true);
        }
    }

    private boolean shouldEat(LocalPlayer player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator()
                && player.getHealth() <= this.access().getNumberValueBySettingName("Health") * 2.0F;
    }

    private void start(LocalPlayer player, int slot) {
        if (player.getInventory().getSelectedSlot() != slot) {
            this.previousSlot = player.getInventory().getSelectedSlot();
            player.getInventory().setSelectedSlot(slot);
        }
        this.eatSlot = slot;
        eating = true;
        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        if (!player.isUsingItem()) {
            this.stop(true);
            this.cooldown = COOLDOWN_TICKS;
        }
    }

    private void stop(boolean swapBack) {
        if (swapBack && this.previousSlot != NONE && mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.previousSlot);
        }
        eating = false;
        this.eatSlot = NONE;
        this.previousSlot = NONE;
    }
}
