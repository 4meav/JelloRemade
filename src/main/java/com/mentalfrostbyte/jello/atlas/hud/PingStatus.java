package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.compat.HudCompat;
import com.mentalfrostbyte.jello.atlas.hud.gfx.AtlasIcons;
import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.network.ping.Pings;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * The line under the crosshair (board 06) after a ping: sent ("Pinged for your party · 4 see it"), only you, off on this
 * server, nothing there, or slow down. A dark pill, 2.5 s, in the HUD's Jello 5 look.
 */
public final class PingStatus {
    private PingStatus() {
    }

    public static void register() {
        HudCompat.addLast(Identifier.fromNamespaceAndPath("sigma", "ping_status"), PingStatus::extract);
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Pings.Status status = Pings.status();
        Minecraft mc = Minecraft.getInstance();
        if (status == null || mc.player == null || HudState.isHudHidden() || mc.gui.screen() != null) {
            return;
        }
        long age = System.currentTimeMillis() - status.at();
        float alpha = Math.min(Math.min(1.0F, age / 120.0F), Math.min(1.0F, (Pings.STATUS_MILLIS - age) / 400.0F));
        if (alpha <= 0.01F) {
            return;
        }
        try (HudPainter p = new HudPainter(graphics)) {
            if (!p.enabled()) {
                return;
            }
            Ui6Canvas c = p.canvas();
            String text = status.text();
            int split = text.indexOf(" · ");
            String main = split < 0 ? text : text.substring(0, split);
            String rest = split < 0 ? "" : text.substring(split);
            float size = 15.0F;
            float mainW = HudStyle.medium().width(main, size);
            float restW = rest.isEmpty() ? 0.0F : HudStyle.light().width(rest, size);
            float h = 30.0F;
            float w = 14.0F + 16.0F + 8.0F + mainW + restW + 16.0F;
            float width = mc.getWindow().getWidth() / p.pixels();
            float height = mc.getWindow().getHeight() / p.pixels();
            float cx = width / 2.0F;
            float top = height / 2.0F + 50.0F;
            float left = cx - w / 2.0F;
            p.push();
            p.opacity(alpha);
            p.scale(PingMarks.BOARD, cx, height / 2.0F); // board 06's size, under the crosshair
            c.roundRect(left, top, w, h, h / 2.0F, 0xD92A2E36);
            float middle = top + h / 2.0F;
            int ink = switch (status.tone()) {
                case SENT -> 0xFF4CD07D;
                case ONLY_YOU -> 0xFF8FC1FF;
                case WARN -> 0xFFF2B33D;
            };
            String icon = switch (status.tone()) {
                case SENT -> "ping.check";
                case ONLY_YOU -> "ping.look";
                case WARN -> "ping.danger";
            };
            AtlasIcons.draw(c, p.pixels(), icon, left + 14.0F + 8.0F, middle, 16.0F, ink);
            float tx = left + 14.0F + 16.0F + 8.0F;
            p.text(HudStyle.medium(), main, tx, middle - HudStyle.medium().lineHeight(size) / 2.0F, size, 0xFFFFFFFF);
            if (!rest.isEmpty()) {
                p.text(HudStyle.light(), rest, tx + mainW, middle - HudStyle.light().lineHeight(size) / 2.0F, size,
                        HudStyle.onDark(0.7F));
            }
            p.pop();
        }
    }
}
