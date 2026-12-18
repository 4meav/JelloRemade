package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingScreens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** L6's Edit proxy button (b5-proxy's board 06): one more button when a join failed at a proxy that is still saved. */
@Mixin(DisconnectedScreen.class)
public abstract class LoadingDisconnectedScreenMixin extends Screen {
    @Shadow
    @Final
    private LinearLayout layout;

    protected LoadingDisconnectedScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"))
    private void b5splash$editProxy(CallbackInfo ci) {
        Button edit = LoadingScreens.newEditProxyButton(this);
        if (edit != null) {
            this.layout.addChild(edit);
        }
    }
}
