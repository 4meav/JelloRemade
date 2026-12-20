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
    /** Times an eat that was cut short is started. */
    static final int MAX_TRIES = 4;

    private int slot = -1;
    private int previous = -1;
    private int ticks;
    private boolean started;
    /** How many of the food there were, and how often eating it was started. */
    private int count;
    private int tries;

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
        this.tries = 0;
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
        if (mc.gameMode == null) {
            return true;
        }
        Inventory inventory = player.getInventory();
        if (inventory.getSelectedSlot() != this.slot) {
            inventory.setSelectedSlot(this.slot);
        }
        if (!this.started) {
            this.started = true;
            this.ticks = 0;
            this.tries++;
            this.count = player.getMainHandItem().getCount();
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            input.use(true);
            return true;
        }
        // Every tick: a screen that opens lets go of the keys.
        input.use(true);
        boolean stopped = ++this.ticks > 2 && !player.isUsingItem();
        if (stopped && this.tries < MAX_TRIES && player.getMainHandItem().getCount() == this.count) {
            // Cut short (the game menu does that): start again.
            this.started = false;
            return true;
        }
        if (stopped || this.ticks > MAX_TICKS) {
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
