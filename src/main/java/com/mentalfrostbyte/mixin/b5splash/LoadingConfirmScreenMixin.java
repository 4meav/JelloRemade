package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingScreens;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The server's resource pack question while joining (board L2a): an optional pack gets a third button, Leave (a
 * required one has vanilla's Disconnect), and Esc leaves instead of declining the pack.
 */
@Mixin(ConfirmScreen.class)
public abstract class LoadingConfirmScreenMixin extends Screen {
    protected LoadingConfirmScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void b5splash$escape(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (LoadingScreens.keyPressed(this, event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "addButtons", at = @At("TAIL"))
    private void b5splash$leave(LinearLayout layout, CallbackInfo ci) {
        if (LoadingScreens.wantsLeave(this)) {
            layout.addChild(LoadingScreens.newLeaveButton(this));
        }
    }
}
