package com.mentalfrostbyte.jello.module.impl.player.qol;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventMouse;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Item tooltips taller than the screen scroll with the mouse wheel. The tooltip starts at the top; the offset resets
 * when the hovered item changes. The shift is applied to the tooltip position by
 * mixin.pvpqol.DefaultTooltipPositionerMixin.
 */
public class ScrollableTooltips extends Module {
    public static final String SPEED = "Scroll speed";

    private static final long STALE_MS = 150L;

    /** Pixels the tooltip is moved down from fully scrolled to the bottom; MAX_VALUE until positioned (= top). */
    private int offset = Integer.MAX_VALUE;
    private int overflow;
    private long overflowAtMs;
    private Slot hoveredSlot;
    private ItemStack hoveredStack = ItemStack.EMPTY;

    public ScrollableTooltips() {
        super(ModuleCategory.GUI, "ScrollableTooltips", "Scroll long item tooltips with the mouse wheel");
        this.registerSetting(new NumberSetting<Integer>(SPEED, "Pixels per wheel step", 18, 4, 60, 2));
    }

    public static @Nullable ScrollableTooltips active() {
        ScrollableTooltips module = Client.getInstance().getModule(ScrollableTooltips.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** Called every frame a container screen draws its tooltip: resets the scroll when the hovered item changed. */
    public void hover(@Nullable Slot slot) {
        ItemStack stack = slot != null ? slot.getItem() : ItemStack.EMPTY;
        if (slot != this.hoveredSlot || !ItemStack.matches(stack, this.hoveredStack)) {
            this.hoveredSlot = slot;
            this.hoveredStack = stack.copy();
            this.offset = Integer.MAX_VALUE;
        }
    }

    /**
     * The y shift for a tooltip whose vanilla position is {@code y}: 0 unless its top is cut off above the screen,
     * else how far it is moved down (up to the point where its top is 8 px from the screen's edge).
     */
    public int shift(int y) {
        int hidden = 8 - y;
        if (hidden <= 0) {
            this.overflow = 0;
            return 0;
        }
        this.overflow = hidden;
        this.overflowAtMs = System.currentTimeMillis();
        this.offset = Math.max(0, Math.min(this.offset, hidden));
        return this.offset;
    }

    @EventTarget
    public void onMouse(EventMouse event) {
        if (event.getScroll() == 0.0 || !(mc.gui.screen() instanceof AbstractContainerScreen<?>)) {
            return;
        }
        if (this.overflow <= 0 || System.currentTimeMillis() - this.overflowAtMs > STALE_MS) {
            return;
        }

        int step = Math.round(this.getNumberValueBySettingName(SPEED));
        int current = Math.min(this.offset, this.overflow);
        // Wheel down shows what is further down the tooltip: it moves up, so the offset shrinks.
        this.offset = Math.max(0, Math.min(this.overflow, current + (event.getScroll() > 0.0 ? step : -step)));
        event.cancelled = true;
    }
}
