package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Inventory moves (plan 3.5): only with the inventory screen really open, one click at a time, at a human pace in
 * Jello Legit. Opens the screen when nothing else is open, and closes it when the clicks are done. The runner stands
 * still meanwhile (an open screen lets go of the keys). Client thread only.
 */
public final class InvOps {
    private record Click(int menuSlot, int button, ContainerInput input) {
    }

    private final ArrayDeque<Click> clicks = new ArrayDeque<>();
    private final Random random;
    private boolean legit;
    private boolean opened;
    private int wait;

    public InvOps(Random random) {
        this.random = random;
    }

    public boolean busy() {
        return !this.clicks.isEmpty() || this.opened;
    }

    /** Swaps main inventory index {@code index} (9-35, which is also its menu slot) into hotbar slot {@code hotbar}. */
    public void swapToHotbar(int index, int hotbar, boolean legit) {
        this.click(index, hotbar, ContainerInput.SWAP, legit);
    }

    /** Queues one click in the player's inventory menu. */
    public void click(int menuSlot, int button, ContainerInput input, boolean legit) {
        this.legit = legit;
        this.clicks.add(new Click(menuSlot, button, input));
    }

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            this.clicks.clear();
            this.opened = false;
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        boolean open = mc.gui.screen() instanceof InventoryScreen;
        if (!this.clicks.isEmpty()) {
            if (!open) {
                if (mc.gui.screen() != null) {
                    return;
                }
                mc.gui.setScreen(new InventoryScreen(player));
                this.opened = true;
                this.wait = this.pace();
                return;
            }
            Click click = this.clicks.poll();
            ItemModuleUtil.clickInventory(click.menuSlot(), click.button(), click.input());
            this.wait = this.pace();
            return;
        }
        if (this.opened) {
            if (open) {
                player.closeContainer();
            }
            this.opened = false;
        }
    }

    /** Drops what is queued and closes the screen it opened. */
    public void cancel() {
        this.clicks.clear();
        this.wait = 0;
        if (this.opened) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.gui.screen() instanceof InventoryScreen) {
                mc.player.closeContainer();
            }
            this.opened = false;
        }
    }

    private int pace() {
        return this.legit ? 4 + this.random.nextInt(5) : 2;
    }
}
