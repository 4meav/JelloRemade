package com.mentalfrostbyte.mixin.menus;

import com.mentalfrostbyte.jello.gui.ui6.vanilla.JelloButton;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Upstream's patched {@code DisconnectedScreen}: a 200 wide "Reconnect" button under the back button when
 * AutoReconnect's "Reconnect button" setting is on. 26.3 stacks its buttons in a {@link LinearLayout}, so the button is
 * the layout's last child instead of an absolute {@code y + 25}. The label and active state follow AutoReconnect every
 * tick (its countdown reads "Reconnect (4)").
 *
 * <p>Minecraft's own buttons here ("Back to server list", "Back to title screen", and the report buttons some servers
 * add) are built as {@link JelloButton}s too, so every button on the screen looks the same: UI 6 in Jello 6, vanilla in
 * Jello 5. Two of them are built inside {@code init}'s lambdas, hence the extra targets.
 */
@Mixin(DisconnectedScreen.class)
public abstract class DisconnectedScreenMixin extends Screen {
    @Shadow
    @Final
    private LinearLayout layout;

    @Unique
    private Button sigma$reconnectButton;

    protected DisconnectedScreenMixin(Component title) {
        super(title);
    }

    @WrapOperation(method = {"init", "lambda$init$0", "lambda$init$1"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/Button$Builder;build()Lnet/minecraft/client/gui/components/Button;"))
    private Button sigma$jelloStyleButton(Button.Builder builder, Operation<Button> original) {
        ButtonBuilderAccessor b = (ButtonBuilderAccessor) builder;
        return new JelloButton(0, 0, b.sigma$width(), b.sigma$height(), b.sigma$message(), b.sigma$onPress());
    }

    @Inject(method = "init", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/LinearLayout;arrangeElements()V"))
    private void sigma$addReconnectButton(CallbackInfo ci) {
        this.sigma$reconnectButton = null;
        if (AutoReconnect.showReconnectButton()) {
            DisconnectedScreen self = (DisconnectedScreen) (Object) this;
            this.sigma$reconnectButton = new JelloButton(0, 0, 200, 20,
                    Component.literal(AutoReconnect.getReconnectButtonLabel()), button -> AutoReconnect.reconnect(self));
            this.sigma$reconnectButton.active = AutoReconnect.canReconnect();
            this.layout.addChild(this.sigma$reconnectButton);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.sigma$reconnectButton != null) {
            this.sigma$reconnectButton.setMessage(Component.literal(AutoReconnect.getReconnectButtonLabel()));
            this.sigma$reconnectButton.active = AutoReconnect.canReconnect();
        }
    }
}
