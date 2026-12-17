package com.mentalfrostbyte.mixin.j6hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.item.sort.InventorySort;
import com.mentalfrostbyte.jello.module.impl.item.sort.SortBar;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inventory Sort's buttons above the right edge of a container screen, level with ContainerSearch's field. */
@Mixin(AbstractContainerScreen.class)
abstract class InventorySortScreenMixin extends Screen {
    /** ContainerSearch's field is 14 high and 3 above the panel. */
    @Unique
    private static final int sigmaSort$ABOVE = SortBar.HEIGHT + 3;

    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    @org.spongepowered.asm.mixin.Final
    protected int imageWidth;

    @Unique
    private @Nullable SortBar sigmaSort$bar;

    protected InventorySortScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sigmaSort$init(CallbackInfo ci) {
        this.sigmaSort$bar = null;
        Client client = Client.getInstance();
        InventorySort module = client.moduleManager == null ? null : client.moduleManager.getModuleByClass(InventorySort.class);
        if (module == null || !client.clientMode.isJello()) {
            return;
        }
        SortBar bar = new SortBar(module, (AbstractContainerScreen<?>) (Object) this);
        bar.place(this.leftPos + this.imageWidth, this.topPos - sigmaSort$ABOVE);
        this.sigmaSort$bar = bar;
        this.addRenderableWidget(bar);
    }

    @Inject(method = "extractSlots", at = @At("TAIL"))
    private void sigmaSort$follow(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        // the recipe book moves the panel after init
        if (this.sigmaSort$bar != null) {
            this.sigmaSort$bar.place(this.leftPos + this.imageWidth, this.topPos - sigmaSort$ABOVE);
        }
    }
}
