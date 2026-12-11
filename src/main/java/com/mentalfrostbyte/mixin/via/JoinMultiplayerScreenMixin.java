package com.mentalfrostbyte.mixin.via;

import com.mentalfrostbyte.jello.gui.impl.jello.via.JelloPortal;
import com.mentalfrostbyte.jello.gui.impl.jello.via.JelloPortalHost;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the Jello Portal (version slider) to the multiplayer screen's header in Jello mode while ViaFabricPlus is
 * present (lane VIA; upstream replaced the whole screen with {@code JelloPortalScreen}). Only adds widgets and moves
 * the title: ViaFabricPlus' own mixins on this screen ({@code repositionElements} RETURN for its button,
 * {@code directJoinCallback}/{@code editServerCallback} for per-server versions) are untouched, and the portal steps
 * around its button whatever order the two injections run in (re-laid out every tick).
 */
@Mixin(JoinMultiplayerScreen.class)
abstract class JoinMultiplayerScreenMixin extends Screen implements JelloPortalHost {
    @Shadow
    protected ServerSelectionList serverSelectionList;
    @Shadow
    @Final
    private HeaderAndFooterLayout layout;

    @Unique
    private @Nullable JelloPortal sigmaVia$portal;

    protected JoinMultiplayerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sigmaVia$attachPortal(CallbackInfo ci) {
        this.sigmaVia$portal = JelloPortal.attach(this.font, widget -> this.addRenderableWidget(widget));
        this.sigmaVia$layoutPortal();
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void sigmaVia$relayoutPortal(CallbackInfo ci) {
        this.sigmaVia$layoutPortal();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaVia$tickPortal(CallbackInfo ci) {
        JelloPortal portal = this.sigmaVia$portal;
        if (portal == null) {
            return;
        }
        portal.tick(this.serverSelectionList != null
                && this.serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry
                ? entry.getServerData() : null);
        this.sigmaVia$layoutPortal();
    }

    @Unique
    private void sigmaVia$layoutPortal() {
        JelloPortal portal = this.sigmaVia$portal;
        if (portal != null) {
            portal.layout(this.width, this.layout.getHeaderHeight(), this.title, this.children());
        }
    }

    @Override
    public @Nullable JelloPortal sigmaVia$getPortal() {
        return this.sigmaVia$portal;
    }
}
