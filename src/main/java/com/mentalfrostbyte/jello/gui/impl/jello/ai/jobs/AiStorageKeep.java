package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageStore;
import com.mentalfrostbyte.jello.ai.storage.StorageSwitch;
import com.mentalfrostbyte.jello.ai.storage.StorageView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/** The Keep on me tab of Storage (board R9): what the player always wants with them, and when it is fetched. */
final class AiStorageKeep {
    private static final float ROW = 68.0F;

    private final AiStorageScreen on;

    AiStorageKeep(AiStorageScreen on) {
        this.on = on;
    }

    void draw(Ui6Context ui, float x, float y) {
        StorageView view = this.on.view();
        AiKit.sect(ui, t("ai.store.always", "Always have"), x + 30.0F, y + 88.0F);
        this.rows(ui, view.keep(), x + 30.0F, y + 114.0F);
        float by = y + AiStorageScreen.H - 72.0F;
        Object hit = AiKit.buttons(ui, x + 30.0F, by, 900.0F, 10.0F, List.of(
                new AiKit.Button("keep-add", Btn.SEC, t("ai.store.add", "Add an item"), AiIcon.PLUS),
                new AiKit.Button("keep-copy", Btn.SEC, t("ai.store.copy", "Copy what I carry now"), null)));
        if ("keep-add".equals(hit)) {
            this.on.pops().pick("", x + 30.0F, by - 10.0F - AiBlockPicker.H, id -> this.on.changed(Storage.setKeep(id, AiKit.stack(id).getMaxStackSize())));
        } else if ("keep-copy".equals(hit)) {
            int n = Storage.keepCarried();
            AiActions.toast(n == 0 ? t("ai.store.copy_none", "You carry nothing") : t("ai.store.copied", "On the list now"),
                    n == 0 ? null : n == 1 ? t("ai.store.copied_one", "1 kind of thing, as many as you have") : t("ai.store.copied_n", "{0} kinds of things, as many as you have", n));
            this.on.changed(null);
        }

        AiKit.divV(ui, x + 962.0F, y + 24.0F, AiStorageScreen.H - 48.0F);
        float px = x + 992.0F;
        AiKit.sect(ui, t("ai.store.now", "Now"), px, y + 34.0F);
        AiKit.text(ui, AiLook.medium(), AiStorageWords.nowTitle(view.keep()), px, y + 62.0F, 19.0F, AiLook.ink());
        StorageRoom room = view.room();
        LocalPlayer player = Minecraft.getInstance().player;
        double far = room == null || player == null ? -1.0 : room.distance(player.getX(), player.getY(), player.getZ());
        AiKit.para(ui, AiStorageWords.nowBody(view.keep(), room == null ? null : room.name(), far, AiKit::itemName), px, y + 88.0F, 570.0F, 14.0F, 20.0F,
                AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());

        this.option(ui, view, StorageSwitch.RESTOCK_FIRST, px, y + 160.0F, t("ai.store.first", "Restock before a job"),
                t("ai.store.first_sub", "Fetches what is short before Jello AI starts"));
        this.option(ui, view, StorageSwitch.RESTOCK_DURING, px, y + 224.0F, t("ai.store.during", "Restock during long jobs"),
                t("ai.store.during_sub", "When something on the list runs out"));
        this.option(ui, view, StorageSwitch.PUT_AWAY, px, y + 288.0F, t("ai.store.away", "Put the rest away"),
                t("ai.store.away_sub", "What isn't on the list goes into storage. Tools, food, torches and blocks stay"));
        AiKit.para(ui, t("ai.store.chat", "In chat: *.ai keep 64 torch* and *.ai restock*. In Tell Jello: “keep 32 steak on me”."), px, y + 362.0F, 570.0F,
                13.5F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());

        String go = t("ai.store.restock", "Restock now");
        if (AiKit.button(ui, "keep-go", x + AiStorageScreen.W - 30.0F - AiKit.buttonWidth(ui, Btn.PRI, go, AiIcon.PLAY, false), by, Btn.PRI, go, AiIcon.PLAY,
                false, !view.keep().isEmpty())) {
            this.on.start(new JobSpec.Restock(List.of(), view.switches().contains(StorageSwitch.PUT_AWAY)), AiScreen.shift());
        }
    }

    private void option(Ui6Context ui, StorageView view, StorageSwitch what, float x, float y, String title, String sub) {
        boolean now = view.switches().contains(what);
        if (AiStorageScreen.option(ui, AiKit.part("keep-switch", what), x, y, 578.0F, title, sub, now) != now) {
            this.on.changed(Storage.set(what, !now));
        }
    }

    private void rows(Ui6Context ui, List<StorageView.Keep> keep, float x, float y) {
        float w = 900.0F;
        float h = AiStorageScreen.H - 72.0F - 12.0F - 114.0F;
        if (keep.isEmpty()) {
            AiIcon.BOX.drawCentered(ui.canvas(), x + w / 2.0F, y + 150.0F, 44.0F, AiLook.faint());
            AiKit.para(ui, t("ai.store.keep_none", "Nothing here yet. Add torches, food or whatever you never want to be without, or copy what you carry now."),
                    x + 180.0F, y + 186.0F, w - 360.0F, 16.0F, 23.0F, AiLook.muted(), Ui6Canvas.Align.CENTER, 3, AiLook.ui());
            return;
        }

        Ui6Scroll scroll = Ui6Scroll.of(ui, "keep-rows");
        float at = y - scroll.begin(ui, "keep-rows", x, y, w + 14.0F, h, keep.size() * ROW - 8.0F);
        for (StorageView.Keep k : keep) {
            if (at + 60.0F > y && at < y + h) {
                this.row(ui, k, x, at, w);
            }

            at += ROW;
        }

        scroll.end(ui);
    }

    private void row(Ui6Context ui, StorageView.Keep k, float x, float y, float w) {
        float mid = y + 30.0F;
        boolean enough = k.have() >= k.count();
        AiKit.tile(ui, x, y, w, 60.0F);
        AiKit.item(ui, k.item(), x + 18.0F, y + 15.0F, 30.0F);
        AiKit.textFit(ui, AiLook.ui(), AiKit.itemName(k.item()), x + 64.0F, mid - 9.6F, 16.0F, AiLook.ink(), 190.0F);
        AiKit.bar(ui, x + 270.0F, mid - AiLook.barHeight() / 2.0F, 170.0F, k.have() / (float) k.count(), enough ? AiLook.success() : AiLook.accent());
        AiKit.textFit(ui, AiLook.ui(), t("ai.store.on_you", "{0} of {1} on you", AiWords.num(k.have()), AiWords.num(k.count())), x + 456.0F, mid - 8.4F, 14.0F, AiLook.muted(), 200.0F);

        float right = x + w - 18.0F;
        Ui6Input.State off = ui.input.widget(AiKit.part("keep-off", k.item()), right - 28.0F, mid - 16.0F, 32.0F, 32.0F, true);
        if (off.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        AiIcon.X.draw(ui.canvas(), right - 16.0F, mid - 8.0F, 16.0F, off.hovered() || off.focusVisible() ? AiLook.ink() : AiLook.faint());
        ui.tooltip(AiKit.part("keep-off-tip", k.item()), off.hovered(), t("ai.store.off", "Take it off the list"));
        int by = AiScreen.shift() ? 10 : 1;
        int next = k.count();
        float plus = right - 16.0F - 16.0F - 36.0F;
        if (AiKit.button(ui, AiKit.part("keep-more", k.item()), plus, mid - 16.0F, Btn.SEC, "+", null, true, k.count() < StorageStore.MOST)) {
            next = Math.min(StorageStore.MOST, k.count() + by);
        }

        ui.textMiddle(AiLook.medium(), Integer.toString(k.count()), plus - 8.0F - 18.0F, mid, k.count() > 999 ? 15.0F : 17.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        if (AiKit.button(ui, AiKit.part("keep-less", k.item()), plus - 52.0F - 36.0F, mid - 16.0F, Btn.SEC, "−", null, true, k.count() > 1)) {
            next = Math.max(1, k.count() - by);
        }

        if (off.clicked()) {
            this.on.changed(Storage.setKeep(k.item(), 0));
        } else if (next != k.count()) {
            this.on.changed(Storage.setKeep(k.item(), next));
        }
    }
}
