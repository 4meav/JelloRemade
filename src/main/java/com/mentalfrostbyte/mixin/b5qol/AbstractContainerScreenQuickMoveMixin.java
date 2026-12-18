package com.mentalfrostbyte.mixin.b5qol;

import com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMove;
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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quick Move's hooks into container screens: the screen's own click goes in, so every screen keeps its handling. */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenQuickMoveMixin<T extends AbstractContainerMenu> extends Screen {
    @Shadow
    @Final
    protected T menu;

    protected AbstractContainerScreenQuickMoveMixin(Component title) {
        super(title);
    }

    @Shadow
    private @Nullable Slot getHoveredSlot(double x, double y) {
        throw new AssertionError();
    }

    @Shadow
    protected abstract void slotClicked(Slot slot, int slotId, int buttonNum, ContainerInput containerInput);

    private QuickMove.Clicker jello$clicker() {
        return (slot, slotId, button, input) -> this.slotClicked(slot, slotId, button, input);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null && quickMove.onClick(this.menu, this.getHoveredSlot(event.x(), event.y()), event, this.jello$clicker())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseDragged", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveDrag(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null && quickMove.onDrag(this.menu, this.getHoveredSlot(event.x(), event.y()), event, this.jello$clicker())) {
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

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveScroll(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        QuickMove quickMove = QuickMove.active((AbstractContainerScreen<?>) (Object) this);
        if (quickMove != null && quickMove.onScroll(this.menu, this.getHoveredSlot(x, y), scrollY, this.jello$clicker())) {
            cir.setReturnValue(true);
        }
    }
}
