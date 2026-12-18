package com.mentalfrostbyte.compat;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * 26.4 (CR-B5-MC): Fabric's {@code ScreenEvents.beforeExtract/afterExtract} callbacks became
 * {@code (screen, graphics)}; the mouse and partial tick are read from the graphics. This keeps 26.3-style
 * {@code (screen, graphics, mouseX, mouseY, tickDelta)} callbacks working. The MC 26.4.1 codemod renames
 * {@code ScreenEvents.afterExtract(}/{@code beforeExtract(} to {@code ScreenCompat.}.
 */
public final class ScreenCompat {
    private ScreenCompat() {
    }

    @FunctionalInterface
    public interface ExtractCallback {
        void onExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta);
    }

    public static Hook afterExtract(Screen screen) {
        return callback -> ScreenEvents.afterExtract(screen).register(
                (s, graphics) -> callback.onExtract(s, graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks()));
    }

    public static Hook beforeExtract(Screen screen) {
        return callback -> ScreenEvents.beforeExtract(screen).register(
                (s, graphics) -> callback.onExtract(s, graphics, graphics.mouseX(), graphics.mouseY(), graphics.partialTicks()));
    }

    @FunctionalInterface
    public interface Hook {
        void register(ExtractCallback callback);
    }
}
