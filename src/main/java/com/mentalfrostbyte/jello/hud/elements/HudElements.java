package com.mentalfrostbyte.jello.hud.elements;

import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.WatermarkHudElement;

/** M6's own C8 elements that are not modules (P1). All start hidden; the HUD editor shows them. */
public final class HudElements {
    private HudElements() {
    }

    public static void register() {
        HudRegistry.register(new WatermarkHudElement());
        HudRegistry.register(new PotionTimersElement());
        HudRegistry.register(new PlayerRadarElement());
        HudRegistry.register(new ArmorElement());
        HudRegistry.register(new InventoryElement());
        HudRegistry.register(new TextElement());
    }
}
