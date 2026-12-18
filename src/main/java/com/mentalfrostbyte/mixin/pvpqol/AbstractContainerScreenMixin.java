package com.mentalfrostbyte.mixin.pvpqol;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.player.qol.InventorySearch;
import com.mentalfrostbyte.jello.module.impl.player.qol.LockSlots;
import com.mentalfrostbyte.jello.module.impl.player.qol.ScrollableTooltips;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

/**
 * InventorySearch (box, dimming), LockSlots (lock key, padlocks) and ScrollableTooltips (reset on a new item) in
 * every container screen. The search box is skipped in the creative inventory, which has its own. In 26.4.1 the slots
 * are widgets drawn at screen positions, outside the panel's translation, so the slot marks add the panel's corner.
 */
@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenMixin extends Screen {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    protected int imageWidth;
    @Shadow
    protected abstract @Nullable SlotWidget getHoveredSlot();
    @Shadow
    @Final
    protected AbstractContainerMenu menu;

    @Unique
    private @Nullable EditBox sigmaPvpQol$search;

    protected AbstractContainerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sigmaPvpQol$addSearch(CallbackInfo ci) {
        // init() runs again on resize; keep what was typed.
        String previous = this.sigmaPvpQol$search != null ? this.sigmaPvpQol$search.getValue() : "";
        this.sigmaPvpQol$search = null;
        if (InventorySearch.active() == null || (Object) this instanceof CreativeModeInventoryScreen) {
            return;
        }

        EditBox box = new EditBox(this.font, this.leftPos + this.imageWidth - 100, this.topPos - 16, 100, 12, Component.literal(JelloText.t("mixin.containerSearch.name", "Search")));
        box.setHint(Component.literal(JelloText.t("mixin.containerSearch.hint", "Search...")));
        box.setMaxLength(48);
        box.setValue(previous);
        this.sigmaPvpQol$search = box;
        this.addRenderableWidget(box);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void sigmaPvpQol$keys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        EditBox box = this.sigmaPvpQol$search;
        if (box != null && box.isFocused()) {
            // Typing: no hotbar keys, no inventory key, no drop key. Escape leaves the box first.
            if (event.isEscape()) {
                this.setFocused(null);
            } else {
                box.keyPressed(event);
            }
            cir.setReturnValue(true);
            return;
        }

        LockSlots locks = LockSlots.active();
        if (locks != null && locks.onScreenKey(event, this.sigmaPvpQol$hovered())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"))
    private void sigmaPvpQol$unfocus(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        EditBox box = this.sigmaPvpQol$search;
        if (box != null && box.isFocused() && !box.isMouseOver(event.x(), event.y())) {
            this.setFocused(null);
        }
    }

    @Inject(method = "extractSlots", at = @At("TAIL"))
    private void sigmaPvpQol$dimAndLock(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        ScrollableTooltips tooltips = ScrollableTooltips.active();
        if (tooltips != null) {
            // Resets the scroll on a new item (26.3 did this where the tooltip was drawn; slot widgets draw it now).
            Slot hovered = this.sigmaPvpQol$hovered();
            tooltips.hover(hovered != null && hovered.hasItem() ? hovered : null);
        }

        EditBox box = this.sigmaPvpQol$search;
        if (box != null) {
            // Follows the screen (the recipe book moves it after init) and the module's state.
            box.setX(this.leftPos + this.imageWidth - 100);
            box.setY(this.topPos - 16);
            box.setVisible(InventorySearch.active() != null);
            if (!box.isVisible()) {
                box = null;
            }
        }
        String query = box != null ? box.getValue().trim().toLowerCase(Locale.ROOT) : "";
        LockSlots locks = LockSlots.active();
        if (query.isEmpty() && locks == null) {
            return;
        }

        graphics.nextStratum();
        graphics.pose().pushMatrix();
        graphics.pose().translate(this.leftPos, this.topPos);
        for (Slot slot : this.menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (!query.isEmpty() && !stack.isEmpty() && !InventorySearch.matches(stack, query)) {
                graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xB0101010);
            }
            if (locks != null && slot.container instanceof Inventory && !stack.isEmpty() && locks.isLocked(slot.getContainerSlot())) {
                LockSlots.drawLock(graphics, slot.x, slot.y);
            }
        }
        graphics.pose().popMatrix();
    }

    @Unique
    private @Nullable Slot sigmaPvpQol$hovered() {
        SlotWidget widget = this.getHoveredSlot();
        return widget == null ? null : widget.slot();
    }
}
