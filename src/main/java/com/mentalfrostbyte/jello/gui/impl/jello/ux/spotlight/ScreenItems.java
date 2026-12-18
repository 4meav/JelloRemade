package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.welcome.Welcome;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.screen.LibraryScreen;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import net.minecraft.client.Minecraft;

import java.util.List;

/** The screens the Spotlight opens, and the Jello 5 / Jello 6 style switch. */
final class ScreenItems {
    private ScreenItems() {
    }

    static void add(List<PaletteItem> items) {
        items.add(screen("open:clickgui", "Open ClickGUI", "All modules by category", "click gui modules", UxIcons.MODULE,
                () -> UxScreens.openByName(UxScreens.CLICK_GUI)));
        items.add(screen("open:maps", "Open Jello Atlas", "Map, places and routes", "atlas jello maps map waypoints places", UxIcons.MAP,
                () -> UxScreens.openByName(UxScreens.MAPS)));
        items.add(screen("open:hud", "Edit HUD layout", "Move, hide and layer HUD elements", "hud editor", UxIcons.HUD,
                () -> UxScreens.openByName(UxScreens.HUD_EDITOR)));
        items.add(screen("open:settings", "Jello settings", "Style, keys, menus and more", "options preferences jello settings",
                UxIcons.SETTING, () -> SigmaScreenHost.open(new JelloSettingsScreen())));
        if (NetworkEntry.active()) {
            items.add(screen("open:orbit", "Open Orbit", "Friends, party, messages, Skins and Wardrobe",
                    "orbit jello network hub friends party messages skins wardrobe account privacy", UxIcons.FRIEND,
                    () -> Minecraft.getInstance().gui.setScreen(new com.mentalfrostbyte.jello.network.ui.OrbitHubScreen(
                            com.mentalfrostbyte.jello.network.ui.OrbitHubScreen.Page.HOME, null))));
            items.add(screen("open:friends", "Friends", "Opens the friends list", "jello network messages party", UxIcons.FRIEND,
                    () -> Minecraft.getInstance().gui.setScreen(new FriendsScreen())));
        }

        if (StudioEntry.active()) {
            items.add(screen("open:studio", "Studio", "Replays, clips, projects and exports", "jello studio library videos", UxIcons.PLAY,
                    StudioEntry::openLibrary));
            PaletteItem replays = screen("open:studio:replays", "Replays", "Open the library on Replays", "studio replays library",
                    UxIcons.PLAY, () -> {
                        Minecraft mc = Minecraft.getInstance();
                        mc.gui.setScreen(new LibraryScreen(mc.gui.screen()).showing(Library.Kind.REPLAY));
                    });
            replays.path = new String[]{"Studio"};
            items.add(replays);
        }

        // B5-AI: the hub is Jello AI's now (same key, so pins and recents carry over)
        PaletteItem hub = screen("open:hub", "Open Jello AI", "Go to, mine, queue and settings", "jello ai hub baritone goto mine pathing",
                UxIcons.GO, com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens::openHub);
        hub.right = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText::hub;
        hub.rightKeycap = true;
        items.add(hub);
        items.add(screen("music:now-playing", "Now Playing", "Music player with Up Next", "music player", UxIcons.MUSIC,
                NowPlayingScreen::open));
        items.add(screen("tour", "Welcome tour", "Look, HUD, Orbit, replay and keys", "tour introduction help welcome", UxIcons.INFO, Welcome::open));
        items.add(style());
    }

    private static PaletteItem screen(String key, String title, String subtitle, String alt, UxIcons icon, Runnable open) {
        PaletteItem item = PaletteIndex.screen(key, title, subtitle, icon, open);
        item.alt = alt;
        return item;
    }

    private static PaletteItem style() {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:jello/style", "Jello style",
                "Jello 5 or Jello 6", UxIcons.SETTING);
        item.alt = "jello 5 jello 6 ui style theme look interface";
        item.right = () -> JelloUi.style().label();
        item.tab = () -> JelloUi.setStyle(JelloUi.isUi6() ? JelloUi.Style.JELLO5 : JelloUi.Style.JELLO6);
        item.run = host -> item.tab.run();
        item.more.add(PaletteIndex.pin(item));
        return item;
    }
}
