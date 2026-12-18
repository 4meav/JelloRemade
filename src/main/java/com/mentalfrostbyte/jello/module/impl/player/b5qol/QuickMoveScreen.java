package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import net.minecraft.world.inventory.Slot;

/** A container screen as Quick Move sees it (added by its mixin), so a slot widget can hand it the scroll wheel. */
public interface QuickMoveScreen {
    /** True when Quick Move used this scroll over {@code slot}. */
    boolean jello$quickMoveScroll(Slot slot, double scrollY);
}
