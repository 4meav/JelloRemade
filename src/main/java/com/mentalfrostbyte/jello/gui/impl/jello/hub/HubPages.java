package com.mentalfrostbyte.jello.gui.impl.jello.hub;

import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiReportsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiStorageScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiTradeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.settings.AiSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.store.PluginStoreScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.network.ui.FriendsScreen;
import com.mentalfrostbyte.jello.network.ui.OrbitHubScreen;
import com.mentalfrostbyte.jello.network.ui.ProfileScreen;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.screen.LibraryScreen;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** The screen behind each page of the hub, made anew each time the page opens. */
final class HubPages {
    private HubPages() {
    }

    /** False hides the page's tab: nothing is behind it now. */
    static boolean available(HubPage page) {
        return switch (page) {
            case PARTY, PROFILE, PRIVACY -> NetworkEntry.active() && NetworkClient.get().joined();
            case VIDEOS -> StudioEntry.active();
            default -> true;
        };
    }

    private static JelloSettingsScreen settings(String category) {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        settings.showCategory(settings.categoryIndex(category));
        return settings;
    }

    static @Nullable Screen create(HubPage page) {
        return switch (page) {
            case HOME -> new HubHomeScreen();
            case JOBS -> AiScreens.hub(null);
            case BUILDS -> new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiBuildsScreen(null);
            case STORAGE -> new AiStorageScreen(null);
            case TRADE -> new AiTradeScreen(null, false);
            case REPORTS -> new AiReportsScreen(null, null);
            case SETUP -> new AiSettingsScreen(null, 0);
            case FRIENDS -> NetworkClient.get().joined() ? new FriendsScreen() : new OrbitHubScreen(OrbitHubScreen.Page.HOME, null);
            case PARTY -> new OrbitHubScreen(OrbitHubScreen.Page.PARTY, null);
            case PROFILE -> ProfileScreen.self(null);
            case PRIVACY -> new OrbitHubScreen(OrbitHubScreen.Page.PRIVACY, null);
            case VIDEOS -> StudioEntry.active() ? new LibraryScreen(null) : create(HubPage.SCREENSHOTS);
            case SCREENSHOTS -> new SigmaScreenHost(new ScreenshotsScreen());
            case MUSIC -> new SigmaScreenHost(new NowPlayingScreen());
            case STATS -> new SigmaScreenHost(new StatsScreen());
            case COSMETICS -> new WardrobeScreen();
            case SKINS -> new SigmaScreenHost(new SkinsScreen());
            case INSTALLED -> new SigmaScreenHost(settings("Plugins"));
            case SETTINGS -> new SigmaScreenHost(settings("Look"));
            case STORE -> new PluginStoreScreen(null);
        };
    }
}
