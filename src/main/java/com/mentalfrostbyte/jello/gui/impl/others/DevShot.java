package com.mentalfrostbyte.jello.gui.impl.others;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.menus.MouseHandlerAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Development only: one window screenshot for lane C2's progress reports, with no input needed.
 * <ul>
 *   <li>{@code -Dsigma.c2.shot=<file.png>}: where to write it (off when unset).</li>
 *   <li>{@code -Dsigma.c2.shotMode=jello|classic}: picks the mode instead of the mode-select screen.</li>
 *   <li>{@code -Dsigma.c2.shotDelay=<ms>}: wait after the loading overlay is gone (default 6000).</li>
 *   <li>{@code -Dsigma.c2.shotQuit=true}: close the game afterwards.</li>
 *   <li>{@code -Dsigma.c2.shotMouse=x,y}: pins the cursor in window pixels (lane V's scenarios use 0,0).</li>
 *   <li>{@code -Dsigma.c2.shotConnect=host:port}: connects there first (a refused port shows the disconnected screen).</li>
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
    private static long readyAt = -1L;
    private static boolean done;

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
        if (readyAt < 0L) {
            readyAt = Util.getMillis() + DELAY;
            return;
        }
        if (Util.getMillis() < readyAt) {
            return;
        }

        done = true;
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
}
