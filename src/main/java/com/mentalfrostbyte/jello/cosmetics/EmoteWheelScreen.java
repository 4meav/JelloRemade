package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementKeys;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;

/**
 * The emote wheel, over the game while the wheel key is held: eight slices round a white centre that names the
 * pointed-at emote, a status pill at the top, a short "how it works" card at the side. Letting go of the key plays
 * the emote under the cursor (a click does too); scrolling turns the page; Esc or letting go over the centre closes
 * it. Sized from the window height (the design is for 720 px).
 */
public final class EmoteWheelScreen extends Screen {
    private static final int OVERLAY = 0x470A1428;
    private static final int BLUE = 0xEB3D99F6;
    private static final int SLICE = 0xDBFFFFFF;
    private static final int INK = 0xFF1F2330;
    private static final int GREY = 0xFF6B6B72;
    private static final int ICON_BG = 0xFFEAF3FE;

    private final long openedAt = System.nanoTime();
    private int page;
    private int hovered = -1;
    private int mouseX;
    private int mouseY;
    private boolean keySeenDown;
    private boolean done;
    /** Dev harness: a slice shown as pointed at (-1: follow the mouse). */
    private int demoHover = -1;

    public EmoteWheelScreen() {
        super("Emote Wheel");
        this.setListening(false);
    }

    private float s() {
        return this.getHeightA() / 720.0F;
    }

    private int pages() {
        return Math.max(1, (CosmeticStore.wheel().size() + CosmeticStore.PAGE_SIZE - 1) / CosmeticStore.PAGE_SIZE);
    }

    private @Nullable Emote slot(int index) {
        List<Emote> wheel = CosmeticStore.wheel();
        int i = this.page * CosmeticStore.PAGE_SIZE + index;
        return index >= 0 && i < wheel.size() ? wheel.get(i) : null;
    }

    private float centreX() {
        return this.getWidthA() / 2.0F;
    }

    private float centreY() {
        return this.getHeightA() / 2.0F + 18.0F * this.s();
    }

    /** The slice under the cursor: any direction outside the centre circle counts. */
    private int sliceAt(int x, int y) {
        float dx = x - this.centreX();
        float dy = y - this.centreY();
        float r = 120.0F * this.s();
        if (dx * dx + dy * dy < r * r * 0.7F) {
            return -1;
        }
        double degrees = Math.toDegrees(Math.atan2(dx, -dy));
        int slice = (int) Math.floor(((degrees + 360.0 + 22.5) % 360.0) / 45.0);
        return slice & 7;
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.hovered = this.demoHover >= 0 ? this.demoHover : this.sliceAt(mouseX, mouseY);
    }

    /** Dev harness: points at {@code slice} on {@code page} without the mouse. */
    public void demo(int page, int slice) {
        this.page = Math.floorMod(page, this.pages());
        this.demoHover = slice;
        this.hovered = slice;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (mouseButton == 0) {
            this.choose(this.sliceAt(mouseX, mouseY));
            return true;
        }
        return super.onClick(mouseX, mouseY, mouseButton);
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        int pages = this.pages();
        if (pages > 1 && amount != 0.0F) {
            this.page = Math.floorMod(this.page + (amount < 0.0F ? 1 : -1), pages);
            UxRender.sound("clicksound");
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256) {
            this.choose(-1);
        }
    }

    /** Plays the emote in {@code slice} (none: just closes). */
    private void choose(int slice) {
        if (this.done) {
            return;
        }
        this.done = true;
        Emote emote = this.slot(slice);
        UxScreens.close();
        if (emote != null) {
            EmotePlayer.play(emote);
        }
    }

    @Override
    public int getFPS() {
        return 60;
    }

    @Override
    public void draw(float partialTicks) {
        // Letting go of the key plays what it points at (a keyboard bind; a mouse bind picks with a click).
        if (KeyMappingHelper.getBoundKeyOf(EmoteWheel.KEY).getType() == InputConstants.Type.KEYBOARD) {
            boolean down = MovementKeys.isPhysicallyDown(EmoteWheel.KEY);
            if (down) {
                this.keySeenDown = true;
            } else if (this.keySeenDown) {
                this.choose(this.hovered);
                return;
            }
        }

        float s = this.s();
        float appear = Emote.smooth((System.nanoTime() - this.openedAt) / 1.6E8F);
        float cx = this.centreX();
        float cy = this.centreY();
        float outer = 240.0F * s * (0.92F + 0.08F * appear);
        float inner = 120.0F * s;
        UxRender.rect(0.0F, 0.0F, this.getWidthA(), this.getHeightA(), UxRender.alpha(OVERLAY, appear));

        // Slices.
        float ringInner = inner + 4.0F * s;
        UxRender.shadow(cx - outer, cy - outer, outer * 2.0F, outer * 2.0F, outer, 26.0F * s, 6.0F * s, 0.18F * appear);
        for (int i = 0; i < 8; i++) {
            float start = i * 45.0F - 22.5F;
            boolean over = i == this.hovered && this.slot(i) != null;
            UxRender.sector(cx, cy, ringInner, 240.0F * s, start + 0.6F, start + 44.4F, 0.92F + 0.08F * appear,
                    UxRender.alpha(over ? BLUE : SLICE, appear));
        }
        // Labels.
        TrueTypeFont label = WardrobeFonts.light(17.0F * s);
        TrueTypeFont labelOn = WardrobeFonts.medium(17.0F * s);
        for (int i = 0; i < 8; i++) {
            Emote emote = this.slot(i);
            double a = Math.toRadians(i * 45.0);
            float lx = cx + (float) Math.sin(a) * 180.0F * s;
            float ly = cy - (float) Math.cos(a) * 180.0F * s;
            if (emote == null) {
                UxRender.circle(lx, ly, 2.5F * s, UxRender.alpha(0xFF9AA3B2, appear));
                continue;
            }
            boolean over = i == this.hovered;
            TrueTypeFont font = over ? labelOn : label;
            RenderUtil.drawString(font, lx - font.getWidth(emote.label()) / 2.0F, ly - font.getHeight() / 2.0F, emote.label(),
                    UxRender.alpha(over ? 0xFFFFFFFF : INK, appear));
        }

        // Centre.
        UxRender.shadow(cx - inner, cy - inner, inner * 2.0F, inner * 2.0F, inner, 16.0F * s, 4.0F * s, 0.14F * appear);
        UxRender.circle(cx, cy, inner, UxRender.alpha(0xFFFFFFFF, appear));
        Emote shown = this.slot(this.hovered);
        float iconY = cy - 34.0F * s;
        UxRender.circle(cx, iconY, 37.0F * s, UxRender.alpha(ICON_BG, appear));
        float time = (System.nanoTime() - this.openedAt) / 1.0E9F;
        if (shown != null) {
            float t = shown.loops() ? time : time % shown.seconds;
            EmoteFigure.draw(shown, t, cx, iconY, 50.0F * s, UxRender.alpha(UxRender.ACCENT, appear));
        } else {
            EmoteFigure.draw(Emote.WAVE, 0.6F, cx, iconY, 50.0F * s, UxRender.alpha(0xFFB7C3D3, appear));
        }
        TrueTypeFont nameFont = WardrobeFonts.light(28.0F * s);
        String name = shown != null ? shown.label() : JelloText.t("wardrobe.pickOne", "Pick one");
        RenderUtil.drawString(nameFont, cx - nameFont.getWidth(name) / 2.0F, cy + 12.0F * s, name, UxRender.alpha(INK, appear));
        TrueTypeFont small = WardrobeFonts.light(13.0F * s);
        int pages = this.pages();
        String pageText = pages > 1 ? JelloText.t("wardrobe.wheel.pageScroll", "Page {0} of {1} · scroll for more", this.page + 1, pages) : JelloText.t("wardrobe.wheel.release", "Release on one to play it");
        if (small.getWidth(pageText) > inner * 1.7F) {
            // Small windows: the short form stays inside the centre circle.
            pageText = pages > 1 ? JelloText.t("wardrobe.wheel.page", "Page {0} of {1}", this.page + 1, pages) : JelloText.t("wardrobe.wheel.releaseShort", "Release to play");
        }
        RenderUtil.drawString(small, cx - small.getWidth(pageText) / 2.0F, cy + 12.0F * s + nameFont.getHeight() + 4.0F * s, pageText,
                UxRender.alpha(GREY, appear));

        this.drawPill(cx, cy - outer - 30.0F * s - 44.0F * s, s, appear);
        // The card needs room beside the ring and type large enough to read (not at 480 px high).
        if (this.getWidthA() - (cx + outer) > 316.0F * s && s >= 0.8F) {
            this.drawHowTo(cx + outer + 56.0F * s, cy, s, appear);
        }
    }

    /** "Emotes · Hold B · release on one to play it", centred at the top. */
    private void drawPill(float cx, float y, float s, float appear) {
        String key = EmoteWheel.KEY.getTranslatedKeyMessage().getString();
        TrueTypeFont bold = WardrobeFonts.medium(15.0F * s);
        TrueTypeFont light = WardrobeFonts.light(14.0F * s);
        String title = JelloText.t("wardrobe.category.emotes", "Emotes");
        String hint = JelloText.t("wardrobe.wheel.holdRelease", "Hold {0} · release on one to play it", key);
        float h = 44.0F * s;
        float icon = 28.0F * s;
        float pad = 8.0F * s;
        float gap = 10.0F * s;
        float w = pad + icon + gap + bold.getWidth(title) + gap + light.getWidth(hint) + 18.0F * s;
        float x = cx - w / 2.0F;
        UxRender.shadow(x, y, w, h, h / 2.0F, 14.0F * s, 3.0F * s, 0.14F * appear);
        UxRender.round(x, y, w, h, h / 2.0F, UxRender.alpha(0xEBFFFFFF, appear));
        float iconCx = x + pad + icon / 2.0F;
        float iconCy = y + h / 2.0F;
        UxRender.circle(iconCx, iconCy, icon / 2.0F, UxRender.alpha(UxRender.ACCENT, appear));
        EmoteFigure.draw(Emote.WAVE, 0.55F, iconCx, iconCy, icon * 0.62F, UxRender.alpha(0xFFFFFFFF, appear));
        float tx = x + pad + icon + gap;
        RenderUtil.drawString(bold, tx, iconCy - bold.getHeight() / 2.0F, title, UxRender.alpha(INK, appear));
        RenderUtil.drawString(light, tx + bold.getWidth(title) + gap, iconCy - light.getHeight() / 2.0F, hint, UxRender.alpha(GREY, appear));
    }

    /** A small card beside the wheel: what to do, in three steps. */
    private void drawHowTo(float x, float cy, float s, float appear) {
        TrueTypeFont bold = WardrobeFonts.medium(16.0F * s);
        TrueTypeFont light = WardrobeFonts.light(14.0F * s);
        String key = EmoteWheel.KEY.getTranslatedKeyMessage().getString();
        String[] steps = {JelloText.t("wardrobe.wheel.stepHold", "Hold {0} to open the wheel", key),
                JelloText.t("wardrobe.wheel.stepPoint", "Point at an emote, then let go"),
                JelloText.t("wardrobe.wheel.stepStop", "Move or press a key to stop"),
                JelloText.t("wardrobe.wheel.stepPick", "Pick emotes in the Wardrobe")};
        float w = 252.0F * s;
        float row = 30.0F * s;
        float h = 52.0F * s + steps.length * row + 10.0F * s;
        float y = cy - h / 2.0F;
        UxRender.shadow(x, y, w, h, 12.0F * s, 16.0F * s, 4.0F * s, 0.14F * appear);
        UxRender.round(x, y, w, h, 12.0F * s, UxRender.alpha(0xF2FFFFFF, appear));
        RenderUtil.drawString(bold, x + 18.0F * s, y + 16.0F * s, JelloText.t("wardrobe.wheel.howTitle", "How emotes work"), UxRender.alpha(INK, appear));
        for (int i = 0; i < steps.length; i++) {
            float ry = y + 52.0F * s + i * row;
            float dot = 9.0F * s;
            UxRender.circle(x + 18.0F * s + dot, ry + light.getHeight() / 2.0F, dot, UxRender.alpha(ICON_BG, appear));
            String n = String.valueOf(i + 1);
            RenderUtil.drawString(light, x + 18.0F * s + dot - light.getWidth(n) / 2.0F, ry, n, UxRender.alpha(UxRender.ACCENT, appear));
            RenderUtil.drawString(light, x + 18.0F * s + dot * 2.0F + 10.0F * s, ry,
                    WardrobeFonts.fit(light, steps[i], w - 18.0F * s - dot * 2.0F - 24.0F * s), UxRender.alpha(GREY, appear));
        }
    }
}
