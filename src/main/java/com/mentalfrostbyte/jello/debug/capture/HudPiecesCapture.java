package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.MapArtScreen;
import com.mentalfrostbyte.mixin.hud.KeyMappingAccessor;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.List;

/**
 * Capture commands for the HUD pieces and their screens:
 * <ul>
 *   <li>{@code pieces use}: one right click, as the mouse would (opens the chest looked at, fills a held map)</li>
 *   <li>{@code pieces inventory}: the inventory key</li>
 *   <li>{@code pieces mapart}: opens the map art screen</li>
 *   <li>{@code pieces drop <file>}: drops a file on the open screen</li>
 * </ul>
 */
final class HudPiecesCapture {
    private HudPiecesCapture() {
    }

    static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        switch (a[0]) {
            case "use" -> KeyMapping.click(((KeyMappingAccessor) mc.options.keyUse).sigma$getKey());
            case "inventory" -> KeyMapping.click(((KeyMappingAccessor) mc.options.keyInventory).sigma$getKey());
            case "mapart" -> Client.getInstance().guiManager.handleScreen(new MapArtScreen());
            case "drop" -> mc.gui.screen().onFilesDrop(List.of(Path.of(a[1])));
            default -> throw new IllegalArgumentException("pieces " + arg);
        }
    }
}
