package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;

import org.jspecify.annotations.Nullable;
import java.util.List;

/** "What is sent" and "Never sent", the panel beside the first-use sheet and Settings › Tell Jello (boards t04b, t05b–d). */
final class TellSentBox {
    private static final float SIZE = 14.0F;
    private static final float LINE = 20.0F;
    private static final float GAP = 8.0F;

    private TellSentBox() {
    }

    /**
     * The panel at (x, y), {@code w} by {@code h}; {@code keyLine} is the last thing sent ("Your key, as a header, …"), null
     * for the built-in reader, which sends nothing.
     */
    static void draw(Ui6Context ui, float x, float y, float w, float h, @Nullable String keyLine, boolean inventory) {
        AiKit.tile(ui, x, y, w, h);
        Ui6Canvas c = ui.canvas();
        float tx = x + 24.0F;
        float tw = w - 48.0F - 24.0F;
        float at = y + 22.0F;
        AiIcon.EYE.draw(c, tx, at + 1.0F, 20.0F, AiLook.accent());
        AiKit.h3(ui, JelloText.t("ai.tell.sent.title", "What is sent"), tx + 30.0F, at);
        at += 32.0F;
        String inv = inventory
                ? JelloText.t("ai.tell.sent.inventoryOn", "**Inventory summary (on):** best pickaxe, free slots in steps, torches yes or no, food yes or no")
                : JelloText.t("ai.tell.sent.inventoryOff", "**Inventory summary (off):** nothing from your inventory");
        List<String> sent = keyLine == null
                ? List.of(JelloText.t("ai.tell.sent.nothing", "**Nothing.** Jello reads what you type on this computer, by its own rules"))
                : List.of(
                JelloText.t("ai.tell.sent.typed", "What you type (400 characters at most)"),
                JelloText.t("ai.tell.sent.places", "Names of your saved places in this dimension (no coordinates; party places never)"),
                JelloText.t("ai.tell.sent.recent", "Names of your recent places"),
                JelloText.t("ai.tell.sent.dimension", "Which dimension you are in"),
                inv,
                JelloText.t("ai.tell.sent.goals", "**Overnight goals:** each step, your coordinates, whole bag, what's "
                        + "within 16 blocks (other players' names too), modules on, an open screen"),
                keyLine);
        for (String line : sent) {
            AiIcon.CHECK.draw(c, tx, at + 3.0F, SIZE, AiLook.accent());
            at += AiKit.para(ui, line, tx + 24.0F, at, tw, SIZE, LINE, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.ui()) + GAP;
        }

        at += 12.0F;
        AiIcon.SHIELD.draw(c, tx, at + 1.0F, 20.0F, AiLook.accent());
        AiKit.h3(ui, JelloText.t("ai.tell.never.title", "Never sent"), tx + 30.0F, at);
        at += 32.0F;
        List<String> never = keyLine == null ? List.of(
                JelloText.t("ai.tell.never.typed", "What you type"),
                JelloText.t("ai.tell.never.places", "Your places, coordinates or inventory"),
                JelloText.t("ai.tell.never.name", "Your name, UUID or skin"),
                JelloText.t("ai.tell.never.server", "The server address"),
                JelloText.t("ai.tell.never.rest", "Chat, the world seed, screenshots, other mods")) : List.of(
                JelloText.t("ai.tell.never.coordsGoal", "Coordinates, except while an overnight goal runs"),
                JelloText.t("ai.tell.never.name", "Your name, UUID or skin"),
                JelloText.t("ai.tell.never.server", "The server address"),
                JelloText.t("ai.tell.never.chatGoal", "Chat, and other players’ names unless you type them or an overnight goal sees them nearby"),
                JelloText.t("ai.tell.never.seed", "The world seed, screenshots, other mods"));
        for (String line : never) {
            AiIcon.X.draw(c, tx, at + 3.0F, SIZE, AiLook.muted());
            at += AiKit.para(ui, line, tx + 24.0F, at, tw, SIZE, LINE, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.ui()) + GAP;
        }
    }
}
