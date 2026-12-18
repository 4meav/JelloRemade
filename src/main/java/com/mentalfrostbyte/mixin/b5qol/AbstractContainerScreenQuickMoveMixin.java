package com.mentalfrostbyte.mixin.b5qol;

import com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMove;
import com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMoveScreen;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Quick Move's hooks into container screens: the screen's own click goes in, so every screen keeps its handling. The
 * scroll wheel arrives through the slot widget ({@code SlotWidgetQuickMoveMixin}).
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenQuickMoveMixin<T extends AbstractContainerMenu> extends Screen implements QuickMoveScreen {
    @Shadow
    @Final
    protected T menu;

    @Shadow
    @Final
    private List<SlotGroup> slotGroups;

    protected AbstractContainerScreenQuickMoveMixin(Component title) {
        super(title);
    }

    @Shadow
    protected abstract @Nullable SlotWidget getHoveredSlot();

    @Shadow
    protected abstract void slotClicked(@Nullable SlotWidget widget, int slotId, int buttonNum, ContainerInput containerInput);

    /** The slot under the mouse (the screen reads the mouse itself). */
    @Unique
    private @Nullable Slot jello$hovered() {
        SlotWidget widget = this.getHoveredSlot();
        return widget == null ? null : widget.slot();
    }

    @Unique
    private @Nullable SlotWidget jello$widget(Slot slot) {
        for (SlotGroup group : this.slotGroups) {
            for (SlotWidget widget : group.children()) {
                if (widget.slot() == slot) {
                    return widget;
                }
            }
        }
        return null;
    }

    @Unique
    private QuickMove.Clicker jello$clicker() {
        return (slot, slotId, button, input) -> this.slotClicked(this.jello$widget(slot), slotId, button, input);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null && quickMove.onClick(this.menu, this.jello$hovered(), event, this.jello$clicker())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveDrag(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null && quickMove.onDrag(this.menu, this.jello$hovered(), event, this.jello$clicker())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"))
    private void jello$quickMoveRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null) {
            quickMove.onRelease();
        }
    }

    @Override
    public boolean jello$quickMoveScroll(Slot slot, double scrollY) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        return quickMove != null && quickMove.onScroll(this.menu, slot, scrollY, this.jello$clicker());
    }
}
