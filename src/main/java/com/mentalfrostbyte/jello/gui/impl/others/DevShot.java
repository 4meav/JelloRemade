package com.mentalfrostbyte.jello.gui.impl.others;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.ClassicAltScreen;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.submenus.AddAltScreen;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.submenus.DirectLoginScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.altmanager.AltManagerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.menus.MouseHandlerAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * Development only: one window screenshot for lane C2's progress reports, with no input needed.
 * <ul>
 *   <li>{@code -Dsigma.c2.shot=<file.png>}: where to write it (off when unset).</li>
 *   <li>{@code -Dsigma.c2.shotMode=jello|classic}: picks the mode instead of the mode-select screen.</li>
 *   <li>{@code -Dsigma.c2.shotDelay=<ms>}: wait after the loading overlay is gone (default 6000).</li>
 *   <li>{@code -Dsigma.c2.shotQuit=true}: close the game afterwards.</li>
 *   <li>{@code -Dsigma.c2.shotMouse=x,y}: pins the cursor in window pixels (lane V's scenarios use 0,0).</li>
 *   <li>{@code -Dsigma.c2.shotScreen=altmanager|altmanager-add|altmanager-devicecode|directlogin|clickgui}: opens the mode's alt manager, its add-alt
 *   dialog or screen, or Classic's direct login.</li>
 *   <li>{@code -Dsigma.c2.shotClick=true}: left-clicks at {@code shotMouse} halfway through the delay;
 *   {@code -Dsigma.c2.shotClicks=2} double-clicks.</li>
 *   <li>{@code -Dsigma.c2.shotConnect=host:port}: connects there first (a refused port shows the disconnected screen).</li>
 *   <li>{@code -Dsigma.c2.shotSeq=mainmenu,altmanager,...}: one screenshot per screen in one run; {@code shot} is then a
 *   directory and the files are {@code <mode>-<W>x<H>-s<guiScale>-<screen>.png}. Screens: {@code mainmenu changelog
 *   altmanager altmanager-add multiplayer options disconnected directlogin jsettings jsettings-interface
 *   jsettings-notifications jsettings-performance jsettings-performance-off jsettings-performance-on jsettings-visuals
 *   jsettings-about}. {@code -Dsigma.c2.shotStep=<ms>} per screen
 *   (default 3000).</li>
 * </ul>
 * Called every client tick from {@code mixin.menus.MinecraftDevShotMixin}. Remove once lane V's capture runner is on main.
 */
public final class DevShot {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/DevShot");
    private static final String OUT = System.getProperty("sigma.c2.shot");
    private static final String MODE = System.getProperty("sigma.c2.shotMode");
    private static final long DELAY = Long.getLong("sigma.c2.shotDelay", 6000L);
    private static final String MOUSE = System.getProperty("sigma.c2.shotMouse");
    private static final String CONNECT = System.getProperty("sigma.c2.shotConnect");
    private static boolean connected;
    private static final String SCREEN = System.getProperty("sigma.c2.shotScreen");
    private static long readyAt = -1L;
    private static boolean dialogOpened;
    private static final boolean CLICK = Boolean.getBoolean("sigma.c2.shotClick");
    private static int clickState;
    private static final int CLICKS = Integer.getInteger("sigma.c2.shotClicks", 1);
    private static boolean done;
    private static final String SEQ = System.getProperty("sigma.c2.shotSeq");
    private static final long STEP = Long.getLong("sigma.c2.shotStep", 3000L);
    private static int seqIndex = -1;
    private static long seqAt;
    private static Runnable pending;
    private static long pendingAt;

    private DevShot() {
    }

    public static void tick(Minecraft mc) {
        if (OUT == null || done) {
            return;
        }
        if (MOUSE != null) {
            String[] xy = MOUSE.split(",");
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setXpos(Double.parseDouble(xy[0].trim()));
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setYpos(Double.parseDouble(xy[1].trim()));
        }
        if (mc.gui.overlay() != null) {
            return;
        }
        if (MODE != null && Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.valueOf(MODE.toUpperCase()));
            mc.gui.setScreen(new TitleScreen());
            return;
        }
        if (CONNECT != null && !connected) {
            connected = true;
            ServerData server = new ServerData("DevShot", CONNECT, ServerData.Type.OTHER);
            ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(CONNECT), server, false, null);
            return;
        }
        if (SEQ != null) {
            sequence(mc);
            return;
        }
        boolean classic = Client.getInstance().clientMode == ClientMode.CLASSIC;
        if (readyAt < 0L) {
            if ("altmanager".equals(SCREEN) || SCREEN != null && SCREEN.startsWith("altmanager-") && !classic) {
                Client.getInstance().guiManager.handleScreen(classic ? new ClassicAltScreen() : new AltManagerScreen());
            } else if ("altmanager-add".equals(SCREEN)) {
                Client.getInstance().guiManager.handleScreen(new AddAltScreen());
            } else if ("clickgui".equals(SCREEN)) {
                mc.gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
            } else if ("directlogin".equals(SCREEN)) {
                Client.getInstance().guiManager.handleScreen(new DirectLoginScreen());
            }
            readyAt = Util.getMillis() + DELAY;
            return;
        }
        if ("altmanager-add".equals(SCREEN) && !classic && !dialogOpened && Util.getMillis() > readyAt - DELAY / 2
                && AltManagerScreen.instance != null) {
            dialogOpened = true;
            AltManagerScreen.instance.toggleLoginDialog();
        }
        if ("altmanager-devicecode".equals(SCREEN) && !classic && !dialogOpened && Util.getMillis() > readyAt - DELAY / 2
                && AltManagerScreen.instance != null) {
            dialogOpened = true;
            try {
                java.lang.reflect.Field field = AltManagerScreen.class.getDeclaredField("loginDialog");
                field.setAccessible(true);
                com.mentalfrostbyte.jello.gui.base.elements.impl.Alert.SPECIAL_BUTTON_HANDLERS.get("Device code")
                        .accept((com.mentalfrostbyte.jello.gui.base.elements.impl.Alert) field.get(AltManagerScreen.instance));
            } catch (ReflectiveOperationException e) {
                LOGGER.error("No login dialog", e);
            }
        }
        if (CLICK && clickState < 2 * CLICKS && Util.getMillis() > readyAt - DELAY / 2 && mc.gui.screen() != null) {
            double scale = mc.getWindow().getGuiScale();
            MouseButtonEvent event = new MouseButtonEvent(MouseCompat.xpos(mc.mouseHandler) / scale, MouseCompat.ypos(mc.mouseHandler) / scale,
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            if (clickState++ % 2 == 0) {
                mc.gui.screen().mouseClicked(event, false);
            } else {
                mc.gui.screen().mouseReleased(event);
            }
        }
        if (Util.getMillis() < readyAt) {
            return;
        }

        done = true;
        LOGGER.info("Session user: {} ({})", mc.getUser().getName(), mc.getUser().getProfileId());
        Path out = Path.of(OUT);
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out.toAbsolutePath().getParent());
                image.writeToFile(out);
                LOGGER.info("Wrote {}", out.toAbsolutePath());
            } catch (IOException e) {
                LOGGER.error("Could not write {}", out, e);
            }
            if (Boolean.getBoolean("sigma.c2.shotQuit")) {
                mc.execute(mc::stop);
            }
        });
    }

    private static void sequence(Minecraft mc) {
        String[] names = SEQ.split(",");
        long now = Util.getMillis();
        if (seqIndex < 0) {
            seqIndex = 0;
            open(mc, names[0].trim());
            seqAt = now + STEP;
            return;
        }
        if (pending != null && now >= pendingAt) {
            Runnable action = pending;
            pending = null;
            action.run();
        }
        if (now < seqAt) {
            return;
        }

        String name = names[seqIndex].trim();
        String mode = Client.getInstance().clientMode.name().toLowerCase();
        Path out = Path.of(OUT, mode + "-" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
                + "-s" + mc.getWindow().getGuiScale() + "-" + name + ".png");
        boolean last = ++seqIndex >= names.length;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(out.toAbsolutePath().getParent());
                image.writeToFile(out);
                LOGGER.info("Wrote {}", out.toAbsolutePath());
            } catch (IOException e) {
                LOGGER.error("Could not write {}", out, e);
            }
            if (last && Boolean.getBoolean("sigma.c2.shotQuit")) {
                mc.execute(mc::stop);
            }
        });
        if (last) {
            done = true;
            return;
        }
        open(mc, names[seqIndex].trim());
        seqAt = now + STEP;
    }

    private static void open(Minecraft mc, String name) {
        boolean classic = Client.getInstance().clientMode == ClientMode.CLASSIC;
        LOGGER.info("Opening {}", name);
        switch (name) {
            case "mainmenu" -> mc.gui.setScreen(new TitleScreen());
            case "changelog" -> {
                mc.gui.setScreen(new TitleScreen());
                later(() -> {
                    if (Client.getInstance().guiManager.getScreen() instanceof com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen menu) {
                        menu.animateIn();
                    }
                });
            }
            case "altmanager" -> {
                mc.gui.setScreen(new TitleScreen());
                Client.getInstance().guiManager.handleScreen(classic ? new ClassicAltScreen() : new AltManagerScreen());
            }
            case "altmanager-add" -> {
                mc.gui.setScreen(new TitleScreen());
                if (classic) {
                    Client.getInstance().guiManager.handleScreen(new AddAltScreen());
                } else {
                    Client.getInstance().guiManager.handleScreen(new AltManagerScreen());
                    later(() -> {
                        if (AltManagerScreen.instance != null) {
                            AltManagerScreen.instance.toggleLoginDialog();
                        }
                    });
                }
            }
            case "directlogin" -> {
                mc.gui.setScreen(new TitleScreen());
                Client.getInstance().guiManager.handleScreen(new DirectLoginScreen());
            }
            case "multiplayer" -> mc.gui.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new TitleScreen()));
            case "options" -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(new TitleScreen(), mc.options));
            case "multiplayer-edit" -> {
                mc.gui.setScreen(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new TitleScreen()));
                later(() -> {
                    var screen = com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen.instance();
                    if (screen != null) {
                        screen.editSelected();
                    }
                });
            }
            case "jsettings", "jsettings-interface", "jsettings-notifications", "jsettings-performance", "jsettings-performance-off",
                 "jsettings-performance-on", "jsettings-visuals", "jsettings-about" -> {
                // -off / -on turn every bundled mod's own switches off or back on for the next launch (as unticking them
                // does), then show the Performance page: "After restart" and the restart bar, then back to how it launched.
                if (name.startsWith("jsettings-performance-")) {
                    for (var mod : com.mentalfrostbyte.jello.gui.impl.jello.settings.PerformanceMods.Mod.values()) {
                        com.mentalfrostbyte.jello.gui.impl.jello.settings.PerformanceMods.set(mod, name.endsWith("-on"));
                    }
                }
                mc.gui.setScreen(new TitleScreen());
                var settings = new com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen();
                settings.showCategory(switch (name) {
                    case "jsettings-interface" -> 1;
                    case "jsettings-notifications" -> 2;
                    case "jsettings-performance", "jsettings-performance-off", "jsettings-performance-on" -> settings.categoryIndex("Performance");
                    case "jsettings-visuals" -> settings.categoryIndex("Visuals");
                    case "jsettings-about" -> settings.categoryIndex("About");
                    default -> 0;
                });
                Client.getInstance().guiManager.handleScreen(settings);
            }
            case "skins" -> skins(mc, screen -> screen.devSelect(1));
            case "skins-slim" -> skins(mc, screen -> {
                screen.devSelect(4);
                screen.devSlim(true);
                screen.devYaw(30.0F);
            });
            case "skins-menu" -> skins(mc, screen -> {
                screen.devSelect(2);
                screen.devMenu();
            });
            case "skins-copy" -> skins(mc, screen -> {
                screen.devSelect(1);
                screen.devCopy("jeb_", false);
            });
            case "skins-copied" -> skins(mc, screen -> screen.devCopy("jeb_", true));
            case "skins-picker" -> skins(mc, com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen::devPick);
            case "skins-add" -> skins(mc, screen -> screen.devAdd(Path.of(System.getProperty("sigma.c2.shotSkinFile", "missing.png"))));
            case "skins-add-bad" -> skins(mc, screen -> screen.devAdd(Path.of(System.getProperty("sigma.c2.shotSkinBad", "missing.png"))));
            // Wear against the local mock (-Dsigma.skins.api=http://127.0.0.1:<port>) with a made-up token; refused without it.
            case "skins-wear", "skins-wear-again" -> skins(mc, screen -> {
                screen.devSelect("skins-wear".equals(name) ? 1 : 3);
                if (System.getProperty("sigma.skins.api") != null) {
                    screen.wearWith("mock-token-not-a-real-one");
                } else {
                    LOGGER.warn("skins-wear needs -Dsigma.skins.api (a local mock); not uploading");
                }
            });
            case "skins-offline" -> skins(mc, screen -> {
                screen.devSelect(2);
                screen.devWear();
            });
            case "disconnected" -> mc.gui.setScreen(new net.minecraft.client.gui.screens.DisconnectedScreen(new TitleScreen(),
                    Component.translatable("connect.failed"), Component.literal("Connection refused: no further information")));
            default -> LOGGER.warn("Unknown screen {}", name);
        }
    }

    /** Opens the Skins screen from the main menu, then runs {@code action} on it half a step later. */
    private static void skins(Minecraft mc, java.util.function.Consumer<com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen> action) {
        mc.gui.setScreen(new TitleScreen());
        Client.getInstance().guiManager.handleScreen(new com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen());
        later(() -> {
            var host = com.mentalfrostbyte.jello.gui.host.SigmaScreenHost.current();
            if (host != null && host.getRoot() instanceof com.mentalfrostbyte.jello.gui.impl.jello.skins.SkinsScreen screen) {
                action.accept(screen);
            } else {
                LOGGER.warn("Skins screen not open");
            }
        });
    }

    private static void later(Runnable action) {
        pending = action;
        pendingAt = Util.getMillis() + STEP / 2;
    }
}
