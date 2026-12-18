package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Quick Move: fewer clicks in inventories. Shift-drag across slots moves each one over, the wheel moves one item at a
 * time (down: to the other side, up: into the stack under the mouse), and ctrl+shift click moves every stack of that kind.
 * Only clicks a player could make, sent through the screen like its own; called from the container screen mixin.
 */
public class QuickMove extends Module {
    /** The screen's own click, so creative and other screens keep their handling. */
    @FunctionalInterface
    public interface Clicker {
        void click(Slot slot, int slotId, int button, ContainerInput input);
    }

    public final BooleanSetting shiftDrag;
    public final BooleanSetting wheel;
    public final BooleanSetting allOfKind;
    private final Set<Integer> dragged = new HashSet<>();
    private boolean dragging;

    public QuickMove() {
        super(ModuleCategory.ITEM, "QuickMove", "Fewer clicks in inventories: shift-drag across slots, the wheel moves one item, ctrl+shift click moves all of a kind");
        this.registerSetting(this.shiftDrag = new BooleanSetting("Shift drag", "Hold shift and drag across slots to move each one over", true));
        this.registerSetting(this.wheel = new BooleanSetting("Scroll wheel", "Scroll down over a stack to move one item over, up to pull one in", true));
        this.registerSetting(this.allOfKind = new BooleanSetting("Move all of a kind", "Ctrl+shift click moves every stack of that item", true));
    }

    /** The module when it is on and the screen is one it handles, else null. */
    public static @Nullable QuickMove active(AbstractContainerScreen<?> screen) {
        if (Client.getInstance().moduleManager == null || screen instanceof CreativeModeInventoryScreen) {
            return null;
        }
        Module module = Client.getInstance().moduleManager.getModuleMap().get(QuickMove.class);
        return module instanceof QuickMove quickMove && quickMove.isEnabled() ? quickMove : null;
    }

    /** True when the click was Quick Move's and the screen should not handle it. */
    public boolean onClick(AbstractContainerMenu menu, @Nullable Slot slot, MouseButtonEvent event, Clicker clicker) {
        this.dragging = false;
        this.dragged.clear();
        if (event.button() != 0 || slot == null || !menu.getCarried().isEmpty() || !event.hasShiftDown()) {
            return false;
        }
        if (event.hasControlDown() && this.allOfKind.getCurrentValue()) {
            List<QuickMoveLogic.SlotInfo> infos = infos(menu);
            int from = menu.slots.indexOf(slot);
            for (int index : QuickMoveLogic.sameKind(infos, from)) {
                Slot each = menu.slots.get(index);
                clicker.click(each, each.index, 0, ContainerInput.QUICK_MOVE);
            }
            return true;
        }
        if (this.shiftDrag.getCurrentValue()) {
            // the screen moves the first slot; the drag does the rest
            this.dragging = true;
            this.dragged.add(slot.index);
        }
        return false;
    }

    public boolean onDrag(AbstractContainerMenu menu, @Nullable Slot slot, MouseButtonEvent event, Clicker clicker) {
        if (!this.dragging || event.button() != 0 || !event.hasShiftDown() || !menu.getCarried().isEmpty()) {
            return false;
        }
        if (slot != null && slot.hasItem() && !(slot instanceof ResultSlot) && this.dragged.add(slot.index)) {
            clicker.click(slot, slot.index, 0, ContainerInput.QUICK_MOVE);
        }
        return true;
    }

    public void onRelease() {
        this.dragging = false;
        this.dragged.clear();
    }

    public boolean onScroll(AbstractContainerMenu menu, @Nullable Slot slot, double scrollY, Clicker clicker) {
        if (!this.wheel.getCurrentValue() || slot == null || !slot.hasItem() || !menu.getCarried().isEmpty() || scrollY == 0.0) {
            return false;
        }
        List<QuickMoveLogic.SlotInfo> infos = infos(menu);
        int here = menu.slots.indexOf(slot);
        if (scrollY < 0.0) {
            int to = QuickMoveLogic.targetForOne(infos, here);
            if (to >= 0) {
                moveOne(menu, slot, menu.slots.get(to), clicker);
            }
        } else {
            int from = QuickMoveLogic.sourceForOne(infos, here);
            if (from >= 0) {
                moveOne(menu, menu.slots.get(from), slot, clicker);
            }
        }
        return true;
    }

    /** Pick the stack up, drop one with a right click, put the rest back. */
    private static void moveOne(AbstractContainerMenu menu, Slot from, Slot to, Clicker clicker) {
        boolean single = from.getItem().getCount() == 1;
        clicker.click(from, from.index, 0, ContainerInput.PICKUP);
        clicker.click(to, to.index, single ? 0 : 1, ContainerInput.PICKUP);
        if (!single && !menu.getCarried().isEmpty()) {
            clicker.click(from, from.index, 0, ContainerInput.PICKUP);
        }
    }

    /** Side 0: the container (or the main inventory without one); side 1: your inventory (or the hotbar). */
    static List<QuickMoveLogic.SlotInfo> infos(AbstractContainerMenu menu) {
        boolean container = menu.slots.stream().anyMatch(s -> !(s.container instanceof Inventory) && !(s instanceof ResultSlot)
                && s.container.getContainerSize() > 4);
        List<QuickMoveLogic.SlotInfo> infos = new ArrayList<>();
        for (Slot slot : menu.slots) {
            int side;
            if (slot instanceof ResultSlot || !slot.isActive()) {
                side = -1;
            } else if (slot.container instanceof Inventory) {
                int i = slot.getContainerSlot();
                side = container ? (i < 36 ? 1 : -1) : i < 9 ? 1 : i < 36 ? 0 : -1;
            } else {
                side = container ? 0 : -1;
            }
            ItemStack stack = slot.getItem();
            infos.add(new QuickMoveLogic.SlotInfo(side, stack.isEmpty() ? null : Integer.toString(ItemStack.hashItemAndComponents(stack)),
                    stack.getCount(), Math.min(slot.getMaxStackSize(stack), stack.isEmpty() ? 64 : stack.getMaxStackSize())));
        }
        return infos;
    }
}
