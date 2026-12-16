package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Set;
import java.util.TreeSet;

/**
 * Lock inventory and hotbar slots against accidents. A locked slot's item cannot be thrown (Q, Ctrl+Q, dragging it
 * out of the window) or shift-clicked away; it can still be moved by hand and swapped. Press the key over a slot in
 * an inventory screen, or with nothing open to lock the selected hotbar slot. Locked slots show a small padlock.
 * Enforced in mixin.pvpqol.MultiPlayerGameModeMixin.
 */
public class LockSlots extends Module {
    public static final String KEY = "Lock key";
    public static final String LOCKED = "Locked slots";

    private final Set<Integer> locked = new TreeSet<>();
    private String parsedFrom = "";
    private boolean keyWasDown;
    /** The item on the cursor was picked up from a locked slot, so dropping it outside the window is refused. */
    private boolean carriedFromLocked;

    public LockSlots() {
        super(ModuleCategory.PLAYER, "LockSlots", "Lock slots so their items cannot be dropped by accident");
        this.registerSetting(new KeybindSetting(KEY, "Press over a slot (or on the hotbar) to lock or unlock it", "key.keyboard.l"));
        this.registerSetting(new InputSetting(LOCKED, "Locked inventory slot numbers (managed with the key)", ""));
    }

    public static @Nullable LockSlots active() {
        LockSlots module = Client.getInstance().getModule(LockSlots.class);
        return module != null && module.isEnabled() ? module : null;
    }

    private Set<Integer> slots() {
        String raw = this.getStringSettingValueByName(LOCKED);
        if (raw == null) {
            raw = "";
        }
        if (!raw.equals(this.parsedFrom)) {
            this.locked.clear();
            for (String part : raw.split(",")) {
                try {
                    this.locked.add(Integer.parseInt(part.trim()));
                } catch (NumberFormatException ignored) {
                    // not a slot number
                }
            }
            this.parsedFrom = raw;
        }
        return this.locked;
    }

    public boolean isLocked(int inventorySlot) {
        return this.slots().contains(inventorySlot);
    }

    public void toggle(int inventorySlot) {
        Set<Integer> slots = this.slots();
        if (!slots.remove(inventorySlot)) {
            slots.add(inventorySlot);
        }
        StringBuilder raw = new StringBuilder();
        for (int slot : slots) {
            raw.append(raw.isEmpty() ? "" : ",").append(slot);
        }
        this.parsedFrom = raw.toString();
        ((InputSetting) this.getSettingMap().get(LOCKED)).setCurrentValue(this.parsedFrom);
    }

    private boolean isLockedSlot(@Nullable Slot slot) {
        return slot != null && slot.container instanceof Inventory && this.isLocked(slot.getContainerSlot());
    }

    /** True if {@code event} is the lock key. */
    public boolean isLockKey(KeyEvent event) {
        KeybindSetting setting = (KeybindSetting) this.getSettingMap().get(KEY);
        return setting.isBound() && InputConstants.getKey(event).equals(setting.getKey());
    }

    /** The lock key was pressed over {@code hovered} in a container screen. True if it was used. */
    public boolean onScreenKey(KeyEvent event, @Nullable Slot hovered) {
        if (!this.isLockKey(event) || hovered == null || !(hovered.container instanceof Inventory)) {
            return false;
        }
        this.toggle(hovered.getContainerSlot());
        return true;
    }

    /** True if a container click would take a locked slot's item out of the inventory by accident. */
    public boolean blocksClick(AbstractContainerMenu menu, int slotNum, ContainerInput input) {
        if (menu.getCarried().isEmpty()) {
            this.carriedFromLocked = false;
        }
        Slot slot = slotNum >= 0 && slotNum < menu.slots.size() ? menu.slots.get(slotNum) : null;
        boolean lockedItem = this.isLockedSlot(slot) && slot.hasItem();
        switch (input) {
            case THROW:
                return lockedItem || (slotNum == -999 && this.carriedFromLocked);
            case QUICK_MOVE:
                return lockedItem;
            case PICKUP:
                if (slotNum == -999 && this.carriedFromLocked) {
                    return true;
                }
                if (lockedItem && menu.getCarried().isEmpty()) {
                    this.carriedFromLocked = true;
                }
                return false;
            default:
                return false;
        }
    }

    /** True if dropping the selected hotbar item (the drop key) is refused. */
    public boolean blocksHotbarDrop() {
        if (mc.player == null) {
            return false;
        }
        Inventory inventory = mc.player.getInventory();
        return this.isLocked(inventory.getSelectedSlot()) && !inventory.getSelectedItem().isEmpty();
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        if (mc.player == null) {
            return;
        }
        KeybindSetting setting = (KeybindSetting) this.getSettingMap().get(KEY);
        boolean down = setting.isBound() && mc.gui.screen() == null && InputConstants.isKeyDown(setting.getKey().getValue());
        if (down && !this.keyWasDown) {
            this.toggle(mc.player.getInventory().getSelectedSlot());
        }
        this.keyWasDown = down;
    }

    /** A small padlock in the top right corner of the 16x16 slot drawn at GUI {@code (x, y)}. */
    public static void drawLock(GuiGraphicsExtractor graphics, int x, int y) {
        int lx = x + 10;
        int ly = y;
        VanillaUi.draw(graphics, c -> {
            if (VanillaUi.six()) {
                int gold = Ui6Tokens.color("warning");
                c.arc(lx + 2.5F, ly + 3.0F, 2.25F, 1.0F, 270.0F, 180.0F, gold);
                c.roundRect(lx, ly + 3, 5, 4, 1.25F, gold);
                c.circle(lx + 2.5F, ly + 5.0F, 0.75F, KEYHOLE);
                return;
            }
            int gold = 0xFFFFC857;
            c.rect(lx + 1, ly, 3, 1, gold);
            c.rect(lx + 1, ly + 1, 1, 2, gold);
            c.rect(lx + 3, ly + 1, 1, 2, gold);
            c.rect(lx, ly + 3, 5, 4, gold);
            c.rect(lx + 2, ly + 4, 1, 2, KEYHOLE);
        });
    }

    private static final int KEYHOLE = 0xFF3A2A00;

    public static boolean isLockedStack(@Nullable LockSlots module, Inventory inventory, ItemStack stack) {
        if (module == null || stack.isEmpty()) {
            return false;
        }
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i) == stack && module.isLocked(i)) {
                return true;
            }
        }
        return false;
    }
}
