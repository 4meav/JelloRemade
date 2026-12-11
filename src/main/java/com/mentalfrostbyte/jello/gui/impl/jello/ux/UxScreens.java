package com.mentalfrostbyte.jello.gui.impl.jello.ux;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup;
import com.mentalfrostbyte.jello.module.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/** Opening UX screens (non-pausing Sigma hosts) and the other Sigma screens UX features jump to. */
public final class UxScreens {
    public static final String CLICK_GUI = "Click GUI";
    public static final String MAPS = "Jello Maps";
    public static final String BARITONE_HUB = "Baritone Hub";
    public static final String HUD_EDITOR = "HUD Editor";

    private UxScreens() {
    }

    /** A vanilla stand-in for UX screens: it does not pause the game, like Maps and the Spotlight. */
    public static class Holder extends net.minecraft.client.gui.screens.Screen {
        public Holder(Component title) {
            super(title);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    /** Shows a UX screen in a non-pausing host; {@code factory} rebuilds it on window resize. */
    public static void open(Supplier<? extends Screen> factory) {
        Screen screen = factory.get();
        Minecraft.getInstance().gui.setScreen(new SigmaScreenHost(screen, factory, new Holder(Component.literal(screen.getName()))));
    }

    /** Opens a registered Sigma screen by its keybind name ("Click GUI", "Jello Maps", ...). */
    public static boolean openByName(String name) {
        Client client = Client.getInstance();
        return client.guiManager != null && client.guiManager.openScreenByName(name);
    }

    public static void close() {
        UxRender.unblur();
        Minecraft.getInstance().gui.setScreen(null);
    }

    /** Opens the Jello ClickGUI with {@code module}'s settings panel open (as clicking it in its category does). */
    public static void openModuleSettings(Module module) {
        if (!openByName(CLICK_GUI)) {
            return;
        }
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null && host.getRoot() instanceof ClickGuiScreen click) {
            click.runThisOnDimensionUpdate(() -> {
                if (click.settingGroup == null) {
                    click.addToList(click.settingGroup = new SettingGroup(click, "settings", 0, 0, click.getWidthA(), click.getHeightA(), module));
                    click.settingGroup.setReAddChildren(true);
                }
            });
        }
    }
}
