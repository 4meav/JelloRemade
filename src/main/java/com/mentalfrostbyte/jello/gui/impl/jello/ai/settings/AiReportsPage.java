package com.mentalfrostbyte.jello.gui.impl.jello.ai.settings;

import com.mentalfrostbyte.jello.ai.report.AiReports;
import com.mentalfrostbyte.jello.ai.report.ReportSettings;
import com.mentalfrostbyte.jello.ai.report.ReportSettings.Switch;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiReportPictures;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Settings › Reports (board r12): what is kept on this computer, and messages to Discord with the last one as it would look
 * now. The webhook's address goes from the clipboard straight to the system's store for secrets; no part of it is drawn.
 */
final class AiReportsPage {
    private static final float LEFT = 430.0F;
    private static final float RIGHT = 494.0F;
    private static final float RIGHT_W = 1160.0F - RIGHT;
    private static final float MAY = 320.0F;
    private static final float BOX = 322.0F;
    private static final String HIDDEN = "discord.com/api/webhooks/••••••••••";

    private final AiReportPictures pictures = new AiReportPictures();
    private AiReports.@Nullable Preview preview;
    private long previewAt;
    private long previewFor = -1L;
    /** What came of the last Paste or test, in place of the help under the field. */
    private @Nullable String said;
    private boolean bad;

    void release() {
        this.pictures.release();
    }

    void draw(Ui6Context ui, float x, float y) {
        AiReports reports = AiReports.get();
        AiKit.h2(ui, AiWords.t("ai.reports.title", "Reports"), x, y + 26.0F, Ui6Canvas.Align.LEFT);
        if (reports == null) {
            return;
        }

        ReportSettings s = reports.settings();
        this.computer(ui, s, x, y);
        AiKit.divV(ui, x + 462.0F, y + 24.0F, 676.0F);
        this.discord(ui, reports, s, x + RIGHT, y);
    }

    private void computer(Ui6Context ui, ReportSettings s, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.set.rep.computer", "On this computer"), x, y + 76.0F);
        String[] keep = {"20", "50", "100"};
        int on = s.keep() == 20 ? 0 : s.keep() == 50 ? 1 : 2;
        float sw = AiKit.segWidth(ui, keep, 14.0F);
        row(ui, x, y + 100.0F, LEFT - sw - 14.0F, AiWords.t("ai.set.rep.keep", "Keep reports"), AiWords.t("ai.set.rep.keep_sub", "Older ones are deleted by themselves"));
        int picked = AiKit.seg(ui, "repKeep", x + LEFT - sw, y + 104.0F, keep, on);
        if (picked != on) {
            s.setKeep(Integer.parseInt(keep[picked]));
        }

        toggle(ui, s, Switch.PICTURES, x, y + 164.0F, LEFT, AiWords.t("ai.set.rep.pictures", "Take pictures"),
                AiWords.t("ai.set.rep.pictures_sub", "At the start, the first find, a death and the end"));
        toggle(ui, s, Switch.AWAY_CARD, x, y + 228.0F, LEFT, AiWords.t("ai.set.rep.away", "“While you were away” card"),
                AiWords.t("ai.set.rep.away_sub", "When you move again after a job ran without you"));
    }

    private void discord(Ui6Context ui, AiReports reports, ReportSettings s, float x, float y) {
        AiKit.h2(ui, AiWords.t("ai.set.rep.discord", "Message me on Discord"), x, y + 26.0F, Ui6Canvas.Align.LEFT);
        toggle(ui, s, Switch.DISCORD, x, y + 76.0F, RIGHT_W, AiWords.t("ai.set.rep.send", "Send messages"),
                AiWords.t("ai.set.rep.send_sub", "To a channel of your own, through a webhook"));
        this.address(ui, reports, s, x, y + 142.0F);

        AiKit.sect(ui, AiWords.t("ai.set.rep.when", "When"), x, y + 268.0F);
        float cx = x;
        cx += check(ui, s, Switch.WHEN_FINISHED, cx, y + 292.0F, AiWords.t("ai.set.rep.finished", "Finished")) + 26.0F;
        cx += check(ui, s, Switch.WHEN_STUCK, cx, y + 292.0F, AiWords.t("ai.set.rep.stuck", "Stuck or stopped")) + 26.0F;
        check(ui, s, Switch.WHEN_DIED, cx, y + 292.0F, AiWords.t("ai.set.rep.died", "Died"));

        AiKit.sect(ui, AiWords.t("ai.set.rep.may", "What it may say"), x, y + 344.0F);
        toggle(ui, s, Switch.SEND_COORDINATES, x, y + 366.0F, MAY, AiWords.t("ai.set.rep.coords", "Coordinates"), AiWords.t("ai.set.rep.coords_sub", "Where it died or stopped"));
        toggle(ui, s, Switch.SEND_SERVER, x, y + 416.0F, MAY, AiWords.t("ai.set.rep.server", "Server address"), "");
        toggle(ui, s, Switch.SEND_NAMES, x, y + 466.0F, MAY, AiWords.t("ai.set.rep.names", "Player names"), "");
        toggle(ui, s, Switch.SEND_PICTURE, x, y + 516.0F, MAY, AiWords.t("ai.set.rep.picture", "A picture"), AiWords.t("ai.set.rep.picture_sub", "The last one of the job"));
        this.message(ui, reports, x + RIGHT_W - BOX, y + 356.0F);
    }

    private void address(Ui6Context ui, AiReports reports, ReportSettings s, float x, float y) {
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.set.rep.webhook", "Webhook address"), x, y, 16.0F, AiLook.ink());
        boolean set = reports.webhook() != null;
        String paste = AiWords.t("ai.set.rep.paste", "Paste");
        String test = AiWords.t("ai.set.rep.test", "Send a test");
        float tw = AiKit.buttonWidth(ui, Btn.SEC, test, null, false);
        float pw = AiKit.buttonWidth(ui, Btn.SEC, paste, null, false);
        float fw = RIGHT_W - tw - pw - 20.0F;
        float fy = y + 27.0F;
        ui.canvas().roundRect(x, fy, fw, 42.0F, 12.0F, AiLook.field());
        AiIcon.LOCK.draw(ui.canvas(), x + 14.0F, fy + 13.0F, 16.0F, AiLook.faint());
        ui.textMiddle(AiLook.ui(), ui.canvas().fit(AiLook.ui(), set ? HIDDEN : AiWords.t("ai.set.rep.none", "None yet: copy one, then Paste"), 15.0F, fw - 52.0F - (set ? 26.0F : 0.0F)),
                x + 38.0F, fy + 21.0F, 15.0F, set ? AiLook.muted() : AiLook.faint());
        if (set) {
            Ui6Input.State st = ui.input.widget("repForget", x + fw - 34.0F, fy + 7.0F, 28.0F, 28.0F, true);
            if (st.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            AiIcon.X.draw(ui.canvas(), x + fw - 28.0F, fy + 13.0F, 16.0F, st.hovered() ? AiLook.ink() : AiLook.faint());
            if (st.clicked()) {
                reports.removeWebhook();
                this.say(AiWords.t("ai.set.rep.forgot", "The address is forgotten, and messages are off."), false);
            }
        }

        if (AiKit.button(ui, "repPaste", x + fw + 10.0F, fy, Btn.SEC, paste, null, false, true)) {
            String wrong = reports.setWebhook(Minecraft.getInstance().keyboardHandler.getClipboard());
            this.say(wrong != null ? wrong : reports.webhookStays() ? AiWords.t("ai.set.rep.kept", "The address is kept. Send a test to see it work.")
                    : AiWords.t("ai.set.rep.kept_now", "The address is kept until you close the game: this computer has no safe place for it."), wrong != null);
        }

        if (AiKit.button(ui, "repTest", x + RIGHT_W - tw, fy, Btn.SEC, test, null, false, reports.webhook() != null)) {
            this.say(AiWords.t("ai.set.rep.sending", "Sending…"), false);
            reports.testDiscord(result -> this.say(result, false));
        }

        boolean missing = s.on(Switch.DISCORD) && reports.webhook() == null;
        String help = this.said != null ? this.said : missing ? AiWords.t("ai.set.rep.missing", "No address yet, so nothing is sent. In Discord: channel settings › Integrations › Webhooks › Copy URL.")
                : AiWords.t("ai.set.rep.help", "In Discord: channel settings › Integrations › Webhooks › Copy URL. Anyone with this address can post there, so Jello never shows it again.");
        AiKit.para(ui, help, x, y + 77.0F, RIGHT_W, 12.5F, 16.0F, this.said != null ? this.bad ? AiLook.danger() : AiLook.ink() : missing ? AiLook.warnInk() : AiLook.muted(),
                Ui6Canvas.Align.LEFT, 2, AiLook.ui());
    }

    private void say(String text, boolean wrong) {
        this.said = text;
        this.bad = wrong;
    }

    /** The newest job's message in Discord's own colours, as the switches have it now. */
    private void message(Ui6Context ui, AiReports reports, float x, float y) {
        long now = System.currentTimeMillis();
        long key = reports.changes() * 64L;
        for (Switch s : List.of(Switch.SEND_COORDINATES, Switch.SEND_SERVER, Switch.SEND_NAMES, Switch.SEND_PICTURE)) {
            key += reports.settings().on(s) ? 1L << s.ordinal() - Switch.SEND_COORDINATES.ordinal() : 0L;
        }

        if (this.preview == null || key != this.previewFor || now - this.previewAt > 2000L) {
            this.previewFor = key;
            this.previewAt = now;
            this.preview = reports.preview();
        }

        AiReports.Preview p = this.preview;
        Optional<Ui6Texture> texture = p.picture() == null ? Optional.empty() : this.pictures.get(p.picture());
        boolean picture = p.picture() != null && (texture == null || texture.isPresent());
        float inner = BOX - 36.0F;
        float titleH = AiKit.paraHeight(ui, p.title(), inner, 14.0F, 20.0F, 2, AiLook.medium());
        float h = 16.0F + 20.0F + 8.0F + titleH + 16.0F;
        String rest = p.rest();
        float restH = rest.isEmpty() ? 0.0F : AiKit.paraHeight(ui, rest, inner, 14.0F, 20.0F, 2, AiLook.ui());
        h += restH;
        for (String line : p.lines()) {
            h += AiKit.paraHeight(ui, line, inner, 14.0F, 20.0F, 2, AiLook.ui());
        }

        float ph = Math.round(inner * 9.0F / 16.0F);
        h += picture ? ph + 10.0F : 0.0F;
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, BOX, h, 14.0F, 0xFF313338);
        float nw = ui.textMiddle(AiLook.medium(), "Jello AI", x + 18.0F, y + 26.0F, 14.0F, 0xFFFFFFFF);
        float aw = ui.textWidth(AiLook.medium(), "APP", 11.0F);
        c.roundRect(x + 26.0F + nw, y + 18.0F, aw + 10.0F, 16.0F, 4.0F, 0xFF5865F2);
        ui.textMiddle(AiLook.medium(), "APP", x + 31.0F + nw, y + 26.0F, 11.0F, 0xFFFFFFFF);
        float at = y + 44.0F;
        at += AiKit.para(ui, p.title(), x + 18.0F, at, inner, 14.0F, 20.0F, 0xFFFFFFFF, Ui6Canvas.Align.LEFT, 2, AiLook.medium());
        if (!rest.isEmpty()) {
            at += AiKit.para(ui, rest, x + 18.0F, at, inner, 14.0F, 20.0F, 0xFFDBDEE1, Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        }

        for (String line : p.lines()) {
            at += AiKit.para(ui, line, x + 18.0F, at, inner, 14.0F, 20.0F, 0xFFDBDEE1, Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        }

        if (picture) {
            if (texture != null) {
                c.image(texture.get(), x + 18.0F, at + 10.0F, inner, ph, 8.0F, Ui6Canvas.Fit.COVER, 0xFFFFFFFF);
            } else {
                c.roundRect(x + 18.0F, at + 10.0F, inner, ph, 8.0F, 0xFF2B2D31);
            }
        }

        AiKit.text(ui, AiLook.ui(), p.example() ? AiWords.t("ai.set.rep.example", "An example: no job has ended here yet") : AiWords.t("ai.set.rep.last", "The last job’s message"),
                x, y + h + 8.0F, 12.5F, AiLook.muted());
    }

    // ------------------------------------------------------------------------------------------------ rows

    private static void row(Ui6Context ui, float x, float y, float w, String title, String sub) {
        AiKit.textFit(ui, AiLook.ui(), title, x, y + (sub.isEmpty() ? 12.0F : 3.0F), 16.0F, AiLook.ink(), w);
        if (!sub.isEmpty()) {
            AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), w);
        }
    }

    private static void toggle(Ui6Context ui, ReportSettings s, Switch which, float x, float y, float w, String title, String sub) {
        row(ui, x, y, w - 60.0F, title, sub);
        boolean on = s.on(which);
        boolean now = AiKit.toggle(ui, which, x + w - 46.0F, y + 8.5F, on, true);
        if (now != on) {
            s.set(which, now);
        }
    }

    /** Returns how wide it is. */
    private static float check(Ui6Context ui, ReportSettings s, Switch which, float x, float y, String label) {
        boolean on = s.on(which);
        boolean now = AiKit.checkLabel(ui, which, x, y, label, 15.5F, on);
        if (now != on) {
            s.set(which, now);
        }

        return 31.0F + ui.textWidth(AiLook.ui(), label, 15.5F);
    }
}
