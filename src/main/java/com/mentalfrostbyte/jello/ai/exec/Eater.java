package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;

/**
 * Eats when the safety monitor says so (plan 3.6): the most filling safe food from the hotbar (Jello Legit) or the
 * inventory (Jello mode, swapped in with the screen open), holding use until it is eaten, then the old slot again.
 * The job pauses the runner meanwhile. Client thread only.
 */
public final class Eater {
    /** Longest an eat may take (food takes 32 ticks). */
    static final int MAX_TICKS = 60;

    private int slot = -1;
    private int previous = -1;
    private int ticks;
    private boolean started;

    public boolean busy() {
        return this.slot >= 0;
    }

    /** Starts eating; false when there is no safe food where the job may take it from. */
    public boolean start(LocalPlayer player, boolean hotbarOnly, InvOps inv, boolean legit) {
        Inventory inventory = player.getInventory();
        int food = ToolPicker.food(inventory, hotbarOnly);
        if (food < 0) {
            return false;
        }
        if (food >= Inventory.getSelectionSize()) {
            int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
            inv.swapToHotbar(food, hotbar, legit);
            food = hotbar;
        }
        this.previous = inventory.getSelectedSlot();
        this.slot = food;
        this.ticks = 0;
        this.started = false;
        return true;
    }

    /** One tick; false once done. */
    public boolean tick(LocalPlayer player, InvOps inv, InputDriver input) {
        if (this.slot < 0) {
            return false;
        }
        if (inv.busy()) {
            inv.tick();
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.gameMode == null) {
            return true;
        }
        Inventory inventory = player.getInventory();
        if (inventory.getSelectedSlot() != this.slot) {
            inventory.setSelectedSlot(this.slot);
        }
        if (!this.started) {
            this.started = true;
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            input.use(true);
            return true;
        }
        if (++this.ticks > MAX_TICKS || this.ticks > 2 && !player.isUsingItem()) {
            this.stop(player, input);
            return false;
        }
        return true;
    }

    /** Lets go of use and selects the slot held before. */
    public void stop(LocalPlayer player, InputDriver input) {
        if (this.slot < 0) {
            return;
        }
        input.use(false);
        if (this.previous >= 0) {
            player.getInventory().setSelectedSlot(this.previous);
        }
        this.slot = -1;
        this.previous = -1;
    }
}
