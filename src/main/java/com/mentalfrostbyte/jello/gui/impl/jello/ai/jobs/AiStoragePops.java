package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.render.AiAreaPick;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StorageGroups;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * What opens over the Storage screen: an item with the chests that have it, a container with what goes in it, the room's
 * place and name, and the item picker. One at a time, drawn last.
 */
final class AiStoragePops {
    static final float CHEST_W = 572.0F;
    private static final float ITEM_W = 420.0F;
    private static final float ROOM_W = 480.0F;
    private static final float PAD = 20.0F;
    /** A box with both corners on the floor goes up this far: nobody means a room without its chests. */
    private static final int UP = 4;
    private static final int LARGEST = (StorageRoom.MAX_ACROSS - 1) / 2;

    private enum Kind {
        NONE, ITEM, CHEST, ROOM
    }

    private final AiStorageScreen on;
    private Kind kind = Kind.NONE;
    private float x;
    private float y;

    private String item = "";
    private int count = 1;
    private @Nullable BlockPos chest;

    private final AiBlockPicker picker = new AiBlockPicker(true);
    private String picked = "";
    private float pickerX;
    private float pickerY;
    private Consumer<String> pick = id -> {
    };

    private int radius = 12;
    private int around = -1;
    private int aroundRadius = -1;
    private @Nullable BlockPos aroundAt;
    private final Ui6TextModel name = new Ui6TextModel().maxLength(32);

    AiStoragePops(AiStorageScreen on) {
        this.on = on;
    }

    boolean isOpen() {
        return this.kind != Kind.NONE || this.picker.isOpen();
    }

    private void open(Kind kind, float x, float y) {
        this.kind = kind;
        this.x = x;
        this.y = y;
    }

    void openItem(String id, float x, float y) {
        this.item = id;
        this.chest = null;
        this.count = AiKit.stack(id).getMaxStackSize();
        this.open(Kind.ITEM, x, y);
    }

    void openChest(BlockPos pos, float x, float y) {
        this.chest = pos;
        this.open(Kind.CHEST, x, y);
    }

    /** {@code bottom}: its lower edge. */
    void openRoom(float x, float bottom) {
        StorageRoom room = this.on.view().room();
        this.name.setText(room == null ? "" : room.name());
        this.aroundRadius = -1;
        this.open(Kind.ROOM, x, bottom - ROOM_H);
    }

    /** The item picker, with {@code selected} marked; {@code then} gets the item's id. */
    void pick(String selected, float x, float y, Consumer<String> then) {
        this.picked = selected;
        this.pick = then;
        this.pickerX = x;
        this.pickerY = y;
        this.picker.open();
    }

    void draw(Ui6Context ui) {
        switch (this.kind) {
            case ITEM -> this.item(ui);
            case CHEST -> this.chest(ui);
            case ROOM -> this.room(ui);
            default -> {
            }
        }

        if (this.picker.isOpen()) {
            String id = this.picker.draw(ui, inside(this.pickerX, AiBlockPicker.W, ui.width()), inside(this.pickerY, AiBlockPicker.H, ui.height()), this.picked);
            if (id != null) {
                this.pick.accept(id);
            }
        }
    }

    private static float inside(float at, float size, float all) {
        return Math.max(16.0F, Math.min(all - size - 16.0F, at));
    }

    /** The card it is on. False once it was dismissed: draw nothing more. */
    private boolean card(Ui6Context ui, float x, float y, float w, float h) {
        if (!this.picker.isOpen()) {
            if (ui.input.escaped("store-pop-esc")) {
                this.kind = Kind.NONE;
                return false;
            }

            ui.input.escapable("store-pop-esc");
        }

        Ui6Input.State outside = ui.input.widget("store-pop-outside", 0.0F, 0.0F, ui.width(), ui.height(), false);
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, w, h, AiLook.rMenu(), AiLook.menuShadow());
        c.roundRect(x, y, w, h, AiLook.rMenu(), AiLook.card());
        ui.input.block("store-pop-box", x, y, w, h);
        if (outside.clicked()) {
            this.kind = Kind.NONE;
            return false;
        }

        return true;
    }

    private void head(Ui6Context ui, String icon, String title, String sub, float x, float y, float w) {
        AiKit.item(ui, icon, x + PAD, y + 18.0F, 40.0F);
        AiKit.textFit(ui, AiLook.medium(), title, x + 74.0F, y + 18.0F, 18.0F, AiLook.ink(), w - 74.0F - PAD);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 74.0F, y + 42.0F, 13.0F, AiLook.muted(), w - 74.0F - PAD);
    }

    // ------------------------------------------------------------------------------------------------ an item

    private void item(Ui6Context ui) {
        List<AiStorageScreen.Chest> with = this.on.chests().stream().filter(c -> c.box().items().containsKey(this.item) && !c.box().leftOut() && !c.box().shut())
                .sorted(Comparator.comparingInt((AiStorageScreen.Chest c) -> -c.box().items().get(this.item))).toList();
        if (with.isEmpty()) {
            this.kind = Kind.NONE; // taken out meanwhile
            return;
        }

        AiStorageScreen.Chest from = with.stream().filter(c -> c.pos().equals(this.chest)).findFirst().orElse(with.getFirst());
        this.chest = from.pos();
        int there = from.box().items().get(this.item);
        this.count = Math.max(1, Math.min(this.count, there));
        float listH = Math.min(5, with.size()) * 48.0F;
        float w = ITEM_W;
        float h = 74.0F + listH + 14.0F + 32.0F + 16.0F + 42.0F + PAD;
        float x = inside(this.x, w, ui.width());
        float y = inside(this.y, h, ui.height());
        if (!this.card(ui, x, y, w, h)) {
            return;
        }

        int all = with.stream().mapToInt(c -> c.box().items().get(this.item)).sum();
        this.head(ui, this.item, AiKit.itemName(this.item), with.size() == 1 ? t("ai.store.in_one", "{0} in 1 container", AiWords.num(all))
                : t("ai.store.in", "{0} in {1} containers", AiWords.num(all), with.size()), x, y, w);
        float top = y + 74.0F;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "store-pop-list");
        float at = top - scroll.begin(ui, "store-pop-list", x + 8.0F, top, w - 16.0F, listH, with.size() * 48.0F);
        for (AiStorageScreen.Chest c : with) {
            if (at + 48.0F > top && at < top + listH) {
                boolean on = c.pos().equals(from.pos());
                Ui6Input.State st = AiKit.row(ui, AiKit.part("store-from", c.pos()), x + 8.0F, at, w - 16.0F, 46.0F, on, true);
                AiKit.item(ui, c.icon(), x + PAD, at + 10.0F, 26.0F);
                AiKit.textFit(ui, AiLook.ui(), c.title(), x + 58.0F, at + 6.0F, 15.0F, AiLook.ink(), 220.0F);
                AiKit.textFit(ui, AiLook.ui(), AiWords.distance(this.on.far(c.pos())) + " · " + AiWords.coords(c.pos()), x + 58.0F, at + 25.0F, 12.5F, AiLook.muted(), 220.0F);
                ui.textMiddle(AiLook.ui(), AiWords.num(c.box().items().get(this.item)), x + w - PAD, at + 23.0F, 15.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
                if (st.clicked()) {
                    this.chest = c.pos();
                }
            }

            at += 48.0F;
        }

        scroll.end(ui);
        float sy = top + listH + 14.0F;
        ui.textMiddle(AiLook.ui(), t("ai.store.how_many", "How many"), x + PAD, sy + 16.0F, 15.0F, AiLook.ink());
        this.count = AiKit.stepper(ui, "store-count", x + w - PAD - AiKit.STEPPER_W, sy, this.count, 1, there, AiWords.num(this.count));
        float by = sy + 32.0F + 16.0F;
        String go = t("ai.store.fetch", "Fetch");
        String queue = t("ai.goto.add_queue", "Add to queue");
        float gw = AiKit.buttonWidth(ui, Btn.PRI, go, AiIcon.PLAY, false);
        float right = x + w - PAD;
        if (AiKit.button(ui, "store-fetch-queue", right - gw - 10.0F - AiKit.buttonWidth(ui, Btn.SEC, queue, AiIcon.PLUS, false), by, Btn.SEC, queue, AiIcon.PLUS, false, true)) {
            this.fetch(from, true);
        }

        if (AiKit.button(ui, "store-fetch", right - gw, by, Btn.PRI, go, AiIcon.PLAY, false, true)) {
            this.fetch(from, AiScreen.shift());
        }
    }

    private void fetch(AiStorageScreen.Chest from, boolean queue) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && this.on.start(new JobSpec.Stash(new JobSpec.Place(from.title(), from.pos(), player.level().dimension()), from.title(), true,
                List.of(this.item), this.count), queue)) {
            this.kind = Kind.NONE;
        }
    }

    // ------------------------------------------------------------------------------------------------ a container

    private static String picture(String group) {
        return "minecraft:" + switch (group) {
            case StorageGroups.ORES -> "raw_iron";
            case StorageGroups.WOOD -> "oak_log";
            case StorageGroups.STONE -> "cobblestone";
            case StorageGroups.EARTH -> "grass_block";
            case StorageGroups.FOOD -> "bread";
            case StorageGroups.FARMING -> "wheat";
            case StorageGroups.REDSTONE -> "redstone";
            case StorageGroups.TOOLS -> "iron_pickaxe";
            case StorageGroups.BUILDING -> "bricks";
            case StorageGroups.COLOUR -> "red_dye";
            case StorageGroups.MOBS -> "bone";
            case StorageGroups.MAGIC -> "brewing_stand";
            case StorageGroups.HOME -> "lantern";
            default -> "bundle";
        };
    }

    private void chest(Ui6Context ui) {
        BlockPos pos = this.chest;
        AiStorageScreen.Chest c = pos == null ? null : this.on.chest(pos);
        if (c == null) {
            this.kind = Kind.NONE;
            return;
        }

        boolean labelled = !c.box().labels().isEmpty();
        boolean out = c.box().leftOut();
        String note = labelled ? t("ai.store.label_first", "Its item frame or sign comes first. A choice here goes in it as well.")
                : t("ai.store.rule_note", "Pick one and it always goes in here. Without a rule, Jello AI decides.");
        float noteH = AiKit.paraHeight(ui, note, CHEST_W - 2 * PAD, 13.5F, 19.0F, 3, AiLook.ui());
        float w = CHEST_W;
        float gridY = 74.0F + 24.0F + noteH + 12.0F;
        float h = gridY + 5 * 42.0F - 6.0F + 18.0F + 32.0F + PAD;
        float x = inside(this.x, w, ui.width());
        float y = inside(this.y, h, ui.height());
        if (!this.card(ui, x, y, w, h)) {
            return;
        }

        String used = c.box().opened() ? " · " + t("ai.store.slots", "{0} of {1} slots", c.box().used(), c.box().size()) : "";
        this.head(ui, c.icon(), c.title(), AiWords.distance(this.on.far(c.pos())) + " · " + AiWords.coords(c.pos()) + used, x, y, w);
        AiKit.sect(ui, t("ai.store.goes_in", "What goes in it"), x + PAD, y + 76.0F);
        AiKit.para(ui, note, x + PAD, y + 96.0F, w - 2 * PAD, 13.5F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());

        float cw = (w - 2 * PAD - 16.0F) / 3.0F;
        String one = c.box().rules().stream().filter(r -> r.contains(":")).findFirst().orElse(null);
        for (int i = 0; i <= StorageGroups.ALL.size(); i++) {
            boolean last = i == StorageGroups.ALL.size();
            String group = last ? "" : StorageGroups.ALL.get(i);
            boolean on = last ? one != null : c.box().rules().contains(group);
            float cx = x + PAD + i % 3 * (cw + 8.0F);
            float cy = y + gridY + i / 3 * 42.0F;
            if (this.choice(ui, AiKit.part("store-group", i), last ? one == null ? "minecraft:item_frame" : one : picture(group),
                    last ? one == null ? t("ai.store.one", "One item…") : AiKit.itemName(one) : StorageGroups.name(group), cx, cy, cw, on)) {
                if (last) {
                    this.pick(one == null ? "" : one, x + w - AiBlockPicker.W, cy - AiBlockPicker.H - 8.0F < 16.0F ? cy + 44.0F : cy - AiBlockPicker.H - 8.0F,
                            id -> this.on.changed(Storage.setPurpose(c.pos(), id)));
                } else {
                    this.on.changed(Storage.setPurpose(c.pos(), on ? null : group));
                }
            }
        }

        float by = y + h - PAD - 32.0F;
        if (AiKit.button(ui, "store-no-rule", x + PAD, by, Btn.SEC, t("ai.store.no_rule", "No rule"), null, true, !c.box().rules().isEmpty())) {
            this.on.changed(Storage.setPurpose(c.pos(), null));
        }

        String leave = out ? t("ai.store.use", "Use it again") : t("ai.store.leave", "Leave this one out");
        if (AiKit.button(ui, "store-leave", x + w - PAD - AiKit.buttonWidth(ui, Btn.SEC, leave, null, true), by, Btn.SEC, leave, null, true, true)) {
            this.on.changed(Storage.leaveOut(c.pos(), !out));
        }
    }

    private boolean choice(Ui6Context ui, Object id, String icon, String label, float x, float y, float w, boolean on) {
        Ui6Input.State st = ui.input.widget(id, x, y, w, 36.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, 36.0F, AiLook.rRow(), on ? AiLook.selected() : st.hovered() ? Ui6Color.darken(AiLook.field(), 0.05F) : AiLook.field());
        if (on || st.focusVisible()) {
            c.roundRect(x, y, w, 36.0F, AiLook.rRow(), 0, 2.0F, AiLook.accent());
        }

        AiKit.item(ui, icon, x + 9.0F, y + 8.0F, 20.0F);
        ui.textMiddle(AiLook.ui(), c.fit(AiLook.ui(), label, 13.5F, w - 44.0F), x + 36.0F, y + 18.0F, 13.5F, AiLook.ink());
        return st.clicked();
    }

    // ------------------------------------------------------------------------------------------------ the room

    private static final float ROOM_H = 340.0F;

    private void room(Ui6Context ui) {
        StorageRoom room = this.on.view().room();
        if (room == null) {
            this.kind = Kind.NONE;
            return;
        }

        float w = ROOM_W;
        float x = inside(this.x, w, ui.width());
        float y = inside(this.y, ROOM_H, ui.height());
        if (!this.card(ui, x, y, w, ROOM_H)) {
            return;
        }

        AiKit.text(ui, AiLook.medium(), t("ai.store.change_room", "Change the room"), x + PAD, y + 20.0F, 18.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), t("ai.store.room_now", "Now {0} × {1} × {2} blocks. Your rules stay.", room.max().getX() - room.min().getX() + 1,
                room.max().getY() - room.min().getY() + 1, room.max().getZ() - room.min().getZ() + 1), x + PAD, y + 45.0F, 13.5F, AiLook.muted(), w - 2 * PAD);
        if (this.setter(ui, "room", x + PAD, y + 76.0F, w - 2 * PAD)) {
            this.kind = Kind.NONE;
            return;
        }

        float ny = y + 236.0F;
        AiKit.divH(ui, x + PAD, ny - 16.0F, w - 2 * PAD);
        String rename = t("ai.store.rename", "Rename");
        float rw = AiKit.buttonWidth(ui, Btn.SEC, rename, null, true);
        AiKit.field(ui, "store-name", this.name, x + PAD, ny, w - 2 * PAD - rw - 10.0F, 36.0F, t("ai.store.name", "Name"), null);
        String typed = this.name.text().strip();
        boolean fresh = !typed.isEmpty() && !typed.equals(room.name());
        if (AiKit.button(ui, "store-rename", x + w - PAD - rw, ny + 2.0F, Btn.SEC, rename, null, true, fresh) || fresh && this.name.submitted()) {
            this.on.changed(Storage.rename(typed));
        }

        if (AiKit.button(ui, "store-forget", x + PAD, y + ROOM_H - PAD - 32.0F, Btn.SEC_DANGER, t("ai.store.forget", "Forget this room"), null, true, true)) {
            Storage.forgetRoom();
            this.kind = Kind.NONE;
            this.on.changed(null);
        }
    }

    /** Sets the room by a distance or by a box picked in the world, 144 high; true when it was set. */
    boolean setter(Ui6Context ui, String id, float x, float y, float w) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean here = player != null;
        ui.textMiddle(AiLook.ui(), t("ai.store.within", "Everything within"), x, y + 16.0F, 16.0F, AiLook.ink());
        this.radius = AiKit.stepper(ui, AiKit.part(id, "radius"), x + w - AiKit.STEPPER_W, y, this.radius, 1, LARGEST, AiWords.distance(this.radius));
        if (player != null && (this.aroundRadius != this.radius || !player.blockPosition().equals(this.aroundAt))) {
            this.aroundRadius = this.radius;
            this.aroundAt = player.blockPosition();
            this.around = Storage.containersAround(this.radius);
        }

        AiKit.textFit(ui, AiLook.ui(), this.around == 1 ? t("ai.store.there_one", "1 container is this close to you") : this.around <= 0
                ? t("ai.store.there_none", "No chest, barrel or shulker box is this close to you")
                : t("ai.store.there", "{0} containers are this close to you", this.around), x, y + 38.0F, 13.5F, AiLook.muted(), w);
        String use = t("ai.store.use_distance", "Use this distance");
        String box = t("ai.store.pick_box", "Mark a box in the world");
        boolean set = false;
        Object hit = AiKit.buttons(ui, x, y + 72.0F, w, 10.0F, List.of(new AiKit.Button(AiKit.part(id, "use"), Btn.PRI, use, null, false, here && this.around > 0),
                new AiKit.Button(AiKit.part(id, "box"), Btn.SEC, box, AiIcon.CROSSHAIR, false, here)));
        if (AiKit.part(id, "use").equals(hit)) {
            String no = Storage.setRoom(this.radius);
            this.on.changed(no);
            set = no == null;
        } else if (AiKit.part(id, "box").equals(hit)) {
            this.kind = Kind.NONE;
            AiAreaPick.both(new BoxPick());
        }

        return set;
    }

    /** The two corners of the room, picked in the world like Clear area's. */
    private final class BoxPick implements AiAreaPick.Host {
        @Override
        public boolean cornersOnly() {
            return true;
        }

        @Override
        public void picked(@Nullable BlockPos corner1, @Nullable BlockPos corner2) {
            if (corner1 != null && corner2 != null) {
                AiStoragePops.this.on.changed(Storage.setRoom(corner1, corner1.getY() == corner2.getY() ? corner2.above(UP) : corner2));
            }
        }

        @Override
        public Screen screen() {
            return AiStoragePops.this.on;
        }

        @Override
        public JobSpec job(BlockPos corner1, BlockPos corner2) { // never asked for: only the corners are wanted
            return new JobSpec.Area(corner1, corner2, JobSpec.AreaOrder.LAYERS, JobSpec.Keep.ORES, false, true, JelloAi.get().settings().mineRules(), "");
        }

        @Override
        public AiAreaMode mode() {
            return AiAreaMode.CLEAR;
        }

        @Override
        public void turn(int by) {
        }

        @Override
        public void hold(ItemStack stack) {
        }
    }
}
