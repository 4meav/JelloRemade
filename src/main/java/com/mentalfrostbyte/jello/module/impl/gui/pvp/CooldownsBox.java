package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.combat.CombatDraw;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.impl.gui.pvp.Cooldowns.Cooling;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.client.Minecraft;

import java.util.List;

/** The movable Cooldowns box: item, name, seconds left and a bar of the part already waited. */
final class CooldownsBox implements SigmaHudElement {
    private static final float WIDTH = 190.0F;
    private static final float PAD = 6.0F;
    private static final float ICON = 16.0F;
    private static final float NAME_X = 27.0F;
    private static final float ROW = 22.0F;
    private static final float BAR_GAP = 1.0F;
    private static final float BAR = 3.0F;
    private static final float ROW_GAP = 2.0F;
    private static final float TEXT = 18.0F;
    private static final float TIME_GAP = 14.0F;

    private final Cooldowns module;

    CooldownsBox(Cooldowns module) {
        this.module = module;
    }

    @Override
    public String id() {
        return "pvp.cooldowns";
    }

    @Override
    public String displayName() {
        return this.module.getName();
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_CENTER;
    }

    @Override
    public int defaultOffsetX() {
        return 0;
    }

    @Override
    public int defaultOffsetY() {
        return this.module.boxOffsetY();
    }

    @Override
    public boolean isVisible() {
        return this.module.isEnabled() && this.module.showsBox();
    }

    @Override
    public boolean hideInDebug() {
        return true;
    }

    @Override
    public Size size() {
        List<Cooling> rows = this.module.cooling(partial());
        if (rows.isEmpty()) {
            rows = Cooldowns.sample();
        }
        float k = this.module.scale();
        return new Size((int) Math.ceil(this.width(rows) * k), (int) Math.ceil(this.height(rows.size()) * k));
    }

    @Override
    public void render(float partialTicks) {
        this.draw(this.module.cooling(partialTicks));
    }

    @Override
    public void renderPreview(float partialTicks) {
        this.draw(Cooldowns.sample());
    }

    private static float partial() {
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    private static float textWidth(String text) {
        return HudLook.text().width(text, TEXT, HudLook.unit());
    }

    private float rowHeight() {
        return this.module.barsInBox() ? ROW + BAR_GAP + BAR : ROW;
    }

    private float height(int rows) {
        return PAD * 2.0F + rows * this.rowHeight() + Math.max(0, rows - 1) * ROW_GAP;
    }

    private float width(List<Cooling> rows) {
        float width = WIDTH;
        for (Cooling row : rows) {
            width = Math.max(width, NAME_X + textWidth(row.name()) + TIME_GAP + textWidth(row.time() + "s") + PAD);
        }
        return width;
    }

    private void draw(List<Cooling> rows) {
        if (rows.isEmpty()) {
            return;
        }
        float k = this.module.scale();
        float width = this.width(rows) * k;
        float height = this.height(rows.size()) * k;
        boolean six = HudLook.six();
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            if (this.module.hasBackground()) {
                if (six) {
                    HudLook.card(c, 0.0F, 0.0F, width, height);
                } else {
                    c.rect(0.0F, 0.0F, width, height, CombatDraw.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
                }
            }
            Ui6Font font = HudLook.text();
            float y = PAD * k;
            for (Cooling row : rows) {
                HudUx.item(row.icon(), PAD * k, y + (ROW - ICON) / 2.0F * k, ICON * k);
                float middle = y + ROW / 2.0F * k;
                CombatDraw.centredOn(c, font, row.name(), NAME_X * k, middle, TEXT * k,
                        CombatDraw.alpha(0xFFFFFF, 0.95F), Ui6Canvas.Align.LEFT);
                CombatDraw.centredOn(c, font, row.time() + "s", width - PAD * k, middle, TEXT * k,
                        CombatDraw.alpha(0xFFFFFF, 0.6F), Ui6Canvas.Align.RIGHT);
                if (this.module.barsInBox()) {
                    bar(c, PAD * k, y + (ROW + BAR_GAP) * k, width - PAD * 2.0F * k, BAR * k, row.served(), six);
                }
                y += (this.rowHeight() + ROW_GAP) * k;
            }
        });
    }

    private static void bar(Ui6Canvas c, float x, float y, float width, float height, float served, boolean six) {
        float radius = six ? height / 2.0F : 0.0F;
        c.roundRect(x, y, width, height, radius, six ? CombatDraw.alpha(0xFFFFFF, 0.2F)
                : CombatDraw.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
        if (served <= 0.0F) {
            return;
        }
        int fill = six ? CombatDraw.accent() : CombatDraw.alpha(served > 0.2F ? ClientColors.DARK_SLATE_GREY.getColor()
                : ClientColors.PALE_YELLOW.getColor(), 0.9F);
        c.roundRect(x, y, Math.max(radius * 2.0F, width * served), height, radius, fill);
    }
}
