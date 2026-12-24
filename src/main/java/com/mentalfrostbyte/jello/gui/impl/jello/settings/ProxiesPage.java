package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.network.proxy.ProxyTester;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Jello Settings › Proxies (board 01): the player's proxies, each with its type and address, what uses it, its last Test
 * and Test / Edit; "Add proxy"; then the rule for which proxy a connection uses, and where the passwords are kept. Add and
 * Edit open {@link ProxyEditScreen}. Test runs off the render thread and keeps its result with the proxy.
 */
public final class ProxiesPage implements SettingsPage {
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F);
    private static final int FAINT = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F);
    private static final int TILE = 0xFFF1F2F4;
    private static final int CARD = 0xFFF4F5F7;
    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36};

    /** Proxies whose Test is running, by id. */
    private static final Set<String> TESTING = ConcurrentHashMap.newKeySet();

    /** The category's id in Jello Settings: the same in every language, unlike {@link #categoryName}. */
    static final String ID = "Proxies";

    public static String categoryName() {
        return JelloText.t("settings.proxies", "Proxies");
    }

    public static String categoryDescription() {
        return JelloText.t("settings.proxies.description", "Send Multiplayer connections through a proxy, chosen per server or per account.");
    }

    /** Opens Jello Settings at Proxies ("Manage proxies…" in the Alt Manager and the server list). */
    public static void openSettings() {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        int index = settings.categoryIndex(ID);
        if (index >= 0) {
            settings.showCategory(index);
        }
        SigmaScreenHost.open(settings);
    }

    /** Runs Test on {@code entry} in the background and keeps the result with it. */
    static void test(ProxyEntry entry) {
        if (!TESTING.add(entry.id())) {
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                ProxyStore store = ProxyStore.get();
                store.setLastTest(entry.id(), ProxyTester.test(entry, store.password(entry.id())));
            } finally {
                TESTING.remove(entry.id());
            }
        }, "Jello proxy test");
        thread.setDaemon(true);
        thread.start();
    }

    static boolean testing(String id) {
        return TESTING.contains(id);
    }

    /** Opens the server rules, from a row above the proxies (the Jello Hub's "Servers and proxies"); null leaves it out. */
    private final @Nullable Runnable rules;

    ProxiesPage(@Nullable Runnable rules) {
        this.rules = rules;
    }

    // Sizes for this window (measure()).
    private float k;
    private int width;
    private TrueTypeFont headerFont;
    private TrueTypeFont nameFont;
    private TrueTypeFont subFont;
    private TrueTypeFont cardFont;
    private TrueTypeFont noteFont;
    private int headerH;
    private int rowH;
    private int tile;
    private int gap;
    private int buttonH;
    private int cardH;
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(int mx, int my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    private int m(int compact, int full) {
        return Math.round(JelloSettingsScreen.size(compact, full, this.k));
    }

    private TrueTypeFont light(int compact, int full) {
        float size = JelloSettingsScreen.size(compact, full, this.k);
        int best = 0;
        for (int i = 1; i < LIGHT_SIZES.length; i++) {
            if (Math.abs(LIGHT_SIZES[i] - size) < Math.abs(LIGHT_SIZES[best] - size)) {
                best = i;
            }
        }
        return LIGHT[best];
    }

    @Override
    public int measure(float k, int width) {
        this.k = k;
        this.width = width;
        this.headerFont = this.light(12, 18);
        this.nameFont = this.light(14, 25);
        this.subFont = this.light(12, 18);
        this.cardFont = this.light(14, 20);
        this.noteFont = this.light(12, 18);
        this.headerH = this.m(26, 44);
        this.rowH = this.m(50, 92);
        this.tile = this.m(28, 52);
        this.gap = this.m(10, 20);
        this.buttonH = this.m(22, 40);
        this.cardH = this.m(52, 92);
        int count = Math.max(1, ProxyStore.get().proxies().size());
        int noteLines = wrap(this.noteFont, rule(), width).size() + wrap(this.noteFont, ProxyUi.vaultLine(), width - this.m(14, 26)).size();
        return (this.rules != null ? this.headerH + this.rowH + this.gap : 0) + this.headerH + count * this.rowH + 2 * this.gap + this.headerH + this.cardH + this.gap
                + noteLines * (this.noteFont.getHeight() + this.m(2, 5)) + 2 * this.gap;
    }

    private static String rule() {
        return JelloText.t("settings.proxies.rule",
                "\"No proxy\" on a server beats the account's proxy. Server-list pings, Auto Reconnect and server transfers use the same proxy as the join. If a proxy fails, Jello stops and says why; it never connects directly instead.");
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        this.hits.clear();
        int right = x + this.width;
        int y = top;
        if (this.rules != null) {
            GuiUx.text(this.headerFont, x, y + (this.headerH - this.headerFont.getHeight()) / 2.0F,
                    JelloText.t("settings.servers.rules", "SERVER RULES"), UxRender.alpha(SUB, alpha));
            y += this.headerH;
            float open = this.button(right, y + (this.rowH - this.buttonH) / 2.0F, JelloText.t("settings.open", "Open"), false, false, alpha,
                    mouseX, mouseY, hover, this.rules);
            GuiUx.text(this.subFont, x, y + (this.rowH - this.subFont.getHeight()) / 2.0F, ProxyUi.fit(this.subFont,
                    JelloText.t("settings.notifications.serverRules.sub", "What each server's own rules say about Jello Legit's modules"), open - this.gap - x),
                    UxRender.alpha(INK, alpha));
            y += this.rowH + this.gap;
        }
        GuiUx.text(this.headerFont, x, y + (this.headerH - this.headerFont.getHeight()) / 2.0F,
                JelloText.t("settings.proxies.yours", "YOUR PROXIES"), UxRender.alpha(SUB, alpha));
        this.button(right, y + (this.headerH - this.buttonH) / 2.0F, JelloText.t("settings.proxies.add", "Add proxy"), true, true, alpha,
                mouseX, mouseY, hover, () -> ProxyEditScreen.open(null));
        y += this.headerH;

        ProxyStore store = ProxyStore.get();
        List<ProxyEntry> proxies = store.proxies();
        if (proxies.isEmpty()) {
            GuiUx.text(this.subFont, x, y + (this.rowH - this.subFont.getHeight()) / 2.0F,
                    JelloText.t("settings.proxies.none", "No proxies yet. Add one, then pick it for a server or an account."), UxRender.alpha(SUB, alpha));
            y += this.rowH;
        }
        for (ProxyEntry proxy : proxies) {
            this.row(store, proxy, x, y, right, alpha, mouseX, mouseY, hover);
            y += this.rowH;
        }
        y += 2 * this.gap;

        GuiUx.text(this.headerFont, x, y + (this.headerH - this.headerFont.getHeight()) / 2.0F,
                JelloText.t("settings.proxies.which", "WHICH PROXY A CONNECTION USES"), UxRender.alpha(SUB, alpha));
        y += this.headerH;
        this.steps(x, y, alpha);
        y += this.cardH + this.gap;

        int lineH = this.noteFont.getHeight() + this.m(2, 5);
        for (String line : wrap(this.noteFont, rule(), this.width)) {
            GuiUx.text(this.noteFont, x, y, line, UxRender.alpha(SUB, alpha));
            y += lineH;
        }
        y += this.gap;
        int lockW = this.m(14, 26);
        UxIcons.LOCK.draw(x + lockW / 2.0F - 3, y + this.noteFont.getHeight() / 2.0F, this.m(10, 15), UxRender.alpha(SUB, alpha));
        for (String line : wrap(this.noteFont, ProxyUi.vaultLine(), this.width - lockW)) {
            GuiUx.text(this.noteFont, x + lockW, y, line, UxRender.alpha(SUB, alpha));
            y += lineH;
        }
    }

    private void row(ProxyStore store, ProxyEntry proxy, int x, int y, int right, float alpha, int mouseX, int mouseY, boolean hover) {
        int[] usage = store.usage(proxy.id());
        boolean used = usage[0] + usage[1] > 0;
        float ty = y + (this.rowH - this.tile) / 2.0F;
        UxRender.round(x, ty, this.tile, this.tile, this.tile * (GuiUx.six() ? 0.22F : 0.08F),
                UxRender.alpha(used ? GuiUx.accent() : TILE, alpha));
        ProxyUi.relay(x + this.tile / 2.0F, ty + this.tile / 2.0F, this.tile * 0.55F, UxRender.alpha(used ? 0xFFFFFFFF : 0xFF69707C, alpha));

        // the right side: Edit, Test, then the last Test's result
        String edit = JelloText.t("settings.proxies.edit", "Edit");
        int editW = GuiUx.width(this.subFont, edit);
        float mid = y + this.rowH / 2.0F;
        int ex = right - editW - this.m(4, 10);
        this.link(ex, mid - this.subFont.getHeight() / 2.0F, edit, alpha, mouseX, mouseY, hover, () -> ProxyEditScreen.open(proxy));
        float testRight = ex - this.m(14, 30);
        float testX = this.button(testRight, mid - this.buttonH / 2.0F, JelloText.t("settings.proxies.test", "Test"), false, false, alpha,
                mouseX, mouseY, hover, () -> test(proxy));
        ProxyUi.Status status = ProxyUi.status(proxy.lastTest(), proxy.type(), testing(proxy.id()));
        float statusRoom = (testX - this.gap) - (x + this.tile + this.m(12, 20)) - this.m(120, 260);
        String statusText = ProxyUi.fit(this.subFont, status.text(), Math.max(40, statusRoom));
        int sw = GuiUx.width(this.subFont, statusText);
        float sx = testX - this.gap - sw;
        GuiUx.text(this.subFont, sx, mid - this.subFont.getHeight() / 2.0F, statusText,
                UxRender.alpha(status.color() == ProxyUi.GREY ? SUB : status.color(), alpha));
        float dot = this.m(3, 4);
        UxRender.circle(sx - dot * 3, mid, dot, UxRender.alpha(status.color(), alpha));

        // the left side: name and type, then what uses it
        int tx = x + this.tile + this.m(12, 20);
        float textRight = sx - dot * 6;
        int lineGap = this.m(2, 6);
        int block = this.nameFont.getHeight() + lineGap + this.subFont.getHeight();
        float top = y + (this.rowH - block) / 2.0F;
        String name = ProxyUi.fit(this.nameFont, proxy.label(), (textRight - tx) * 0.6F);
        GuiUx.text(this.nameFont, tx, top, name, UxRender.alpha(INK, alpha));
        int nameW = GuiUx.width(this.nameFont, name + " ");
        GuiUx.text(this.subFont, tx + nameW, top + this.nameFont.getHeight() - this.subFont.getHeight() - this.m(0, 2),
                ProxyUi.fit(this.subFont, ProxyUi.typeLine(proxy), textRight - tx - nameW), UxRender.alpha(SUB, alpha));
        GuiUx.text(this.subFont, tx, top + this.nameFont.getHeight() + lineGap,
                ProxyUi.fit(this.subFont, ProxyUi.usageLine(usage), textRight - tx), UxRender.alpha(SUB, alpha));
        UxRender.hairline(x, y + this.rowH - 1, this.width, UxRender.alpha(ProxyUi.HAIRLINE, alpha));
    }

    /** The three steps: the server's choice, the account's proxy, direct. */
    private void steps(int x, int y, float alpha) {
        String[][] steps = {
                {JelloText.t("settings.proxies.step1", "The server's choice"), JelloText.t("settings.proxies.step1.sub", "set in the server list")},
                {JelloText.t("settings.proxies.step2", "The account's proxy"), JelloText.t("settings.proxies.step2.sub", "set in the Alt Manager")},
                {JelloText.t("settings.proxies.step3", "Direct"), JelloText.t("settings.proxies.step3.sub", "when neither has one")}};
        int arrow = this.m(22, 39);
        float cw = (this.width - 2 * arrow) / 3.0F;
        float r = ProxyUi.corner(this.k);
        float pad = this.m(10, 18);
        float badge = this.m(16, 26);
        for (int i = 0; i < 3; i++) {
            float cx = x + i * (cw + arrow);
            UxRender.round(cx, y, cw, this.cardH, r, UxRender.alpha(CARD, alpha));
            float by = y + pad;
            UxRender.circle(cx + pad + badge / 2.0F, by + badge / 2.0F, badge / 2.0F,
                    UxRender.alpha(UxRender.mix(GuiUx.accent(), 0xFFFFFFFF, 0.86F), alpha));
            String n = String.valueOf(i + 1);
            GuiUx.text(this.subFont, cx + pad + (badge - GuiUx.width(this.subFont, n)) / 2.0F, by + (badge - this.subFont.getHeight()) / 2.0F,
                    n, UxRender.alpha(GuiUx.accent(), alpha));
            float tx = cx + pad + badge + this.m(6, 10);
            GuiUx.text(this.cardFont, tx, by + (badge - this.cardFont.getHeight()) / 2.0F,
                    ProxyUi.fit(this.cardFont, steps[i][0], cx + cw - pad - tx), UxRender.alpha(INK, alpha));
            GuiUx.text(this.subFont, tx, by + badge + this.m(4, 8), ProxyUi.fit(this.subFont, steps[i][1], cx + cw - pad - tx),
                    UxRender.alpha(SUB, alpha));
            if (i < 2) {
                UxIcons.CHEVRON_RIGHT.draw(cx + cw + arrow / 2.0F, y + this.cardH / 2.0F, this.m(10, 16), UxRender.alpha(FAINT, alpha));
            }
        }
    }

    /** A button whose right edge is {@code right}; returns its left edge. */
    private float button(float right, float y, String label, boolean primary, boolean plus, float alpha, int mouseX, int mouseY,
                         boolean hover, Runnable action) {
        int pad = this.m(10, 20);
        int icon = plus ? this.m(12, 22) : 0;
        float w = pad + icon + GuiUx.width(this.subFont, label) + pad;
        float x = right - w;
        boolean over = hover && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + this.buttonH;
        int bg = primary ? GuiUx.accent() : 0xFFF0F1F4;
        UxRender.round(x, y, w, this.buttonH, ProxyUi.pill(this.buttonH),
                UxRender.alpha(over ? UxRender.mix(bg, 0xFF000000, primary ? 0.08F : 0.04F) : bg, alpha));
        int fg = primary ? 0xFFFFFFFF : INK;
        if (plus) {
            UxIcons.PLUS.draw(x + pad + icon / 2.0F - this.m(2, 4), y + this.buttonH / 2.0F, this.m(8, 13), UxRender.alpha(fg, alpha));
        }
        GuiUx.text(this.subFont, x + pad + icon, y + (this.buttonH - this.subFont.getHeight()) / 2.0F, label, UxRender.alpha(fg, alpha));
        this.hits.add(new Hit(x, y, w, this.buttonH, action));
        return x;
    }

    private void link(float x, float y, String text, float alpha, int mouseX, int mouseY, boolean hover, Runnable action) {
        int w = GuiUx.width(this.subFont, text);
        int h = this.subFont.getHeight();
        boolean over = hover && mouseX >= x - 6 && mouseX < x + w + 6 && mouseY >= y - 8 && mouseY < y + h + 8;
        int color = GuiUx.accent();
        GuiUx.text(this.subFont, x, y, text, UxRender.alpha(over ? UxRender.mix(color, 0xFF000000, 0.15F) : color, alpha));
        this.hits.add(new Hit(x - 6, y - 8, w + 12, h + 16, action));
    }

    static List<String> wrap(TrueTypeFont font, String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (GuiUx.width(font, next) > width && !line.isEmpty()) {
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

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public boolean click(int mouseX, int mouseY) {
        for (Hit hit : List.copyOf(this.hits)) {
            if (hit.in(mouseX, mouseY)) {
                UxRender.sound("clicksound");
                hit.action().run();
                return true;
            }
        }
        return false;
    }
}
