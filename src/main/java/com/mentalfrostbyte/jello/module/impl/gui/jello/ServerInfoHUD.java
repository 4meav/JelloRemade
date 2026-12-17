package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.Panels;
import com.mentalfrostbyte.jello.module.impl.gui.jello.panel.ServerClock;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.hud.ui6.HudCanvas;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowestPriority;

import java.util.Locale;

/**
 * New in the port (no 1.16 counterpart): ping and server TPS under Coords, in the Jello left column, movable in the HUD
 * editor. Off by default, so the HUD still matches the 1.16 references.
 * <ul>
 *   <li>Ping: the player's tab-list latency.</li>
 *   <li>TPS on a server: game ticks per real second between world-time packets (sent every 20 ticks), averaged over
 *       the last few, at most 20.</li>
 *   <li>TPS in singleplayer: the integrated server's own smoothed tick time, at most its tick rate.</li>
 *   <li>Lag warning: how long the server has sent nothing, once it passes "Warn after".</li>
 * </ul>
 * Green, then orange, then red as the server lags.
 */
public class ServerInfoHUD extends Module {
    /** What the lag warning adds under the line (window pixels). */
    private static final int WARNING_LINE = 20;
    private static final float WARNING_TEXT = 13.0F;
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.serverinfo");

    public ServerInfoHUD() {
        super(ModuleCategory.GUI, "ServerInfo HUD", "Shows your ping and the server's TPS");
        this.setAvailableOnClassic(false);
        this.registerSetting(new BooleanSetting("Ping", "Shows your ping", true));
        this.registerSetting(new BooleanSetting("TPS", "Shows the server's ticks per second", true));
        this.registerSetting(new BooleanSetting("Lag warning", "Says when the server has stopped answering", true));
        this.registerSetting(new NumberSetting<Float>("Warn after", "Seconds of silence before the warning", 1.5F, 1.0F, 10.0F, 0.5F));
        ServerClock.start();
        HudRegistry.register(this.hudElement);
    }

    /** Seconds the server has been silent when that is worth saying, else 0. */
    private float silent() {
        if (!this.getBooleanValueFromSettingName("Lag warning")) {
            return 0.0F;
        }
        float silence = ServerClock.silence();
        return silence >= this.getNumberValueBySettingName("Warn after") ? silence : 0.0F;
    }

    /** What the warning adds to the stack below, for Biome: 0 when there is none or this line was moved. */
    public int extraHeight() {
        return this.isEnabled() && this.hudElement.isShown() && !this.hudElement.isMoved() && this.silent() > 0.0F ? WARNING_LINE : 0;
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
        float tps = ServerClock.tps();
        String pingText = this.getBooleanValueFromSettingName("Ping") ? (ping < 0 ? "-" : Integer.toString(ping)) + " ms" : "";
        String tpsText = this.getBooleanValueFromSettingName("TPS")
                ? (Float.isNaN(tps) ? "-" : String.format(Locale.ROOT, "%.1f", tps)) + " TPS" : "";
        String gap = pingText.isEmpty() || tpsText.isEmpty() ? "" : "   ";
        float silent = this.silent();
        String warning = silent > 0.0F ? String.format(Locale.ROOT, "No server reply  %.1f s", silent) : "";
        if (pingText.isEmpty() && tpsText.isEmpty() && warning.isEmpty()) {
            return;
        }

        Ui6Font font = HudLook.text();
        // Centred on x = 85 like Coords, one line below it (two when Coords shows the other dimension).
        float centreX = 85.0F;
        Coords coords = (Coords) Client.getInstance().moduleManager.getModuleByClass(Coords.class);
        float y = event.getYOffset() + 24.0F + (coords == null ? 0 : coords.extraHeight());
        float line = font.width(pingText + gap + tpsText, 18, HudLook.unit());
        float height = font.lineHeight(18, HudLook.unit());
        float warningWidth = warning.isEmpty() ? 0.0F : HudLook.strong().width(warning, WARNING_TEXT, HudLook.unit());
        float width = Math.max(line, warningWidth);
        float total = height + (warning.isEmpty() ? 0 : WARNING_LINE);
        float x = centreX - width / 2.0F;
        float lineX = centreX - line / 2.0F;
        this.hudElement.track(Math.round(x), Math.round(y), Math.round(width), Math.round(total));
        if (!this.hudElement.isMoved()) {
            com.mentalfrostbyte.jello.hud.HudColumn.reserve(Math.round(y + (total + 2.0F) * this.hudElement.scale()));
        }
        this.hudElement.pushPlacement();

        float tpsX = lineX + font.width(pingText + gap, 18, HudLook.unit());
        HudCanvas.draw(c -> {
            if (HudLook.six()) {
                HudLook.card(c, x - 10.0F, y - 2.0F, width + 20.0F, total + 4.0F);
            } else {
                // the same faint glow as the coordinates line above it
                int glow = Ui6Tokens.color("hud.coords.shadow", 0x12000000);
                float blur = Ui6Tokens.number("hud.coords.shadowBlur", 4.0F);
                c.textGlow(font, pingText, lineX, y, 18, glow, blur, Ui6Canvas.Align.LEFT);
                c.textGlow(font, tpsText, tpsX, y, 18, glow, blur, Ui6Canvas.Align.LEFT);
            }
            c.text(font, pingText, lineX, y, 18, HudLook.alpha(pingColour(ping), 0.9F));
            c.text(font, tpsText, tpsX, y, 18, HudLook.alpha(tpsColour(tps), 0.9F));
            if (!warning.isEmpty()) {
                c.text(HudLook.strong(), warning, centreX, y + 22.0F, WARNING_TEXT, Panels.RED, Ui6Canvas.Align.CENTER);
            }
        });

        this.hudElement.popPlacement();
    }
}
