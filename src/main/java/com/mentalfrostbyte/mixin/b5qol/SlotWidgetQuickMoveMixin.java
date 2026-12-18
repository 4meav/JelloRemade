package com.mentalfrostbyte.mixin.b5qol;

import com.mentalfrostbyte.jello.module.impl.player.b5qol.QuickMoveScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Quick Move's scroll wheel: since 26.4.1 the wheel over a slot goes to its slot widget, so the hook sits here. */
@Mixin(SlotWidget.class)
public abstract class SlotWidgetQuickMoveMixin {
    @Shadow
    public abstract Slot slot();

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void jello$quickMoveScroll(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (Minecraft.getInstance().gui.screen() instanceof QuickMoveScreen screen && screen.jello$quickMoveScroll(this.slot(), scrollY)) {
            cir.setReturnValue(true);
        }
    }
}
