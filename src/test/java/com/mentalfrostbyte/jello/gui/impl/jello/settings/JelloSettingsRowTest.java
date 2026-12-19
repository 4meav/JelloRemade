package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen.Kind;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen.Row;
import org.junit.jupiter.api.Test;

/** The line under a Jello Settings row's label, with the row's check on and off. */
class JelloSettingsRowTest {
    private static final String MINECRAFT = "Off  \u00b7  using Minecraft's screen";

    @Test
    void aToggleKeepsItsOwnLineWhenOff() {
        Row blur = new Row(Kind.TOGGLE, "Background blur", "Blur the world behind Jello screens");
        assertEquals("Blur the world behind Jello screens", blur.subline(true));
        assertEquals("Blur the world behind Jello screens", blur.subline(false));
    }

    @Test
    void onlyAJelloScreensSwitchSaysMinecraftsScreenIsUsed() {
        Row multiplayer = new Row(Kind.TOGGLE, "Multiplayer", "Server cards, ping graph and friends online");
        multiplayer.minecraftWhenOff = true;
        assertEquals("Server cards, ping graph and friends online", multiplayer.subline(true));
        assertEquals(MINECRAFT, multiplayer.subline(false));
    }

    @Test
    void aPerformanceModKeepsItsLineAndALiveLineWins() {
        assertEquals("Faster chunks", new Row(Kind.MOD, "Sodium", "Faster chunks").subline(false));
        Row graphics = new Row(Kind.CHOICE, "Graphics", "");
        graphics.subNow = () -> "Restart to use Vulkan";
        assertEquals("Restart to use Vulkan", graphics.subline(true));
        assertEquals("Restart to use Vulkan", graphics.subline(false));
    }
}
