package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.newdawn.slick.TrueTypeFont;

/**
 * Jello Legit: the note beside a module's row when the server's rules lock it ("Off on Hypixel") or don't mention it
 * ("Hypixel's rules don't say"), after the pointer rests on the row or the player clicks a locked one. Rows report the hover
 * ({@link #hover}); the ClickGUI draws the note over everything at the end of its frame ({@link #draw}).
 */
public final class ServerRuleNote {
    public static final int RED = 0xFFE5484D;
    public static final int AMBER = 0xFFF5A524;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final long DELAY_MS = 350L;
    private static final long FADE_MS = 120L;
    private static final int MAX_W = 380;

    private static Module module;
    private static ServerRules.Verdict verdict;
    private static int mouseX;
    private static int mouseY;
    private static long since;
    private static long seen;

    private ServerRuleNote() {
    }

    static void hover(Module hovered, ServerRules.Verdict v, int x, int y) {
        long now = Util.getMillis();
        if (hovered != module || now - seen > 100L) {
            since = now;
        }
        module = hovered;
        verdict = v;
        mouseX = x;
        mouseY = y;
        seen = now;
    }

    /** A click on a locked row: the note at once, without the hover delay. */
    static void nudge(Module clicked) {
        if (clicked == module) {
            since = Util.getMillis() - DELAY_MS - FADE_MS;
        }
    }

    /** Draws the note while a marked row is under the pointer; {@code alpha} is the ClickGUI's fade. */
    public static void draw(float alpha) {
        long now = Util.getMillis();
        boolean script = module instanceof ServerLocks.Ruled;
        ServerRules.Server server = script ? ServerLocks.joined() : ServerLocks.here();
        if (module == null || server == null || now - seen > 100L || now - since < DELAY_MS) {
            return;
        }
        float a = alpha * Math.min(1.0F, (now - since - DELAY_MS) / (float) FADE_MS);
        TrueTypeFont font = ResourceRegistry.JelloLightFont18;
        boolean locked = verdict.locks();
        String title = locked ? JelloText.t("clickgui.rules.offOn", "Off on {0}", server.name())
                : verdict.stale() ? JelloText.t("clickgui.rules.mayHaveChanged", "{0}'s rules may have changed", server.name())
                : JelloText.t("clickgui.rules.dontSay", "{0}'s rules don't say", server.name());
        String checked = server.checked().format(DATE);
        String foot = locked && script && !ServerLocks.wanted(module) ? JelloText.t("clickgui.rules.checked", "Rules checked {0}.", checked)
                : locked ? JelloText.t("clickgui.rules.comesBack", "Comes back on when you leave. Rules checked {0}.", checked)
                : verdict.stale() ? JelloText.t("clickgui.rules.lastChecked", "Last checked {0}. It stays on: your call.", checked)
                : JelloText.t("clickgui.rules.yourCall", "It stays on: your call.");
        int icon = 16;
        int padX = 14;
        int padY = 10;
        int gap = 3;
        List<String> body = wrap(font, verdict.why(), MAX_W);
        List<String> footLines = wrap(font, foot, MAX_W);
        int w = icon + 8 + GuiUx.width(font, title);
        for (String line : body) {
            w = Math.max(w, GuiUx.width(font, line));
        }
        for (String line : footLines) {
            w = Math.max(w, GuiUx.width(font, line));
        }
        w += 2 * padX;
        int lh = font.getHeight() + gap;
        int h = 2 * padY + font.getHeight() + (body.size() + footLines.size()) * lh + gap;
        int screenW = Minecraft.getInstance().getWindow().getScreenWidth();
        int screenH = Minecraft.getInstance().getWindow().getScreenHeight();
        int x = Math.min(mouseX + 16, screenW - w - 8);
        int y = Math.min(mouseY + 14, screenH - h - 8);
        GuiUx.shadow(x, y, w, h, 10.0F, 0.25F * a);
        GuiUx.round(x, y, w, h, 10.0F, GuiUx.alpha(0xEB141820, a));
        int white = GuiUx.alpha(0xFFFFFFFF, a);
        (locked ? UxIcons.LOCK : UxIcons.ALERT).draw(x + padX + icon / 2.0F, y + padY + font.getHeight() / 2.0F, icon,
                GuiUx.alpha(locked ? RED : AMBER, a));
        GuiUx.text(font, x + padX + icon + 8, y + padY, title, white);
        int ty = y + padY + font.getHeight() + gap;
        for (String line : body) {
            GuiUx.text(font, x + padX, ty, line, GuiUx.alpha(0xFFFFFFFF, 0.85F * a));
            ty += lh;
        }
        ty += gap;
        for (String line : footLines) {
            GuiUx.text(font, x + padX, ty, line, GuiUx.alpha(0xFFFFFFFF, 0.6F * a));
            ty += lh;
        }
    }

    private static List<String> wrap(TrueTypeFont font, String text, int max) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && GuiUx.width(font, next) > max) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }
}
