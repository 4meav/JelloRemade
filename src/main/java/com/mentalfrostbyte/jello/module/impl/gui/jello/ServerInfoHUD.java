package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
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

        Ui6Font font = HudLook.text();
        // Centred on x = 85 like Coords, one line below it.
        float centreX = 85.0F;
        float y = event.getYOffset() + 24.0F;
        float width = font.width(pingText + gap + tpsText, 18, HudLook.unit());
        float height = font.lineHeight(18, HudLook.unit());
        float x = centreX - width / 2.0F;
        this.hudElement.track(Math.round(x), Math.round(y), Math.round(width), Math.round(height));
        if (!this.hudElement.isMoved()) {
            com.mentalfrostbyte.jello.hud.HudColumn.reserve(Math.round(y + (height + 2.0F) * this.hudElement.scale()));
        }
        this.hudElement.pushPlacement();

        float tpsX = x + font.width(pingText + gap, 18, HudLook.unit());
        HudCanvas.draw(c -> {
            if (HudLook.six()) {
                HudLook.card(c, x - 10.0F, y - 2.0F, width + 20.0F, height + 4.0F);
            } else {
                // the same faint glow as the coordinates line above it
                int glow = Ui6Tokens.color("hud.coords.shadow", 0x12000000);
                float blur = Ui6Tokens.number("hud.coords.shadowBlur", 4.0F);
                c.textGlow(font, pingText, x, y, 18, glow, blur, Ui6Canvas.Align.LEFT);
                c.textGlow(font, tpsText, tpsX, y, 18, glow, blur, Ui6Canvas.Align.LEFT);
            }
            c.text(font, pingText, x, y, 18, HudLook.alpha(pingColour(ping), 0.9F));
            c.text(font, tpsText, tpsX, y, 18, HudLook.alpha(tpsColour(tps), 0.9F));
        });

        this.hudElement.popPlacement();
    }
}
