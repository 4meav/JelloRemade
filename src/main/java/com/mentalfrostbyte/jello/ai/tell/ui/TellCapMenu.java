package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellLines;
import com.mentalfrostbyte.jello.ai.tell.TellSettings;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.client.input.KeyEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Raise cap… (board t05e): this session's cap and the choices above it, hanging from the box's right end. The next step
 * up is picked to start with; a click (or Enter) sets the cap and the box takes words again. Esc or a click outside
 * leaves it as it was.
 */
final class TellCapMenu implements AiScreen.AiDialog {
    private static final TellCapMenu INSTANCE = new TellCapMenu();
    private static final float W = 360.0F;
    private static final float ROW = 44.0F;

    private final Object keysId = new Object();
    /** The choices shown: dollars, null for "No cap". */
    private final List<@Nullable Double> choices = new ArrayList<>();
    private int pick;
    /** The box's frame count when the menu last drew, so the box knows it is up (it shows Esc then). */
    private long drawnAt = -2;

    private TellCapMenu() {
    }

    static void open() {
        AiScreen host = TellBox.host();
        if (host == null) {
            return;
        }

        TellBox.get().clearSheet();
        Double cap = TellJello.get().settings().spendCap();
        INSTANCE.choices.clear();
        if (cap != null) {
            INSTANCE.choices.add(cap);
        }
        for (Double choice : TellSettings.CAP_CHOICES) {
            if (cap == null || choice > cap + 0.001) {
                INSTANCE.choices.add(choice);
            }
        }
        INSTANCE.choices.add(null);
        INSTANCE.pick = Math.min(INSTANCE.choices.size() - 1, cap != null ? 1 : 0);
        host.showDialog(INSTANCE);
    }

    /** True while the menu is up (it drew last frame). */
    static boolean showing(long boxFrame) {
        return INSTANCE.drawnAt >= boxFrame - 1;
    }

    @Override
    public void draw(Ui6Context ui, AiScreen host) {
        TellBox box = TellBox.get();
        this.drawnAt = box.frame();
        Ui6Input.State outside = ui.input.widget(AiKit.part(this, "outside"), 0.0F, 0.0F, ui.width(), ui.height(), false);
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            this.close(host);
            return;
        }

        TellJello tell = TellJello.get();
        Double cap = tell.settings().spendCap();
        float x = box.boxX + box.boxW - 20.0F - W;
        float y = box.boxY + 74.0F;
        String note = JelloText.t("ai.tell.cap.note", "Raising it lets you send again; it starts over at $0 when the game restarts.");
        float noteH = AiKit.paraHeight(ui, note, W - 40.0F, 12.5F, 18.0F, 3, AiLook.ui());
        float rowsEnd = y + 40.0F + this.choices.size() * ROW;
        float h = rowsEnd - y + 8.0F + noteH + 14.0F + 20.0F + 16.0F;
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, W, h, AiLook.rCard(), AiLook.menuShadow());
        c.roundRect(x, y, W, h, AiLook.rCard(), AiLook.card());
        ui.input.block(AiKit.part(this, "box"), x, y, W, h);
        ui.input.focus(this.keysId);
        ui.input.widget(this.keysId, x, y, 0.0F, 0.0F, true);
        for (KeyEvent event : ui.input.keys(this.keysId)) {
            if (event.isDown()) {
                this.pick = Math.min(this.choices.size() - 1, this.pick + 1);
            } else if (event.isUp()) {
                this.pick = Math.max(0, this.pick - 1);
            } else if (event.isConfirmation()) {
                this.apply(host, this.pick);
                return;
            }
        }

        AiKit.sect(ui, JelloText.t("ai.tell.cap.title", "Spending cap this session"), x + 18.0F, y + 14.0F);
        for (int i = 0; i < this.choices.size(); i++) {
            Double choice = this.choices.get(i);
            float ry = y + 40.0F + i * ROW;
            Ui6Input.State st = AiKit.row(ui, AiKit.part(this, i), x + 10.0F, ry, W - 20.0F, 40.0F, i == this.pick, true);
            if (st.hovered()) {
                this.pick = i;
            }
            if (st.clicked()) {
                this.apply(host, i);
                return;
            }

            TellUi.radio(c, x + 22.0F, ry + 11.0F, i == this.pick);
            ui.textMiddle(AiLook.ui(), TellJello.capText(choice), x + 52.0F, ry + 20.0F, 15.0F, AiLook.ink());
            String sub = choice == null ? JelloText.t("ai.tell.cap.none.sub", "Jello never stops for cost")
                    : cap != null && Math.abs(choice - cap) < 0.001 && tell.capReached()
                    ? JelloText.t("ai.tell.cap.reached", "reached · {0} so far", spent(tell.sessionCost())) : "";
            if (!sub.isEmpty()) {
                ui.textMiddle(AiLook.ui(), sub, x + W - 22.0F, ry + 20.0F, 12.5F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
            }
        }

        AiKit.para(ui, note, x + 20.0F, rowsEnd + 8.0F, W - 40.0F, 12.5F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        if (TellUi.link(ui, AiKit.part(this, "all"), JelloText.t("ai.tell.cap.all", "All Tell Jello settings ›"), x + 20.0F,
                rowsEnd + 8.0F + noteH + 14.0F, 14.0F)) {
            host.closeDialog();
            TellSettingsPage.open();
            return;
        }

        if (outside.clicked()) {
            this.close(host);
        }
    }

    private void apply(AiScreen host, int index) {
        TellJello.get().settings().setSpendCap(this.choices.get(index));
        this.close(host);
    }

    private void close(AiScreen host) {
        this.drawnAt = -2;
        host.closeDialog();
    }

    /** "$1.002": the session so far, to a tenth of a cent. */
    private static String spent(double dollars) {
        return dollars >= 0.10 ? String.format(java.util.Locale.ROOT, "$%.3f", dollars) : TellLines.money(dollars);
    }
}
