package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import org.jspecify.annotations.Nullable;

/**
 * Board 15's two questions, over whatever Jello AI screen asked (or over the world, from a key or a command):
 * "Let Jello AI walk and mine on this server?" ("farm" for a Farm job) in Jello Legit when the rules don't say, and "This server bans bots" in
 * Jello mode. The request that asked runs again once answered.
 */
public final class AiRulesDialog implements AiScreen.AiDialog {
    private static final float W = 500.0F;

    private final boolean warn;
    private final boolean farm;
    private final Runnable retry;
    private boolean dontAsk;

    private AiRulesDialog(boolean warn, boolean farm, Runnable retry) {
        this.warn = warn;
        this.farm = farm;
        this.retry = retry;
    }

    /**
     * Shows the question {@code ask} calls for over the screen that is open, in the words for {@code job} (null: walking
     * and mining); anything else just runs nothing.
     */
    public static void ask(Permission.@Nullable Value ask, @Nullable JobSpec job, Runnable retry) {
        ask(ask, job, retry, Minecraft.getInstance().gui.screen());
    }

    /**
     * The same over {@code parent}: on it when it is a Jello AI screen (opened if it is not showing), else on a plain
     * holder that goes back to it.
     */
    static void ask(Permission.@Nullable Value ask, @Nullable JobSpec job, Runnable retry, @Nullable Screen parent) {
        if (ask != Permission.Value.ASK && ask != Permission.Value.WARN) {
            return;
        }

        AiRulesDialog dialog = new AiRulesDialog(ask == Permission.Value.WARN, job instanceof JobSpec.Farm, retry);
        Minecraft mc = Minecraft.getInstance();
        if (parent instanceof AiScreen host) {
            host.showDialog(dialog);
            if (mc.gui.screen() != host) {
                mc.gui.setScreen(host);
            }
        } else {
            AiDialogScreen host = new AiDialogScreen(parent);
            host.showDialog(dialog);
            mc.gui.setScreen(host);
        }
    }

    /** The server's host as typed in the server list, or "this server". */
    static String host() {
        ServerData server = Minecraft.getInstance().getCurrentServer();
        return server != null && server.ip != null && !server.ip.isEmpty() ? server.ip
                : AiWords.t("ai.rules.this_server", "this server");
    }

    /** The server's name from the rules file, else its host. */
    static String serverName() {
        Permission p = JelloAi.get().permission(Permission.Activity.WALK);
        return p.server() != null && !p.server().isEmpty() ? p.server() : host();
    }

    @Override
    public void draw(Ui6Context ui, AiScreen host) {
        Ui6Canvas c = ui.canvas();
        c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0x2E000000);
        ui.input.block(this, 0.0F, 0.0F, ui.width(), ui.height());
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            this.close(host, false);
            return;
        }

        float inner = W - 52.0F;
        String title = this.warn ? AiWords.t("ai.rules.warn_title", "{0} bans bots", serverName())
                : this.farm ? AiWords.t("ai.rules.ask_farm", "Let Jello AI farm on {0}?", host())
                : AiWords.t("ai.rules.ask_title", "Let Jello AI walk and mine on {0}?", host());
        String body = this.warn ? this.farm
                ? AiWords.t("ai.rules.warn_farm", "Its rules ban automatic farming. Jello mode doesn’t lock anything, so it’s your call: accounts get banned for this.")
                : AiWords.t("ai.rules.warn_body", "Its rules ban automatic walking and mining. Jello mode doesn’t lock anything, so it’s your call: accounts get banned for this.")
                : AiWords.t("ai.rules.ask_body", "This server’s rules don’t say. If they ban bots, your account can be banned there. Jello cannot check a server’s rules for you. This applies to this server only.");
        float titleW = this.warn ? inner - 34.0F : inner;
        float titleH = AiKit.paraHeight(ui, title, titleW, AiLook.h2(), 30.0F, 3, AiLook.medium());
        float bodyH = AiKit.paraHeight(ui, body, inner, 15.0F, 22.0F, 8, AiLook.light());
        float h = 26.0F + titleH + 10.0F + bodyH + (this.warn ? 16.0F + 22.0F : 0.0F) + 22.0F + 42.0F + 22.0F;
        float x = Math.round((ui.width() - W) * 0.5F);
        float y = Math.round((ui.height() - h) * 0.5F);
        c.shadow(x, y, W, h, AiLook.rCard(), AiLook.dialogShadow());
        c.roundRect(x, y, W, h, AiLook.rCard(), AiLook.card());

        float at = y + 26.0F;
        if (this.warn) {
            AiIcon.WARN.draw(c, x + 26.0F, at + 3.0F, 24.0F, AiLook.warning());
            AiKit.para(ui, title, x + 60.0F, at, titleW, AiLook.h2(), 30.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.medium());
        } else {
            AiKit.para(ui, title, x + 26.0F, at, titleW, AiLook.h2(), 30.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.medium());
        }

        at += titleH + 10.0F;
        AiKit.para(ui, body, x + 26.0F, at, inner, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 8);
        at += bodyH;
        if (this.warn) {
            at += 16.0F;
            this.dontAsk = AiKit.checkLabel(ui, AiKit.part(this, "dontAsk"), x + 26.0F, at,
                    AiWords.t("ai.rules.dont_ask", "Don’t ask again on {0}", host()), 15.0F, this.dontAsk);
            at += 22.0F;
        }

        at += 22.0F;
        String secLabel = this.warn ? AiWords.t("ai.rules.start_anyway", "Start anyway") : AiWords.t("ai.rules.allow", "Allow here");
        String priLabel = this.warn ? AiWords.t("ai.rules.cancel", "Cancel") : AiWords.t("ai.rules.guide_only", "Guide only");
        float priW = AiKit.buttonWidth(ui, AiKit.Btn.PRI, priLabel, null, false);
        float secW = AiKit.buttonWidth(ui, AiKit.Btn.SEC_DANGER, secLabel, null, false);
        float bx = x + W - 26.0F - priW - 10.0F - secW;
        if (AiKit.button(ui, AiKit.part(this, "sec"), bx, at, AiKit.Btn.SEC_DANGER, secLabel, null, false, true)) {
            if (this.warn) {
                JelloAi.get().acknowledgeRules(this.dontAsk);
            } else {
                JelloAi.get().answerServer(true);
            }

            this.close(host, true);
            return;
        }

        if (AiKit.button(ui, AiKit.part(this, "pri"), bx + secW + 10.0F, at, AiKit.Btn.PRI, priLabel, null, false, true)) {
            if (this.warn) {
                this.close(host, false);
            } else {
                JelloAi.get().answerServer(false);
                this.close(host, true);
            }
        }
    }

    private void close(AiScreen host, boolean runAgain) {
        host.closeDialog();
        if (host instanceof AiDialogScreen) {
            host.onClose();
        }

        if (runAgain) {
            this.retry.run();
        }
    }

    /** Holds a dialog when no Jello AI screen is open (keys, commands). */
    static final class AiDialogScreen extends AiScreen {
        AiDialogScreen(@Nullable Screen parent) {
            super("Jello AI", parent);
        }

        @Override
        protected void drawBoard(Ui6Context ui) {
        }
    }
}
