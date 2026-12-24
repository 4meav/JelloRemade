package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StoragePreview;
import com.mentalfrostbyte.jello.ai.storage.StorageSwitch;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import org.jspecify.annotations.Nullable;

import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/** The Sort tab of Storage (board R8): the plan before anything moves, and what it goes by. */
final class AiStorageSort {
    private static final float ROW = 78.0F;
    private static final int PICTURES = 12;

    private final AiStorageScreen on;
    private @Nullable StoragePreview read;

    AiStorageSort(AiStorageScreen on) {
        this.on = on;
    }

    void refresh() {
        this.read = Storage.preview();
    }

    void draw(Ui6Context ui, float x, float y) {
        StoragePreview plan = this.read;
        if (plan == null) {
            this.read = plan = Storage.preview();
        }

        AiKit.sect(ui, t("ai.store.what_where", "What goes where"), x + 30.0F, y + 88.0F);
        this.rows(ui, plan, x + 30.0F, y + 114.0F);
        AiKit.divV(ui, x + 1072.0F, y + 24.0F, AiStorageScreen.H - 48.0F);

        float px = x + 1102.0F;
        boolean ok = plan.problem() == null;
        AiKit.sect(ui, t("ai.store.plan", "The plan"), px, y + 34.0F);
        int items = plan.items();
        AiStorageScreen.fact(ui, px, y + 60.0F, t("ai.store.to_move", "To move"), !ok ? "–" : items == 0 ? t("ai.store.nothing", "Nothing")
                : items == 1 ? t("ai.store.one_item", "1 item") : t("ai.store.n_items", "{0} items", AiWords.num(items)));
        AiStorageScreen.fact(ui, px + 220.0F, y + 60.0F, t("ai.store.trips", "Trips"), ok ? AiWords.num(plan.trips()) : "–");
        AiStorageScreen.fact(ui, px, y + 126.0F, t("ai.store.time", "Time"), ok ? AiWords.roughly(plan.ticks()) : "–");

        this.option(ui, StorageSwitch.FRAMES, px, y + 214.0F, t("ai.store.frames", "Follow item frames"), t("ai.store.frames_sub", "A frame on a chest says what goes in it"));
        this.option(ui, StorageSwitch.SIGNS, px, y + 278.0F, t("ai.store.signs", "Follow signs"), t("ai.store.signs_sub", "“Food”, “Ores” and the like"));
        this.option(ui, StorageSwitch.TIDY, px, y + 342.0F, t("ai.store.tidy", "Tidy inside chests"), t("ai.store.tidy_sub", "Full stacks, in order"));

        AiKit.tile(ui, px, y + 420.0F, 468.0F, 120.0F);
        AiIcon.SHIELD.draw(ui.canvas(), px + 20.0F, y + 466.0F, 28.0F, AiLook.accent());
        String safe = t("ai.store.safe", "*Nothing gets lost.* It counts everything before and after, never drops an item, and leaves what is in your own bag alone.");
        float th = AiKit.paraHeight(ui, safe, 386.0F, 14.0F, 20.0F, 5, AiLook.ui());
        AiKit.para(ui, safe, px + 62.0F, y + 480.0F - th / 2.0F, 386.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 5, AiLook.ui());
        int never = plan.neverOpened();
        if (never > 0) {
            AiKit.para(ui, never == 1 ? t("ai.store.never_one", "1 container was never opened. The sort looks into every one first, so it may come out differently.")
                            : t("ai.store.never", "{0} containers were never opened. The sort looks into every one first, so it may come out differently.", never),
                    px, y + 556.0F, 468.0F, 13.5F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        }

        float by = y + AiStorageScreen.H - 72.0F;
        float right = x + AiStorageScreen.W - 30.0F;
        String go = t("ai.store.sort", "Sort");
        String queue = t("ai.goto.add_queue", "Add to queue");
        float gw = AiKit.buttonWidth(ui, Btn.PRI, go, AiIcon.PLAY, false);
        if (AiKit.button(ui, "plan-queue", right - gw - 10.0F - AiKit.buttonWidth(ui, Btn.SEC, queue, AiIcon.PLUS, false), by, Btn.SEC, queue, AiIcon.PLUS, false, ok)) {
            this.on.start(new JobSpec.Sort(Storage.label()), true);
        }

        if (AiKit.button(ui, "plan-go", right - gw, by, Btn.PRI, go, AiIcon.PLAY, false, ok)) {
            this.on.start(new JobSpec.Sort(Storage.label()), AiScreen.shift());
        }
    }

    private void option(Ui6Context ui, StorageSwitch what, float x, float y, String title, String sub) {
        boolean now = this.on.view().switches().contains(what);
        if (AiStorageScreen.option(ui, AiKit.part("plan-switch", what), x, y, 468.0F, title, sub, now) != now) {
            this.on.changed(Storage.set(what, !now));
        }
    }

    private void rows(Ui6Context ui, StoragePreview plan, float x, float y) {
        float w = 1010.0F;
        float h = AiStorageScreen.H - 114.0F - 24.0F;
        List<StoragePreview.Row> rows = plan.rows();
        if (rows.isEmpty()) {
            String why = plan.problem() != null ? plan.problem() : plan.neverOpened() > 0
                    ? t("ai.store.plan_none", "Nobody has opened these chests yet, so there is no plan to show. The sort looks into them first.")
                    : t("ai.store.all_empty", "The chests are empty.");
            AiIcon.BOX.drawCentered(ui.canvas(), x + w / 2.0F, y + 150.0F, 44.0F, AiLook.faint());
            AiKit.para(ui, why, x + 220.0F, y + 186.0F, w - 440.0F, 16.0F, 23.0F, AiLook.muted(), Ui6Canvas.Align.CENTER, 3, AiLook.ui());
            return;
        }

        String change = t("ai.store.change", "Change");
        float bw = AiKit.buttonWidth(ui, Btn.SEC, change, null, true);
        Ui6Scroll scroll = Ui6Scroll.of(ui, "plan-rows");
        float at = y - scroll.begin(ui, "plan-rows", x, y, w + 14.0F, h, rows.size() * ROW - 8.0F);
        for (StoragePreview.Row row : rows) {
            if (at + 70.0F > y && at < y + h) {
                AiKit.tile(ui, x, at, w, 70.0F);
                AiStorageScreen.Chest chest = this.on.chest(row.pos());
                AiKit.item(ui, chest == null ? "minecraft:chest" : chest.icon(), x + 18.0F, at + 19.0F, 32.0F);
                AiKit.textFit(ui, AiLook.ui(), AiStorageWords.title(row), x + 66.0F, at + 18.0F, 16.0F, AiLook.ink(), 210.0F);
                AiKit.textFit(ui, AiLook.ui(), AiStorageWords.why(row), x + 66.0F, at + 37.0F, 12.5F, AiLook.muted(), 210.0F);
                float ix = x + 292.0F;
                List<String> items = row.items();
                int n = items.size() > PICTURES ? PICTURES - 1 : items.size();
                for (String id : items.subList(0, n)) {
                    AiKit.item(ui, id, ix, at + 21.0F, 28.0F);
                    ix += 38.0F;
                }

                if (n < items.size()) {
                    ui.textMiddle(AiLook.ui(), "+" + (items.size() - n), ix + 2.0F, at + 35.0F, 14.0F, AiLook.muted());
                }

                float right = x + w - 18.0F;
                if (AiKit.button(ui, AiKit.part("plan-change", row.pos()), right - bw, at + 19.0F, Btn.SEC, change, null, true, true)) {
                    this.on.pops().openChest(row.pos(), right - AiStoragePops.CHEST_W, at + 56.0F);
                }

                right -= bw + 16.0F;
                if (row.out() > 0) {
                    right -= ui.textMiddle(AiLook.ui(), "− " + AiWords.num(row.out()), right, at + 35.0F, 15.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT) + 14.0F;
                }

                if (row.in() > 0) {
                    ui.textMiddle(AiLook.ui(), "+ " + AiWords.num(row.in()), right, at + 35.0F, 15.0F, AiLook.successInk(), Ui6Canvas.Align.RIGHT);
                }
            }

            at += ROW;
        }

        scroll.end(ui);
    }
}
