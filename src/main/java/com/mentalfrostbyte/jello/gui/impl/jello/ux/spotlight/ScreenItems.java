package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.i18n.JelloText;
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
    private static final java.util.Map<String, String> ENGLISH = java.util.Map.ofEntries(
            java.util.Map.entry("open:clickgui", "Open ClickGUI"), java.util.Map.entry("open:maps", "Open Jello Atlas"),
            java.util.Map.entry("open:hud", "Edit HUD layout"), java.util.Map.entry("open:settings", "Jello settings"),
            java.util.Map.entry("open:orbit", "Open Orbit"), java.util.Map.entry("open:friends", "Friends"),
            java.util.Map.entry("open:studio", "Studio"), java.util.Map.entry("open:studio:replays", "Replays"),
            java.util.Map.entry("open:hub", "Open Jello AI"), java.util.Map.entry("music:now-playing", "Now Playing"),
            java.util.Map.entry("tour", "Welcome tour"), java.util.Map.entry("open:jello", "Open Jello"));

    private ScreenItems() {
    }

    static void add(List<PaletteItem> items) {
        items.add(screen("open:clickgui", JelloText.t("spotlight.screen.clickgui", "Open ClickGUI"), JelloText.t("spotlight.screen.clickgui.detail", "All modules by category"), "click gui modules", UxIcons.MODULE,
                () -> UxScreens.openByName(UxScreens.CLICK_GUI)));
        items.add(screen("open:maps", JelloText.t("spotlight.screen.atlas", "Open Jello Atlas"), JelloText.t("spotlight.screen.atlas.detail", "Map, places and routes"), "atlas jello maps map waypoints places", UxIcons.MAP,
                () -> UxScreens.openByName(UxScreens.MAPS)));
        items.add(screen("open:hud", JelloText.t("spotlight.screen.hud", "Edit HUD layout"), JelloText.t("spotlight.screen.hud.detail", "Move, hide and layer HUD elements"), "hud editor", UxIcons.HUD,
                () -> UxScreens.openByName(UxScreens.HUD_EDITOR)));
        items.add(screen("open:settings", JelloText.t("spotlight.screen.settings", "Jello settings"), JelloText.t("spotlight.screen.settings.detail", "Style, keys, menus and more"), "options preferences jello settings",
                UxIcons.SETTING, () -> SigmaScreenHost.open(new JelloSettingsScreen())));
        if (NetworkEntry.active()) {
            items.add(screen("open:orbit", JelloText.t("spotlight.screen.orbit", "Open Orbit"), JelloText.t("spotlight.screen.orbit.detail", "Friends, party, messages, Skins and Wardrobe"),
                    "orbit jello network hub friends party messages skins wardrobe account privacy", UxIcons.FRIEND,
                    () -> Minecraft.getInstance().gui.setScreen(new com.mentalfrostbyte.jello.network.ui.OrbitHubScreen(
                            com.mentalfrostbyte.jello.network.ui.OrbitHubScreen.Page.HOME, null))));
            items.add(screen("open:friends", JelloText.t("spotlight.screen.friends", "Friends"), JelloText.t("spotlight.screen.friends.detail", "Opens the friends list"), "jello network messages party", UxIcons.FRIEND,
                    () -> Minecraft.getInstance().gui.setScreen(new FriendsScreen())));
        }

        if (StudioEntry.active()) {
            items.add(screen("open:studio", JelloText.t("spotlight.screen.studio", "Studio"), JelloText.t("spotlight.screen.studio.detail", "Replays, clips, projects and exports"), "jello studio library videos", UxIcons.PLAY,
                    StudioEntry::openLibrary));
            PaletteItem replays = screen("open:studio:replays", JelloText.t("spotlight.screen.replays", "Replays"), JelloText.t("spotlight.screen.replays.detail", "Open the library on Replays"), "studio replays library",
                    UxIcons.PLAY, () -> {
                        Minecraft mc = Minecraft.getInstance();
                        mc.gui.setScreen(new LibraryScreen(mc.gui.screen()).showing(Library.Kind.REPLAY));
                    });
            replays.path = new String[]{JelloText.t("spotlight.screen.studio", "Studio")};
            items.add(replays);
        }

        if (Minecraft.getInstance().level != null) {
            PaletteItem jello = screen("open:jello", JelloText.t("spotlight.screen.jello", "Open Jello"),
                    JelloText.t("spotlight.screen.jello.detail", "Jello AI, friends, library, wardrobe, plugins and settings"), "jello hub menu home",
                    UxIcons.LIST, () -> JelloHub.go(HubPage.HOME));
            jello.right = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKeysText::hub;
            jello.rightKeycap = true;
            items.add(jello);
            for (HubPage page : PAGES) {
                if (JelloHub.available(page)) {
                    items.add(page(page));
                }
            }
        }

        // B5-AI: the hub is Jello AI's now (same key, so pins and recents carry over)
        PaletteItem hub = screen("open:hub", JelloText.t("spotlight.screen.ai", "Open Jello AI"), JelloText.t("spotlight.screen.ai.about", "Go to, mine, farm, queue and settings"), "jello ai hub baritone goto mine farm pathing",
                UxIcons.GO, com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens::openHub);
        items.add(hub);
        items.add(screen("music:now-playing", JelloText.t("spotlight.screen.nowPlaying", "Now Playing"), JelloText.t("spotlight.screen.nowPlaying.detail", "Music player with Up Next"), "music player", UxIcons.MUSIC,
                NowPlayingScreen::open));
        items.add(screen("tour", JelloText.t("spotlight.screen.tour", "Welcome tour"), JelloText.t("spotlight.screen.tour.detail", "Look, HUD, Orbit, replay and keys"), "tour introduction help welcome", UxIcons.INFO, Welcome::open));
        items.add(style());
    }

    /** Pages of the Jello Hub that have no entry of their own anywhere else. */
    private static final List<HubPage> PAGES = List.of(HubPage.BUILDS, HubPage.STORAGE, HubPage.TRADE, HubPage.REPORTS, HubPage.PARTY,
            HubPage.PROFILE, HubPage.PRIVACY, HubPage.SKINS, HubPage.INSTALLED, HubPage.STORE);

    private static PaletteItem page(HubPage page) {
        String name = page == HubPage.INSTALLED ? JelloText.t("jellohub.plugins", "Plugins")
                : page == HubPage.STORE ? JelloText.t("store.title", "Plugin store") : page.label();
        PaletteItem item = PaletteIndex.screen("hub:" + page.name().toLowerCase(java.util.Locale.ROOT), name,
                JelloText.t("spotlight.screen.page", "Jello · {0}", page.section().label()), UxIcons.LIST, () -> JelloHub.go(page));
        item.alt = "jello " + page.name().toLowerCase(java.util.Locale.ROOT) + " " + page.section().name().toLowerCase(java.util.Locale.ROOT);
        item.english(page == HubPage.INSTALLED ? "Plugins" : page == HubPage.STORE ? "Plugin store"
                : page.name().charAt(0) + page.name().substring(1).toLowerCase(java.util.Locale.ROOT));
        return item;
    }

    private static PaletteItem screen(String key, String title, String subtitle, String alt, UxIcons icon, Runnable open) {
        PaletteItem item = PaletteIndex.screen(key, title, subtitle, icon, open);
        item.alt = alt;
        // the English title still finds it: the key (open:clickgui) says which screen
        item.english(ENGLISH.getOrDefault(key, title));
        return item;
    }

    private static PaletteItem style() {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "setting:jello/style", JelloText.t("spotlight.style.title", "Jello style"),
                JelloText.t("spotlight.style.detail", "Jello 5 or Jello 6"), UxIcons.SETTING);
        item.alt = "jello 5 jello 6 ui style theme look interface";
        item.english("Jello style");
        item.right = () -> JelloUi.style().label();
        item.tab = () -> JelloUi.setStyle(JelloUi.isUi6() ? JelloUi.Style.JELLO5 : JelloUi.Style.JELLO6);
        item.run = host -> item.tab.run();
        item.more.add(PaletteIndex.pin(item));
        return item;
    }
}
