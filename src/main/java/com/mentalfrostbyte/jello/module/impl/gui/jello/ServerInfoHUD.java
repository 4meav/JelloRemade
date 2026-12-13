package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.newdawn.slick.TrueTypeFont;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * New in the port (no 1.16 counterpart): ping and server TPS under Coords, in the Jello left column, movable in the HUD
 * editor. Off by default, so the HUD still matches the 1.16 references.
 * <ul>
 *   <li>Ping: the player's tab-list latency.</li>
 *   <li>TPS on a server: game ticks per real second between world-time packets (sent every 20 ticks), averaged over
 *       the last few, at most 20.</li>
 *   <li>TPS in singleplayer: the integrated server's own smoothed tick time, at most its tick rate.</li>
 * </ul>
 * Green, then orange, then red as the server lags.
 */
public class ServerInfoHUD extends Module {
    /** World-time samples kept for the average (about 5 s of server time). */
    private static final int SAMPLES = 5;
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.serverinfo");
    /** Real-time millis and game time of recent world-time packets; written on the IO thread. */
    private final ArrayDeque<long[]> samples = new ArrayDeque<>();

    public ServerInfoHUD() {
        super(ModuleCategory.GUI, "ServerInfo HUD", "Shows your ping and the server's TPS");
        this.setAvailableOnClassic(false);
        HudRegistry.register(this.hudElement);
    }

    @Override
    public void onEnable() {
        synchronized (this.samples) {
            this.samples.clear();
        }
    }

    @EventTarget
    public void onPacket(EventReceivePacket event) {
        if (this.isEnabled() && event.getPacket() instanceof ClientboundSetTimePacket packet) {
            synchronized (this.samples) {
                this.samples.addLast(new long[]{System.nanoTime(), packet.gameTime()});
                while (this.samples.size() > SAMPLES + 1) {
                    this.samples.removeFirst();
                }
            }
        }
    }

    /** Estimated TPS, or NaN before there is anything to go on. */
    private float tps() {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            float tickRate = server.tickRateManager().tickrate();
            float mspt = server.getCurrentSmoothedTickTime();
            return mspt <= 0.0F ? tickRate : Math.min(tickRate, 1000.0F / mspt);
        }
        synchronized (this.samples) {
            if (this.samples.size() < 2) {
                return Float.NaN;
            }
            long[] first = this.samples.peekFirst();
            long[] last = this.samples.peekLast();
            double seconds = (last[0] - first[0]) / 1.0E9;
            long ticks = last[1] - first[1];
            if (seconds <= 0.0 || ticks < 0) {
                return Float.NaN;
            }
            return (float) Math.min(20.0, ticks / seconds);
        }
    }

    private int ping() {
        ClientPacketListener connection = mc.getConnection();
        PlayerInfo info = connection == null || mc.player == null ? null : connection.getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    private static int tpsColour(float tps) {
        return Float.isNaN(tps) ? UxRender.WHITE : tps >= 18.0F ? UxRender.GREEN : tps >= 12.0F ? UxRender.ORANGE : UxRender.RED;
    }

    private static int pingColour(int ping) {
        return ping < 0 ? UxRender.WHITE : ping < 100 ? UxRender.GREEN : ping < 250 ? UxRender.ORANGE : UxRender.RED;
    }

    @EventTarget
    @LowestPriority
    public void onRender2D(EventRender2DOffset event) {
        if (!this.isEnabled() || mc.player == null || HudState.isDebugOpen() || HudState.isHudHidden() || !this.hudElement.isShown()) {
            return;
        }
        int ping = this.ping();
        float tps = this.tps();
        String pingText = (ping < 0 ? "-" : Integer.toString(ping)) + " ms";
        String gap = "   ";
        String tpsText = (Float.isNaN(tps) ? "-" : String.format(Locale.ROOT, "%.1f", tps)) + " TPS";

        TrueTypeFont font = ResourceRegistry.JelloLightFont18;
        TrueTypeFont shadow = ResourceRegistry.JelloLightFont18_1;
        // Centred on x = 85 like Coords, one line below it.
        int centreX = 85;
        int y = event.getYOffset() + 24;
        int width = font.getWidth(pingText + gap + tpsText);
        int height = font.getHeight();
        int x = centreX - width / 2;
        this.hudElement.track(x, y, width, height);
        this.hudElement.pushPlacement();

        int tpsX = x + font.getWidth(pingText + gap);
        RenderUtil.drawString(shadow, (float) x, (float) y, pingText, RenderUtil2.applyAlpha(-16777216, 0.5F));
        RenderUtil.drawString(shadow, (float) tpsX, (float) y, tpsText, RenderUtil2.applyAlpha(-16777216, 0.5F));
        RenderUtil.drawString(font, (float) x, (float) y, pingText, RenderUtil2.applyAlpha(pingColour(ping), 0.9F));
        RenderUtil.drawString(font, (float) tpsX, (float) y, tpsText, RenderUtil2.applyAlpha(tpsColour(tps), 0.9F));

        this.hudElement.popPlacement();
    }
}
