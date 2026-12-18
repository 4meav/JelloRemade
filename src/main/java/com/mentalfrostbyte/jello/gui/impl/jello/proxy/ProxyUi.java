package com.mentalfrostbyte.jello.gui.impl.jello.proxy;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.network.proxy.ProxyType;
import org.jetbrains.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * The small pieces every proxy screen shares (boards 01–04): the relay mark, the "via …" tag, the lines that describe a
 * proxy and its last Test, and the corner radius that differs between the Jello 6 and Jello 5 looks.
 */
public final class ProxyUi {
    public static final int GREEN = 0xFF2FB065;
    public static final int RED = 0xFFE5484D;
    public static final int GREY = 0xFF9AA1AC;
    public static final int FIELD = 0xFFF1F2F4;
    public static final int HAIRLINE = 0xFFECEDF0;

    private ProxyUi() {
    }

    /** A pill's radius in Jello 6; Jello 5 keeps small square corners. */
    public static float pill(float h) {
        return GuiUx.six() ? h / 2.0F : Math.min(4.0F, h / 2.0F);
    }

    /** A field's or card's radius: 10 in Jello 6, 4 in Jello 5 (at 1080p; {@code k} scales it). */
    public static float corner(float k) {
        return (GuiUx.six() ? 10.0F : 4.0F) * (0.6F + 0.4F * k);
    }

    /** The relay mark: two rings joined through a small box, {@code size} wide, centred at (cx, cy). */
    public static void relay(float cx, float cy, float size, int color) {
        float r = size * 0.14F;
        float t = Math.max(1.0F, size * 0.08F);
        float bw = size * 0.34F;
        float bh = size * 0.34F;
        float lx = cx - size / 2.0F + r;
        float rx = cx + size / 2.0F - r;
        UxRender.roundStroke(lx - r, cy - r, 2 * r, 2 * r, r, t, color);
        UxRender.roundStroke(rx - r, cy - r, 2 * r, 2 * r, r, t, color);
        UxRender.roundStroke(cx - bw / 2.0F, cy - bh / 2.0F, bw, bh, bh * 0.25F, t, color);
        UxRender.line(lx + r, cy, cx - bw / 2.0F, cy, t, color, false);
        UxRender.line(cx + bw / 2.0F, cy, rx - r, cy, t, color, false);
    }

    /** A chevron pointing down, {@code size} wide, centred at (cx, cy). */
    public static void chevronDown(float cx, float cy, float size, int color) {
        float h = size * 0.5F;
        UxRender.polyline(new float[]{cx - size / 2.0F, cy - h / 2.0F, cx, cy + h / 2.0F, cx + size / 2.0F, cy - h / 2.0F},
                Math.max(1.2F, size * 0.14F), color);
    }

    /**
     * A tag: the relay mark and {@code text}, blue for a proxy in use, grey for "no proxy". Returns its width.
     *
     * @param h the tag's height
     */
    public static float tag(TrueTypeFont font, float x, float y, float h, String text, boolean accent, float alpha) {
        float pad = h * 0.42F;
        float icon = h * 0.62F;
        float w = pad + icon + h * 0.24F + GuiUx.width(font, text) + pad;
        int bg = accent ? UxRender.mix(GuiUx.accent(), 0xFFFFFFFF, 0.88F) : FIELD;
        int fg = accent ? GuiUx.accent() : GREY;
        UxRender.round(x, y, w, h, pill(h), UxRender.alpha(bg, alpha));
        relay(x + pad + icon / 2.0F, y + h / 2.0F, icon, UxRender.alpha(fg, alpha));
        GuiUx.text(font, x + pad + icon + h * 0.24F, y + (h - font.getHeight()) / 2.0F, text, UxRender.alpha(fg, alpha));
        return w;
    }

    /** The width {@link #tag} takes for {@code text}. */
    public static float tagWidth(TrueTypeFont font, float h, String text) {
        return h * 0.42F * 2 + h * 0.62F + h * 0.24F + GuiUx.width(font, text);
    }

    /** "SOCKS5 · 127.0.0.1:1080 · login". */
    public static String typeLine(ProxyEntry entry) {
        String line = entry.type().label() + " · " + entry.address();
        if (entry.hasLogin()) {
            line += " · " + (entry.type().hasPassword() ? JelloText.t("proxy.ui.login", "login") : JelloText.t("proxy.ui.userId", "user ID"));
        }
        return line;
    }

    /** "Used by 2 servers · 1 account", or "Not used by any server or account". */
    public static String usageLine(int[] usage) {
        int servers = usage[0];
        int accounts = usage[1];
        if (servers == 0 && accounts == 0) {
            return JelloText.t("proxy.ui.unused", "Not used by any server or account");
        }
        String s = servers == 1 ? JelloText.t("proxy.ui.oneServer", "1 server") : JelloText.t("proxy.ui.servers", "{0} servers", servers);
        String a = accounts == 1 ? JelloText.t("proxy.ui.oneAccount", "1 account") : JelloText.t("proxy.ui.accounts", "{0} accounts", accounts);
        String which = servers == 0 ? a : accounts == 0 ? s : s + " · " + a;
        return JelloText.t("proxy.ui.usedBy", "Used by {0}", which);
    }

    /** What a Test said, short: for the proxy list. */
    public record Status(String text, int color) {
    }

    public static Status status(@Nullable ProxyEntry.TestResult result, ProxyType type, boolean testing) {
        if (testing) {
            return new Status(JelloText.t("proxy.ui.testing", "Testing…"), GREY);
        }
        if (result == null) {
            return new Status(JelloText.t("proxy.ui.untested", "Not tested yet"), GREY);
        }
        if (!result.ok()) {
            return new Status(result.failure().title(type), RED);
        }
        String exit = result.exitIp() != null
                ? JelloText.t("proxy.ui.exit", "exit {0}", result.exitIp())
                : JelloText.t("proxy.ui.exitUnknown", "exit IP unknown");
        return new Status(JelloText.t("proxy.ui.latency", "{0} ms", result.latencyMs()) + " · " + exit, GREEN);
    }

    /** What a Test said, in full: for the edit sheet ("38 ms to the proxy · exit IP 203.0.113.24"). */
    public static String detail(ProxyEntry.TestResult result, ProxyType type) {
        if (!result.ok()) {
            String title = result.failure().title(type);
            return result.detail() == null || result.detail().isBlank() ? title : title + ": " + result.detail();
        }
        String to = JelloText.t("proxy.ui.toProxy", "{0} ms to the proxy", result.latencyMs());
        if (result.exitIp() != null) {
            return to + " · " + JelloText.t("proxy.ui.exitIp", "exit IP {0}", result.exitIp());
        }
        String why = result.detail() == null ? "" : " (" + result.detail() + ")";
        return to + " · " + JelloText.t("proxy.ui.exitUnknown", "exit IP unknown") + why;
    }

    /** "Kept in Windows Credential Manager", or that the vault is memory only on this system. */
    public static String vaultLine() {
        ProxyStore store = ProxyStore.get();
        return store.secrets().persistent()
                ? JelloText.t("proxy.ui.vault", "Proxy passwords are kept in {0}, not in Jello's files. Microsoft sign-in, skins and Orbit never use these proxies.",
                store.secrets().displayName())
                : JelloText.t("proxy.ui.vaultMemory", "Proxy passwords are kept in memory only on this system, so they are asked for again after a restart. Microsoft sign-in, skins and Orbit never use these proxies.");
    }

    /** Cuts {@code text} with "..." to fit {@code width}. */
    public static String fit(TrueTypeFont font, String text, float width) {
        if (GuiUx.width(font, text) <= width) {
            return text;
        }
        int dots = GuiUx.width(font, "...");
        int end = text.length();
        while (end > 0 && GuiUx.width(font, text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }
}
