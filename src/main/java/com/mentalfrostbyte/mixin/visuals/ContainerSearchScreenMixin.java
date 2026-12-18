package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.containersearch.ContainerFinder;
import com.mentalfrostbyte.jello.containersearch.SearchBar;
import com.mentalfrostbyte.jello.containersearch.SearchText;
import com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch;
import com.mentalfrostbyte.jello.module.impl.player.qol.InventorySearch;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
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

/**
 * ContainerSearch in every container screen except the creative inventory (which has its own search): the
 * {@link SearchBar} above the panel's left edge, slot dimming and match outlines, Ctrl+F and Esc, the bar's menu, and
 * tying the screen to the block it opened for ({@link ContainerCache}). Keys reach the bar only while it is focused;
 * otherwise the inventory gets them as usual (E closes, 1-9 swap, Q drops). Jello and Jello Legit only. Where Jello
 * Legit's InventorySearch is on, it keeps its own box and this one stays out of the way.
 */
@Mixin(AbstractContainerScreen.class)
abstract class ContainerSearchScreenMixin extends Screen {
    @Unique
    private static final int sigmaSearch$GAP = 3;

    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    @Final
    protected AbstractContainerMenu menu;

    @Unique
    private @Nullable SearchBar sigmaSearch$bar;

    protected ContainerSearchScreenMixin(Component title) {
        super(title);
    }

    @Unique
    private static boolean sigmaSearch$wanted() {
        return ContainerSearch.active() != null && Client.getInstance().clientMode.isJello() && InventorySearch.active() == null;
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void sigmaSearch$init(CallbackInfo ci) {
        if (ContainerCache.recording()) {
            ContainerCache.onScreenInit((AbstractContainerScreen<?>) (Object) this);
        }

        // init() runs again on resize; keep what was typed.
        String previous = this.sigmaSearch$bar != null ? this.sigmaSearch$bar.getValue() : "";
        this.sigmaSearch$bar = null;
        if (!sigmaSearch$wanted() || (Object) this instanceof CreativeModeInventoryScreen) {
            return;
        }

        SearchBar bar = new SearchBar(this.font, this.leftPos, this.topPos - SearchBar.HEIGHT - sigmaSearch$GAP);
        bar.setValue(previous);
        this.sigmaSearch$bar = bar;
        this.addRenderableWidget(bar);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void sigmaSearch$keys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        SearchBar bar = this.sigmaSearch$bar;
        if (bar == null || !bar.isVisible()) {
            return;
        }

        if (bar.isFocused()) {
            if (event.isEscape()) {
                // Esc clears the search (and leaves the field); a second Esc closes the screen.
                bar.setValue("");
                bar.menuOpen = false;
                this.setFocused(null);
            } else if (event.key() == InputConstants.KEY_RETURN) {
                this.setFocused(null);
            } else {
                bar.keyPressed(event);
            }
            // Typing: no inventory key, no hotbar keys, no drop key.
            cir.setReturnValue(true);
            return;
        }

        if (event.key() == InputConstants.KEY_F && event.hasControlDown()) {
            bar.menuOpen = false;
            this.setFocused(bar);
            bar.setFocused(true);
            cir.setReturnValue(true);
        } else if (event.isEscape() && bar.menuOpen) {
            bar.menuOpen = false;
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void sigmaSearch$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        SearchBar bar = this.sigmaSearch$bar;
        if (bar == null || !bar.isVisible()) {
            return;
        }

        if (bar.menuOpen) {
            int row = bar.menuRowAt(event.x(), event.y());
            boolean onButton = bar.overMenuButton(event.x(), event.y());
            bar.menuOpen = false;
            if (row == 0) {
                String query = bar.getValue();
                if (!SearchText.normalize(query).isEmpty()) {
                    this.onClose();
                    ContainerFinder.findAndReport(query);
                }
            } else if (row == 1) {
                bar.setValue("");
                this.setFocused(null);
            }
            if (row >= 0 || onButton) {
                cir.setReturnValue(true);
                return;
            }
        } else if (bar.overMenuButton(event.x(), event.y())) {
            bar.menuOpen = true;
            cir.setReturnValue(true);
            return;
        }

        if (bar.isFocused() && !bar.isMouseOver(event.x(), event.y())) {
            this.setFocused(null);
        }
    }

    @Inject(method = "extractSlots", at = @At("TAIL"))
    private void sigmaSearch$slots(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        SearchBar bar = this.sigmaSearch$bar;
        if (bar == null) {
            return;
        }
        // Follows the screen (the recipe book moves it after init) and the module's state.
        bar.setX(this.leftPos);
        bar.setY(this.topPos - SearchBar.HEIGHT - sigmaSearch$GAP);
        bar.setVisible(sigmaSearch$wanted());
        if (!bar.isVisible()) {
            bar.menuOpen = false;
            return;
        }

        String query = SearchText.normalize(bar.getValue());
        if (!query.isEmpty()) {
            graphics.nextStratum();
            // 26.4.1 draws the slots outside the panel's translation; the marks use panel coordinates.
            graphics.pose().pushMatrix();
            graphics.pose().translate(this.leftPos, this.topPos);
            for (Slot slot : this.menu.slots) {
                if (!slot.isActive()) {
                    continue;
                }
                ItemStack stack = slot.getItem();
                if (stack.isEmpty()) {
                    continue;
                }
                SearchText.Match match = SearchText.match(stack, query);
                int x = slot.x;
                int y = slot.y;
                if (match == SearchText.Match.NONE) {
                    graphics.fill(x, y, x + 16, y + 16, 0xB0181C22);
                    continue;
                }
                int accent = SearchBar.ACCENT;
                // Soft outline: a faint outer ring, a stronger inner one.
                sigmaSearch$ring(graphics, x - 2, y - 2, 20, 0x40000000 | accent);
                sigmaSearch$ring(graphics, x - 1, y - 1, 18, 0xD0000000 | accent);
                if (match == SearchText.Match.INSIDE) {
                    // Inside a shulker box: a small corner mark.
                    graphics.fill(x + 12, y, x + 16, y + 1, 0xFF000000 | accent);
                    graphics.fill(x + 15, y, x + 16, y + 4, 0xFF000000 | accent);
                }
            }
            graphics.pose().popMatrix();
        }

        bar.menuHover = bar.menuRowAt(graphics.mouseX(), graphics.mouseY());
        if (bar.menuOpen) {
            graphics.nextStratum();
            bar.drawMenu(graphics, !query.isEmpty());
        }
    }

    @Unique
    private static void sigmaSearch$ring(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
        graphics.fill(x, y, x + size, y + 1, color);
        graphics.fill(x, y + size - 1, x + size, y + size, color);
        graphics.fill(x, y + 1, x + 1, y + size - 1, color);
        graphics.fill(x + size - 1, y + 1, x + size, y + size - 1, color);
    }
}
