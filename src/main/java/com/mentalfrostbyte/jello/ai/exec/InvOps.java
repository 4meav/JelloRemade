package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Inventory moves (plan 3.5): one click at a time, at a human pace in Jello Legit. Opens the inventory screen when
 * nothing else is open, and closes it when the clicks are done; with a screen of the player's up it clicks behind that
 * one. The runner stands still meanwhile. Client thread only.
 */
public final class InvOps {
    private record Click(int menuSlot, int button, ContainerInput input) {
    }

    private final ArrayDeque<Click> clicks = new ArrayDeque<>();
    private final Random random;
    private boolean legit;
    /** The inventory screen this opened; null when it opened none. */
    private @Nullable Screen opened;
    private int wait;

    public InvOps(Random random) {
        this.random = random;
    }

    public boolean busy() {
        return !this.clicks.isEmpty() || this.opened != null;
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
            this.opened = null;
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        Click click = this.clicks.peek();
        if (click != null) {
            if (mc.gui.screen() == null) {
                mc.gui.setScreen(new InventoryScreen(player));
                this.opened = mc.gui.screen();
                this.wait = this.pace();
                return;
            }
            AbstractContainerMenu menu = player.containerMenu;
            int slot = AiMenu.slotIn(menu, player, click.menuSlot());
            if (slot < 0) {
                return; // the open container doesn't show that slot: wait until it is closed
            }
            this.clicks.poll();
            ItemModuleUtil.click(menu.containerId, slot, click.button(), click.input());
            this.wait = this.pace();
            return;
        }
        this.close(player);
    }

    /** Drops what is queued and closes the screen it opened. */
    public void cancel() {
        this.clicks.clear();
        this.wait = 0;
        this.close(Minecraft.getInstance().player);
    }

    /** Closes the inventory screen this opened, when it is still the one up. */
    private void close(@Nullable LocalPlayer player) {
        if (this.opened != null && player != null && Minecraft.getInstance().gui.screen() == this.opened) {
            player.closeContainer();
        }
        this.opened = null;
    }

    private int pace() {
        return this.legit ? 4 + this.random.nextInt(5) : 2;
    }
}
