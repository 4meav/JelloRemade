package com.mentalfrostbyte.mixin.b5screens;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.MerchantView;
import com.mentalfrostbyte.jello.gui.impl.jello.b5screens.TradeFinderPanel;
import net.minecraft.client.gui.components.ScrollableLayout;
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
 * Since 26.4.1 the screen places its slots, trade list and scroll bar from {@code leftPos} and its background from the
 * screen's width, both worked out from the width in {@code repositionElements}: both see a narrower screen, by an amount
 * decided once per layout ({@link #init} runs that layout the first time as well).
 */
@Mixin(MerchantScreen.class)
public abstract class MerchantScreenMixin extends AbstractContainerScreen<MerchantMenu> implements MerchantView {
    @Shadow
    private ScrollableLayout tradeArea;

    @Unique
    private int sigma$shift;

    private MerchantScreenMixin(MerchantMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 276, 166);
    }

    /**
     * 26.4.1 lays a screen out with {@code repositionElements} only from its second layout on (a resize): the first is
     * {@code init} alone, which the trade screen inherits and which centres it. Lay it out the trade screen's way, narrowed,
     * the first time too. (Adds the override; the trade screen has none.)
     */
    @Override
    protected void init() {
        super.init();
        this.repositionElements();
    }

    @Inject(method = "repositionElements", at = @At("HEAD"))
    private void sigma$makeRoomForTradeFinder(CallbackInfo ci) {
        this.sigma$shift = TradeFinderPanel.shift(this.width);
    }

    @ModifyExpressionValue(method = {"repositionElements", "extractBackground"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/screens/inventory/MerchantScreen;width:I", opcode = Opcodes.GETFIELD))
    private int sigma$narrowForTradeFinder(int width) {
        return width - 2 * this.sigma$shift;
    }

    @Override
    public int sigma$shift() {
        return this.sigma$shift;
    }

    @Override
    public ScrollableLayout sigma$tradeArea() {
        return this.tradeArea;
    }
}
