package com.mentalfrostbyte.compat;

import java.util.function.Function;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * 26.4 (CR-B5-MC): Fabric's {@code HudElement} became {@code extractRenderState(GuiGraphicsExtractor)} (plus an
 * {@code update(DeltaTracker)} that runs first). This keeps 26.3-style {@code (graphics, deltaTracker)} elements working:
 * same static methods as {@link HudElementRegistry}, and the delta tracker is the game's, as in 26.3. The MC 26.4.1
 * codemod ({@code tools/mc264/codemod.py}) renames {@code HudElementRegistry.} calls to {@code HudCompat.}.
 */
public final class HudCompat {
    private HudCompat() {
    }

    /** A 26.3 Fabric HUD element. */
    @FunctionalInterface
    public interface Element {
        void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);
    }

    public static HudElement wrap(Element element) {
        return graphics -> element.extractRenderState(graphics, Minecraft.getInstance().getDeltaTracker());
    }

    public static Element unwrap(HudElement element) {
        return (graphics, deltaTracker) -> element.extractRenderState(graphics);
    }

    public static void addFirst(Identifier id, Element element) {
        HudElementRegistry.addFirst(id, wrap(element));
    }

    public static void addLast(Identifier id, Element element) {
        HudElementRegistry.addLast(id, wrap(element));
    }

    public static void attachElementBefore(Identifier before, Identifier id, Element element) {
        HudElementRegistry.attachElementBefore(before, id, wrap(element));
    }

    public static void attachElementAfter(Identifier after, Identifier id, Element element) {
        HudElementRegistry.attachElementAfter(after, id, wrap(element));
    }

    public static void removeElement(Identifier id) {
        HudElementRegistry.removeElement(id);
    }

    public static void replaceElement(Identifier id, Function<Element, Element> replacer) {
        HudElementRegistry.replaceElement(id, old -> wrap(replacer.apply(unwrap(old))));
    }
}
