package com.mentalfrostbyte.jello.gui.impl.jello.ux.pill;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;

import java.util.UUID;

/**
 * Totem pops as pill popups, from the shared {@link TotemPops} source (which counts pops whether or not any module
 * is on); gated by the {@code pillTotems} switch in {@code ux.json}. Module toggles are polled by the pill itself.
 */
public final class PillEvents implements TotemPops.Listener {
    public static final PillEvents INSTANCE = new PillEvents();

    private PillEvents() {
    }

    public static void register() {
        TotemPops.addListener(INSTANCE);
    }

    @Override
    public void onPop(TotemPops.Pop pop) {
        if (!UxRender.jello() || !UxStore.pillTotems()) {
            return;
        }
        String name = pop.self() ? "You" : pop.name();
        StatusPill.post(UxIcons.SHIELD, name + " popped a totem", pop.count() == 1 ? "First pop" : pop.count() + " pops",
                pop.self() ? UxRender.RED : UxRender.ORANGE, 2600L);
    }

    @Override
    public void onDeath(UUID id, String name, int pops, boolean self) {
        if (!UxRender.jello() || !UxStore.pillTotems()) {
            return;
        }
        StatusPill.post(UxIcons.CROSS, (self ? "You" : name) + " died", "after " + pops + (pops == 1 ? " pop" : " pops"),
                UxRender.RED, 2600L);
    }
}
