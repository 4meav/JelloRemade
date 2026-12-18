package com.mentalfrostbyte.mixin.b5screens;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.DeathRecapScreen;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.screens.DeathScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Death Recap (board 04): while its card covers the death screen, vanilla's title, cause and score lines are neither drawn
 * nor clickable; the card draws the title and score in the Jello face and says the cause itself.
 */
@Mixin(DeathScreen.class)
public abstract class DeathScreenMixin {
    @WrapWithCondition(method = {"extractRenderState", "mouseClicked"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/DeathScreen;visitText(Lnet/minecraft/client/gui/ActiveTextCollector;)V"))
    private boolean sigma$recapCoversText(DeathScreen screen, ActiveTextCollector output) {
        return !DeathRecapScreen.covers(screen);
    }
}
