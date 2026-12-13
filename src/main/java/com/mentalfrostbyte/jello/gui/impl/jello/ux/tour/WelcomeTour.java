package com.mentalfrostbyte.jello.gui.impl.jello.ux.tour;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DevRuns;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The one-time welcome tour: four pages (ClickGUI key, the Spotlight, waypoint Goto, the HUD editor) with vector
 * illustrations, sliding between pages on a spring. Shown once, the first time a world is joined in Jello mode;
 * "seen" is kept in {@code sigma5/ux.json}. Reopen it from the Spotlight ("Welcome tour").
 */
public class WelcomeTour extends Screen {
    private static final float W = 600;
    private static final float H = 476;
    private static final float ART_H = 222;
    private static int worldTicks;

    private record Page(String title, String body, UxIcons icon) {
    }

    private final List<Page> pages = new ArrayList<>();
    private int page;
    private final Spring slide = new Spring(0, Spring.SOFT_OMEGA);
    private final Spring open = new Spring(0, Spring.BOUNCY_OMEGA);
    private final Spring hoverNext = new Spring(0, Spring.FAST_OMEGA);
    private final Spring hoverBack = new Spring(0, Spring.FAST_OMEGA);
    private final Spring hoverSkip = new Spring(0, Spring.FAST_OMEGA);
    private int mouseX = -1;
    private int mouseY = -1;
    private boolean closed;

    public WelcomeTour() {
        super("Welcome");
        this.setListening(false);
        UxRender.blur();
        String clickGui = PaletteIndex.keyLabel(keyFor(KeyManager.CLICK_GUI_SCREEN, "key.keyboard.right.shift"));
        String palette = PaletteIndex.keyLabel(keyFor(KeyManager.SPOTLIGHT_SCREEN, KeyManager.DEFAULT_SPOTLIGHT_KEY));
        this.pages.add(new Page("Welcome to Jello", "Press " + clickGui + " any time to open the ClickGUI. Click a module to turn it on; right-click it for its settings.", UxIcons.MODULE));
        this.pages.add(new Page("Search everything", "Press " + palette + " for the Spotlight. Type a few letters of a module, setting, waypoint, command or friend, then press Return.", UxIcons.SEARCH));
        this.pages.add(new Page("Go anywhere", "Open Jello Maps, click a waypoint and press Go. Baritone walks you there while the pill at the top shows the distance and ETA.", UxIcons.GO));
        this.pages.add(new Page("Make the HUD yours", "Open the HUD editor from the Spotlight to drag, hide and layer every HUD element, the status pill included.", UxIcons.HUD));
        this.open.target(1);
    }

    private static String keyFor(String screen, String fallback) {
        Client client = Client.getInstance();
        if (client.moduleManager == null) {
            return fallback;
        }
        String key = client.moduleManager.getKeyManager().getKeybindFor(screen);
        return key == null ? fallback : key;
    }

    public static void open() {
        UxScreens.open(WelcomeTour::new);
    }

    /** Client tick: opens the tour once, a few seconds after the first world join in Jello mode (not in harness runs). */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            worldTicks = 0;
            return;
        }
        worldTicks++;
        if (worldTicks == 80 && mc.gui.screen() == null && !UxStore.tourSeen()
                && !DevRuns.automated()) {
            open();
        }
    }

    // ---- navigation ----

    public void go(int to) {
        if (to < 0) {
            return;
        }
        if (to >= this.pages.size()) {
            this.finish();
            return;
        }
        this.page = to;
        this.slide.target(to);
        UxRender.sound("click");
    }

    public void finish() {
        if (!this.closed) {
            this.closed = true;
            UxStore.setTourSeen(true);
            UxScreens.beginClose(this.open);
        }
    }

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        switch (key) {
            case 256 -> this.finish();
            case 262, 257, 335, 32 -> this.go(this.page + 1);
            case 263 -> this.go(this.page - 1);
            default -> {
            }
        }
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    private float cardX() {
        return (this.widthA - W) / 2.0F;
    }

    private float cardY() {
        return (this.heightA - H) / 2.0F;
    }

    private boolean in(float[] r) {
        return r != null && this.mouseX >= r[0] && this.mouseX <= r[0] + r[2] && this.mouseY >= r[1] && this.mouseY <= r[1] + r[3];
    }

    private float[] nextRect() {
        String label = this.page == this.pages.size() - 1 ? "Get started" : "Next";
        float w = UxRender.width(UxRender.LIGHT18, label) + 48;
        return new float[]{this.cardX() + W - 28 - w, this.cardY() + H - 58, w, 36};
    }

    private float[] backRect() {
        float[] next = this.nextRect();
        float w = UxRender.width(UxRender.LIGHT18, "Back") + 36;
        return this.page == 0 ? null : new float[]{next[0] - 10 - w, next[1], w, 36};
    }

    private float[] skipRect() {
        return new float[]{this.cardX() + 24, this.cardY() + H - 58, UxRender.width(UxRender.LIGHT14, "Skip tour") + 16, 36};
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.closed) {
            return true;
        }
        if (this.in(this.nextRect())) {
            this.go(this.page + 1);
        } else if (this.in(this.backRect())) {
            this.go(this.page - 1);
        } else if (this.in(this.skipRect())) {
            this.finish();
        }
        return true;
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        if (this.closed && UxScreens.closeFinished(this, this.open)) {
            return;
        }
        float o = Math.max(0, Math.min(1, this.open.get()));
        float cx = this.cardX(), cy = this.cardY();
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(UxRender.TEXT, 0.2F * Math.min(1, o)));
        GL11.glPushMatrix();
        float s = 0.9F + 0.1F * o;
        GL11.glTranslatef(cx + W / 2, cy + H / 2, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-cx - W / 2, -cy - H / 2, 0);
        float a = Math.min(1, o);
        UxRender.shadow(cx, cy, W, H, 18, 30, 8, 0.14F * a);
        UxRender.round(cx, cy, W, H, 18, alpha(UxRender.WHITE, a));

        float slide = this.slide.get();
        UxRender.clip(cx, cy, W, H - 72);
        for (int i = 0; i < this.pages.size(); i++) {
            float dx = (i - slide) * W;
            if (Math.abs(dx) >= W) {
                continue;
            }
            float pa = a * (1 - Math.min(1, Math.abs(i - slide)) * 0.6F);
            this.drawPage(i, cx + dx, cy, pa);
        }
        UxRender.unclip();

        // dots: the current one stretches into a pill
        float dotsW = this.pages.size() * 14 - 7 + 12;
        float dx0 = cx + W / 2 - dotsW / 2;
        float x = dx0;
        for (int i = 0; i < this.pages.size(); i++) {
            float near = Math.max(0, 1 - Math.abs(i - slide));
            float w = 7 + 12 * near;
            UxRender.round(x, cy + H - 84, w, 7, 3.5F, alpha(UxRender.mix(UxRender.mix(UxRender.TEXT, UxRender.WHITE, 0.85F), UxRender.ACCENT, near), a));
            x += w + 7;
        }

        // buttons
        float[] skip = this.skipRect();
        float hs = this.hoverSkip.target(this.in(skip) ? 1 : 0).get();
        UxRender.text(UxRender.LIGHT14, skip[0] + 8, skip[1] + (36 - UxRender.height(UxRender.LIGHT14)) / 2.0F, "Skip tour", alpha(UxRender.TEXT, (0.4F + 0.3F * hs) * a));
        float[] back = this.backRect();
        if (back != null) {
            float hb = this.hoverBack.target(this.in(back) ? 1 : 0).get();
            UxRender.round(back[0], back[1], back[2], back[3], 18, alpha(UxRender.TEXT, (0.05F + 0.04F * hb) * a));
            UxRender.textCentered(UxRender.LIGHT18, back[0] + back[2] / 2, back[1] + (36 - UxRender.height(UxRender.LIGHT18)) / 2.0F, "Back", alpha(UxRender.TEXT, 0.7F * a));
        }
        float[] next = this.nextRect();
        float hn = this.hoverNext.target(this.in(next) ? 1 : 0).get();
        String label = this.page == this.pages.size() - 1 ? "Get started" : "Next";
        UxRender.shadow(next[0], next[1], next[2], next[3], 18, 12, 3, (0.15F + 0.1F * hn) * a);
        UxRender.round(next[0], next[1], next[2], next[3], 18, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.1F * hn), a));
        UxRender.text(UxRender.LIGHT18, next[0] + 18, next[1] + (36 - UxRender.height(UxRender.LIGHT18)) / 2.0F, label, alpha(UxRender.WHITE, a));
        UxIcons.CHEVRON_RIGHT.draw(next[0] + next[2] - 18, next[1] + 18, 14, alpha(UxRender.WHITE, a));
        GL11.glPopMatrix();
    }

    private void drawPage(int i, float x, float y, float a) {
        Page p = this.pages.get(i);
        // illustration band
        UxRender.round(x + 14, y + 14, W - 28, ART_H, 12, alpha(UxRender.ACCENT, 0.07F * a));
        UxRender.clip(x + 14, y + 14, W - 28, ART_H);
        switch (i) {
            case 0 -> Illustrations.clickGui(x + 14, y + 14, W - 28, ART_H, a);
            case 1 -> Illustrations.spotlight(x + 14, y + 14, W - 28, ART_H, a);
            case 2 -> Illustrations.map(x + 14, y + 14, W - 28, ART_H, a);
            default -> Illustrations.hud(x + 14, y + 14, W - 28, ART_H, a);
        }
        UxRender.unclip();
        float ty = y + 14 + ART_H + 22;
        p.icon().draw(x + 44, ty + 14, 20, alpha(UxRender.ACCENT, a));
        UxRender.text(UxRender.MEDIUM25, x + 66, ty, p.title(), alpha(UxRender.TEXT, 0.85F * a));
        ty += UxRender.height(UxRender.MEDIUM25) + 10;
        for (String line : wrap(p.body(), (int) (W - 80))) {
            UxRender.text(UxRender.LIGHT18, x + 34, ty, line, alpha(UxRender.TEXT, 0.55F * a));
            ty += UxRender.height(UxRender.LIGHT18) + 3;
        }
    }

    private static List<String> wrap(String text, int max) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (UxRender.width(UxRender.LIGHT18, next) > max && !line.isEmpty()) {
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

    @Override
    public int getFPS() {
        return 60;
    }

    /** For the dev harness. */
    public int page() {
        return this.page;
    }
}
