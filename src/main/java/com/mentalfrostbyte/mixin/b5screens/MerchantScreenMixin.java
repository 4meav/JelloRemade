package com.mentalfrostbyte.mixin.b5screens;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.MerchantView;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.TradeFinderPanel;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MerchantMenu;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Trade Finder (board 06): moves vanilla's trade screen left so that it and the panel beside it sit in the middle together.
 * The screen places its trade rows, background and scroll bar from the screen's width and its slots from {@code leftPos};
 * both are moved by the same amount, decided once per {@code init}.
 */
@Mixin(MerchantScreen.class)
public abstract class MerchantScreenMixin extends AbstractContainerScreen<MerchantMenu> implements MerchantView {
    @Shadow
    private int scrollOff;

    @Unique
    private int sigma$shift;

    private MerchantScreenMixin(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 276, 166);
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void sigma$makeRoomForTradeFinder(CallbackInfo ci) {
        this.sigma$shift = TradeFinderPanel.shift(this.width);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sigma$moveSlotsForTradeFinder(CallbackInfo ci) {
        this.leftPos -= this.sigma$shift;
    }

    @ModifyExpressionValue(method = {"init", "extractBackground", "extractContents", "mouseClicked"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/screens/inventory/MerchantScreen;width:I", opcode = Opcodes.GETFIELD))
    private int sigma$narrowForTradeFinder(int width) {
        return width - 2 * this.sigma$shift;
    }

    @Override
    public int sigma$shift() {
        return this.sigma$shift;
    }

    @Override
    public int sigma$scrollOff() {
        return this.scrollOff;
    }
}
