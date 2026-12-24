package com.mentalfrostbyte.jello.gui.impl.jello.store;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;

/** A question over the store, drawn as Jello AI's own dialogs: Cancel (also Esc), or the button that does it. */
record StoreDialog(String title, String body, String button, AiKit.Btn kind, Runnable run) implements AiScreen.AiDialog {
    private static final float W = 500.0F;

    @Override
    public void draw(Ui6Context ui, AiScreen host) {
        Ui6Canvas c = ui.canvas();
        c.rect(0.0F, 0.0F, ui.width(), ui.height(), 0x2E000000);
        ui.input.block(this, 0.0F, 0.0F, ui.width(), ui.height());
        ui.input.escapable(this);
        if (ui.input.escaped(this)) {
            host.closeDialog();
            return;
        }

        float inner = W - 52.0F;
        float titleH = AiKit.paraHeight(ui, this.title, inner, AiLook.h2(), 30.0F, 3, AiLook.medium());
        float bodyH = AiKit.paraHeight(ui, this.body, inner, 15.0F, 22.0F, 8, AiLook.light());
        float h = 26.0F + titleH + 10.0F + bodyH + 22.0F + 42.0F + 22.0F;
        float x = Math.round((ui.width() - W) * 0.5F);
        float y = Math.round((ui.height() - h) * 0.5F);
        c.shadow(x, y, W, h, AiLook.rCard(), AiLook.dialogShadow());
        c.roundRect(x, y, W, h, AiLook.rCard(), AiLook.card());
        AiKit.para(ui, this.title, x + 26.0F, y + 26.0F, inner, AiLook.h2(), 30.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 3, AiLook.medium());
        AiKit.para(ui, this.body, x + 26.0F, y + 36.0F + titleH, inner, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 8);

        float at = y + h - 64.0F;
        String cancel = AiWords.t("store.dialog.cancel", "Cancel");
        float doW = AiKit.buttonWidth(ui, this.kind, this.button, null, false);
        float cancelW = AiKit.buttonWidth(ui, AiKit.Btn.SEC, cancel, null, false);
        if (AiKit.button(ui, AiKit.part(this, "cancel"), x + W - 26.0F - doW - 10.0F - cancelW, at, AiKit.Btn.SEC, cancel, null, false, true)) {
            host.closeDialog();
        } else if (AiKit.button(ui, AiKit.part(this, "do"), x + W - 26.0F - doW, at, this.kind, this.button, null, false, true)) {
            host.closeDialog();
            this.run.run();
        }
    }
}
