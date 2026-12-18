package com.mentalfrostbyte.mixin.b5world;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mentalfrostbyte.jello.atlas.ui.AtlasScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.MapsHolder;
import com.mentalfrostbyte.jello.module.impl.world.b5.PortalLinker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Portal Linker: the maps key over the game opens the map holder, which becomes the Atlas; while the card shows, the
 * Atlas then opens on the portal's exit point. Seen either as the holder or as the Atlas it became, so the order of the
 * screen-swap hooks doesn't matter; with another screen open it was not the maps key.
 */
@Mixin(Gui.class)
public abstract class GuiPortalLinkerMixin {
    @Inject(method = "setScreen", at = @At("HEAD"))
    private void jello$portalLinkerMapsKey(Screen screen, CallbackInfo ci, @Share("mapsKey") LocalBooleanRef mapsKey) {
        mapsKey.set(((Gui) (Object) this).screen() == null && (screen instanceof MapsHolder || screen instanceof AtlasScreen));
    }

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void jello$portalLinkerShowExit(Screen screen, CallbackInfo ci, @Share("mapsKey") LocalBooleanRef mapsKey) {
        Screen now = ((Gui) (Object) this).screen();
        if (mapsKey.get() && now instanceof AtlasScreen) {
            PortalLinker.onMapsKey(now);
        }
    }
}
