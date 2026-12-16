package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.hooks.BreakHold;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.Locale;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.ClassicAltScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.mine.MineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.settings.BaritoneSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.target.GotoScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DemoMusicSource;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.EmptyStateDemo;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.NowPlayingSource;
import com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen;
import com.mentalfrostbyte.jello.cosmetics.WardrobeScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.hypixel.QuickplayScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen;
import com.mentalfrostbyte.jello.gui.host.PlaceholderScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

/**
 * Capture commands for the UI 6 port's before/after shots ({@code tests/visual/scenarios/ui6port-*.txt}):
 * <ul>
 *   <li>{@code hud show|hide <element id>}, {@code hud reset}, {@code hud place <id> <anchor> <x> <y>},
 *       {@code hud editor}, {@code hud ids}</li>
 *   <li>{@code gamekey <glfw code|up|down|left|right|enter>}: a key press with no screen open (TabGUI, KeyStrokes)</li>
 *   <li>{@code pill <title>|<detail>}: a status pill popup</li>
 *   <li>{@code mine <x> <y> <z>} and {@code mine stop}: keep breaking a block (break ring)</li>
 *   <li>{@code goto <x> <y> <z>} and {@code goto stop}: a pathing job (guide arrow, pill)</li>
 *   <li>{@code music fake <artist - title>} and {@code music stop}: the music HUD without a stream or a download</li>
 *   <li>{@code field <module>|<field>|<value>}: sets a module's private field (Murderer's finding, the DVD's place)</li>
 *   <li>{@code clickgui settings <module>}: the ClickGUI's settings popup for a module, wherever its row is scrolled to
 *       </li>
 *   <li>{@code clickgui dialog}: the music player's "Dependencies." dialog</li>
 *   <li>{@code profile duplicate}: a second profile, so the ClickGUI shows its profile switcher</li>
 *   <li>{@code screen hub|goto|mine|bsettings|chains|multiplayer|schematics|skins|settings|classicalt|nowplaying|
 *       emptystate|stats|screenshots|quickplay|wardrobe|emotes|placeholder}: a screen no other command opens</li>
 *   <li>{@code servers demo|clear}: the saved server list, three made-up loopback servers or none</li>
 *   <li>{@code player demo|off}: Now Playing's stand-in player (a queue of songs, no stream)</li>
 * </ul>
 */
final class PortCommands {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Capture");

    private static BlockPos mining;
    private static boolean miningHooked;

    private PortCommands() {
    }

    /** @return false when {@code cmd} is not one of these */
    static boolean execute(String cmd, String arg) {
        switch (cmd) {
            case "hud" -> hud(arg.split("\\s+"));
            case "mine" -> mine(arg.split("\\s+"));
            case "goto" -> goTo(arg.split("\\s+"));
            case "music" -> music(arg.split("\\s+", 2));
            case "field" -> field(arg.split("\\s*\\|\\s*"));
            case "clickgui" -> clickGui(arg.split("\\s+", 2));
            case "profile" -> {
                ProfileManager profiles = ProfileManager.current();
                profiles.duplicateConfig(profiles.getCurrentConfig());
            }
            case "screen" -> SigmaScreenHost.open(screen(arg));
            case "servers" -> servers(arg.equals("demo"));
            case "player" -> NowPlayingSource.install(arg.equals("demo") ? new DemoMusicSource() : null);
            case "gamekey" -> EventBus.call(new EventKeyPress(key(arg), false, null));
            case "pill" -> {
                String[] p = arg.split("\\s*\\|\\s*");
                StatusPill.post(p[0], p.length > 1 ? p[1] : null);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void servers(boolean demo) {
        ServerList list = new ServerList(Minecraft.getInstance());
        list.load();
        while (list.size() > 0) {
            list.remove(list.get(0));
        }
        if (demo) {
            String[][] made = {{"Jello Test", "127.0.0.1:25601"}, {"Friends SMP", "127.0.0.1:25602"}, {"Creative", "127.0.0.1:9"}};
            for (String[] server : made) {
                list.add(new ServerData(server[0], server[1], ServerData.Type.OTHER), false);
            }
        }
        list.save();
    }

    private static Screen screen(String name) {
        return switch (name) {
            case "hub" -> new BaritoneHubScreen();
            case "goto" -> new GotoScreen();
            case "mine" -> new MineScreen();
            case "bsettings" -> new BaritoneSettingsScreen();
            case "chains" -> new ChainScreen(true);
            case "multiplayer" -> new JelloMultiplayerScreen();
            case "schematics" -> new SchematicsScreen();
            case "skins" -> new SkinsScreen();
            case "settings" -> new JelloSettingsScreen();
            case "classicalt" -> new ClassicAltScreen();
            case "nowplaying" -> new NowPlayingScreen();
            case "emptystate" -> new EmptyStateDemo();
            case "stats" -> new StatsScreen();
            case "screenshots" -> new ScreenshotsScreen();
            case "quickplay" -> new QuickplayScreen();
            case "wardrobe" -> new WardrobeScreen();
            case "emotes" -> new EmoteWheelScreen();
            case "placeholder" -> new PlaceholderScreen("Jello Maps");
            default -> throw new UnsupportedOperationException("screen " + name);
        };
    }

    private static int key(String name) {
        return switch (name) {
            case "right" -> 262;
            case "left" -> 263;
            case "down" -> 264;
            case "up" -> 265;
            case "enter" -> 257;
            default -> Integer.parseInt(name);
        };
    }

    private static void hud(String[] a) {
        switch (a[0]) {
            case "show", "hide" -> {
                SigmaHudElement element = element(a[1]);
                HudLayoutStore.set(element.id(), HudLayoutStore.get(element).withShown(a[0].equals("show")));
            }
            case "place" -> {
                SigmaHudElement element = element(a[1]);
                HudLayout layout = HudLayoutStore.get(element);
                HudLayoutStore.set(element.id(), new HudLayout(SigmaHudElement.Anchor.valueOf(a[2].toUpperCase(Locale.ROOT)),
                        Integer.parseInt(a[3]), Integer.parseInt(a[4]), layout.layer(), true, layout.scale()));
            }
            case "reset" -> HudLayoutStore.resetAll();
            case "editor" -> Ui6HudEditorScreen.open();
            case "ids" -> HudRegistry.all().forEach(e -> LOGGER.info("[capture] hud element {} shown={} visible={}",
                    e.id(), HudLayoutStore.get(e).shown(), e.isVisible()));
            default -> throw new UnsupportedOperationException("hud " + a[0]);
        }
    }

    private static void music(String[] a) {
        MusicManager music = Client.getInstance().musicManager;
        if (a[0].equals("stop")) {
            set(music, "playing", false);
            return;
        }
        // two fixed pictures stand in for the song's cover, the spectrum is a fixed wave; tick() makes the textures
        set(music, "thumbnailImage", picture(320, 180));
        music.scaledThumbnail = picture(100, 100);
        music.songTitle = a[1];
        set(music, "processing", true);
        set(music, "thumbnailReady", true);
        set(music, "playing", true);
        double[] frame = new double[200];
        for (int i = 0; i < frame.length; i++) {
            double height = 5 + 150 * Math.abs(Math.sin(i * 0.37)) * (1 - i / 250.0);
            frame[i] = 144 * height * height; // the HUD draws sqrt(v) / 12 - 5
        }
        music.visualizerData.clear();
        music.visualizerData.add(frame);
    }

    private static void clickGui(String[] a) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || !(host.getRoot() instanceof ClickGuiScreen screen)) {
            throw new IllegalArgumentException("clickgui settings <module> | dialog, with the ClickGUI open");
        }
        if (a[0].equals("dialog")) {
            dialog(screen);
            return;
        }
        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getName().equalsIgnoreCase(a[1])) {
                for (CustomGuiScreen child : screen.getChildren()) {
                    if (child instanceof PanelGroup panel && panel.category == module.getCategoryBasedOnMode()) {
                        panel.method13508(module);
                        return;
                    }
                }
            }
        }
        throw new IllegalArgumentException("no ClickGUI panel has " + a[1]);
    }

    /** The music player's "Dependencies." dialog, which otherwise needs a song list and a machine without yt-dlp. */
    private static void dialog(ClickGuiScreen screen) {
        screen.runThisOnDimensionUpdate(() -> {
            Alert alert = new Alert(screen, "music", true, "Dependencies.",
                    new AlertComponent(ComponentType.HEADER, "Music", 40),
                    new AlertComponent(ComponentType.FIRST_LINE, "Jello Music requires:", 20),
                    new AlertComponent(ComponentType.FIRST_LINE, "- yt-dlp (github.com/yt-dlp)", 30),
                    new AlertComponent(ComponentType.BUTTON, "Download", 55));
            screen.showAlert(alert);
            alert.method13603(true);
        });
    }

    private static BufferedImage picture(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x3D99F6), width, height, new Color(0xF5A524)));
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    private static void field(String[] a) {
        for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (module.getName().equalsIgnoreCase(a[0])) {
                set(module, a[1], a[2]);
                return;
            }
        }
        throw new IllegalArgumentException("no module " + a[0]);
    }

    /** Sets a private field; a string value is parsed as the field's type. */
    private static void set(Object target, String name, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            if (value instanceof String text) {
                Class<?> type = field.getType();
                value = type == boolean.class ? Boolean.valueOf(text) : type == int.class ? Integer.valueOf(text)
                        : type == float.class ? Float.valueOf(text) : text;
            }
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(target.getClass().getSimpleName() + "." + name, e);
        }
    }

    private static void goTo(String[] a) {
        if (a[0].equals("stop")) {
            PathingService.get().stop();
            return;
        }
        BlockPos pos = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
        PathingService.get().goTo(pos, Minecraft.getInstance().level.dimension(), GotoOptions.defaults("Home"));
    }

    private static void mine(String[] a) {
        Minecraft mc = Minecraft.getInstance();
        if (a[0].equals("stop")) {
            mining = null;
            mc.gameMode.stopDestroyBlock();
            return;
        }
        if (!miningHooked) {
            miningHooked = true;
            // without a holder, vanilla aborts the break on every tick the attack key is up
            BreakHold.add(() -> mining != null);
            ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (mining != null && client.gameMode != null && client.level != null) {
                    client.gameMode.continueDestroyBlock(mining, Direction.NORTH);
                }
            });
        }
        mining = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
        mc.gameMode.startDestroyBlock(mining, Direction.NORTH);
    }

    private static SigmaHudElement element(String id) {
        SigmaHudElement element = HudRegistry.get(id);
        if (element == null) {
            throw new IllegalArgumentException("no HUD element " + id);
        }
        return element;
    }
}
