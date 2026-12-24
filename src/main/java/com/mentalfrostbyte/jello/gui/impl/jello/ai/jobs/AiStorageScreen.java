package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.storage.Storage;
import com.mentalfrostbyte.jello.ai.storage.StorageGroups;
import com.mentalfrostbyte.jello.ai.storage.StorageRoom;
import com.mentalfrostbyte.jello.ai.storage.StorageView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * Storage (boards R7 to R9): what the storage room holds and which chests, what a sort would do, and what Jello AI keeps
 * on the player. All of it is {@link Storage}'s; it is read again after a change, after a job and every two seconds.
 */
public final class AiStorageScreen extends AiScreen {
    static final float X = 160.0F;
    static final float Y = 196.0F;
    static final float W = 1600.0F;
    static final float H = 724.0F;
    private static final int ACROSS = 8;
    private static final int READ_EVERY = 40;

    /** The screen's tabs. */
    public enum Tab {
        ROOM, SORT, KEEP
    }

    /**
     * A container as the lists show it.
     *
     * @param icon its block's item id
     * @param full slots used, 0 to 1
     */
    record Chest(StorageView.Container box, String icon, String title, String sub, float full, boolean messy) {
        BlockPos pos() {
            return this.box.pos();
        }
    }

    private Tab tab = Tab.ROOM;
    private StorageView view = Storage.view();
    private List<Chest> chests = List.of();
    /** Containers in use nobody has opened: "2 barrels"; null for none. */
    private @Nullable String unopened;
    private String unopenedIcon = "minecraft:chest";
    private final Ui6TextModel search = new Ui6TextModel().maxLength(40);
    private final AiStorageSort sort = new AiStorageSort(this);
    private final AiStorageKeep keep = new AiStorageKeep(this);
    private final AiStoragePops pops = new AiStoragePops(this);
    private int age;
    private boolean ran;

    public AiStorageScreen(@Nullable Screen parent) {
        super("Storage", parent);
    }

    /** Opens on this tab. */
    public AiStorageScreen on(Tab tab) {
        this.tab = tab;
        this.refresh();
        return this;
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    // ------------------------------------------------------------------------------------------------ what it shows

    @Override
    protected void init() {
        super.init();
        this.refresh();
    }

    @Override
    public void tick() {
        super.tick();
        boolean runs = JelloAi.get().status().active();
        if (this.ran && !runs) {
            this.refresh();
        } else if (++this.age % READ_EVERY == 0) {
            this.read();
        }

        this.ran = runs;
    }

    /** Everything again, the sort's plan too: after a change, or a job. */
    void refresh() {
        this.read();
        if (this.tab == Tab.SORT) {
            this.sort.refresh();
        }
    }

    private void read() {
        this.view = Storage.view();
        List<Chest> out = new ArrayList<>();
        Map<String, Integer> never = new LinkedHashMap<>();
        for (StorageView.Container c : this.view.containers()) {
            if (c.opened() || c.leftOut() || c.shut()) {
                out.add(this.chest(c));
            } else {
                never.merge(c.name(), 1, Integer::sum);
                this.unopenedIcon = this.icon(c.pos());
            }
        }

        out.sort(Comparator.comparing((Chest c) -> c.box().leftOut() || c.box().shut()).thenComparingInt(AiStorageScreen::order).thenComparing(Chest::pos));
        this.chests = List.copyOf(out);
        List<String> kinds = new ArrayList<>();
        never.forEach((name, n) -> kinds.add(n + " " + AiWords.lowerName(n == 1 ? name : AiWords.plural(name))));
        this.unopened = kinds.isEmpty() ? null : String.join(", ", kinds);
    }

    private static int order(Chest c) {
        AiStorageWords.Look look = look(c.box());
        return look.words().isEmpty() ? c.box().items().isEmpty() ? 200 : 100
                : look.words().getFirst().contains(":") ? 0 : StorageGroups.ALL.indexOf(look.words().getFirst());
    }

    private static AiStorageWords.Look look(StorageView.Container c) {
        return AiStorageWords.Look.of(c.labels(), c.rules(), c.items(), id -> AiKit.stack(id).getMaxStackSize());
    }

    private Chest chest(StorageView.Container c) {
        AiStorageWords.Look look = look(c);
        String title = !look.words().isEmpty() ? AiStorageWords.words(look.words())
                : !c.opened() ? t("ai.store.unknown_title", "Not opened yet") : c.items().isEmpty() ? t("ai.store.empty", "Empty") : AiStorageWords.words(List.of());
        String sub = !c.opened() || c.items().isEmpty() ? c.name() : look.words().isEmpty() && c.items().size() > 3
                ? t("ai.store.kinds_of", "{0} kinds of things", c.items().size()) : AiStorageWords.some(c.items(), AiKit::itemName);
        return new Chest(c, this.icon(c.pos()), title, sub, c.size() == 0 ? 0.0F : c.used() / (float) c.size(), look.messy());
    }

    /** The item of the block at {@code pos}. */
    private String icon(BlockPos pos) {
        Level level = this.minecraft == null ? null : this.minecraft.level;
        Item item = level == null ? net.minecraft.world.item.Items.CHEST : level.getBlockState(pos).getBlock().asItem();
        return item == net.minecraft.world.item.Items.AIR ? "minecraft:chest" : BuiltInRegistries.ITEM.getKey(item).toString();
    }

    StorageView view() {
        return this.view;
    }

    List<Chest> chests() {
        return this.chests;
    }

    @Nullable Chest chest(BlockPos pos) {
        return this.chests.stream().filter(c -> c.pos().equals(pos)).findFirst().orElse(null);
    }

    AiStoragePops pops() {
        return this.pops;
    }

    /** Blocks from the player to {@code pos}, -1 when nobody is there. */
    double far(BlockPos pos) {
        return this.minecraft.player == null ? -1.0 : Math.sqrt(pos.distToCenterSqr(this.minecraft.player.position()));
    }

    /** Starts it and leaves for the game, or queues it and stays. */
    boolean start(JobSpec spec, boolean queue) {
        boolean ok = AiActions.run(spec, queue);
        if (ok && !queue) {
            this.minecraft.gui.setScreen(null);
        }

        return ok;
    }

    /** What a setter had to say, as a toast; reads everything again. */
    void changed(@Nullable String problem) {
        if (problem != null) {
            AiActions.toast(t("ai.store.not_done", "That didn't work"), problem);
        }

        this.refresh();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public HubPage hubPage() {
        return HubPage.STORAGE;
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, t("ai.store.title", "Storage"), x, y, W, H);
        String[] tabs = {t("ai.store.tab_room", "Room"), t("ai.store.tab_sort", "Sort"), t("ai.store.tab_keep", "Keep on me")};
        int now = AiKit.seg(ui, "store-tabs", x + 30.0F, y + 26.0F, tabs, this.tab.ordinal());
        if (now != this.tab.ordinal()) {
            this.tab = Tab.values()[now];
            this.refresh();
        }

        StorageRoom room = this.view.room();
        if (this.tab == Tab.KEEP) {
            this.keep.draw(ui, x, y);
        } else if (room == null) {
            this.first(ui, x, y);
        } else if (this.tab == Tab.SORT) {
            this.sort.draw(ui, x, y);
        } else {
            this.room(ui, room, x, y, x + 30.0F + AiKit.segWidth(ui, tabs, 14.0F) + 16.0F);
        }

        this.pops.draw(ui);
    }

    /** No room set yet. */
    private void first(Ui6Context ui, float x, float y) {
        float w = 560.0F;
        float cx = x + W / 2.0F;
        float left = cx - w / 2.0F;
        AiIcon.BOX.drawCentered(ui.canvas(), cx, y + 158.0F, 52.0F, AiLook.accent());
        ui.textMiddle(AiLook.medium(), t("ai.store.first_title", "Where is your storage room?"), cx, y + 216.0F, 26.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        AiKit.para(ui, t("ai.store.first_body", "Stand in it and pick a distance, or mark a box in the world. Every chest, barrel and shulker box in it "
                        + "belongs to the room. Nothing moves until you ask for it."), left, y + 240.0F, w, 15.0F, 22.0F, AiLook.muted(),
                Ui6Canvas.Align.CENTER, 3, AiLook.ui());
        AiKit.tile(ui, left, y + 324.0F, w, 158.0F);
        this.pops.setter(ui, "first", left + 24.0F, y + 346.0F, w - 48.0F);
    }

    /** Board R7. */
    private void room(Ui6Context ui, StorageRoom room, float x, float y, float chipX) {
        int used = (int) this.view.containers().stream().filter(c -> !c.leftOut()).count();
        String name = ui.canvas().fit(AiLook.ui(), room.name(), 13.0F, 260.0F);
        float at = chipX + AiKit.chip(ui, used == 1 ? t("ai.store.chip_one", "{0} · 1 container", name) : t("ai.store.chip", "{0} · {1} containers", name, used),
                Chip.NEU, false, chipX, y + 31.0F) + 8.0F;
        if (!this.view.loaded()) {
            AiKit.chip(ui, t("ai.store.partly", "A part is too far away to see"), Chip.WA, false, at, y + 31.0F);
        }

        AiKit.sect(ui, t("ai.store.everything", "Everything in it"), x + 30.0F, y + 88.0F);
        AiKit.divV(ui, x + 960.0F, y + 24.0F, H - 48.0F);
        AiKit.sect(ui, t("ai.store.containers", "Containers"), x + 990.0F, y + 34.0F);
        AiKit.field(ui, "store-search", this.search, x + W - 370.0F, y + 24.0F, 340.0F, 40.0F, t("ai.store.find", "Find an item"), AiIcon.SEARCH);
        String typed = this.search.text().trim().toLowerCase(Locale.ROOT);
        this.items(ui, typed, x + 30.0F, y + 114.0F);
        float down = this.chests.size() + (this.unopened == null ? 0 : 1) > 6 ? 100.0F : 0.0F; // more than the board's six get more room
        this.containers(ui, typed, x + 990.0F, y + 64.0F, 408.0F + down);

        long all = this.view.totals().stream().mapToLong(StorageView.Total::count).sum();
        fact(ui, x + 990.0F, y + 486.0F + down, t("ai.store.items", "Items"), AiWords.num(all));
        fact(ui, x + 1160.0F, y + 486.0F + down, t("ai.store.kinds", "Kinds"), AiWords.num(this.view.totals().size()));
        fact(ui, x + 1330.0F, y + 486.0F + down, t("ai.store.free", "Free slots"), t("ai.store.of", "{0} of {1}", AiWords.num(this.view.freeSlots()),
                AiWords.num(this.view.slots())));

        float by = y + H - 72.0F;
        List<AiKit.Button> row = new ArrayList<>();
        row.add(new AiKit.Button("store-change", Btn.SEC, t("ai.store.change_room", "Change the room"), AiIcon.BOX));
        int never = this.view.neverOpened();
        if (never > 0) {
            row.add(new AiKit.Button("store-look", Btn.SEC, never == 1 ? t("ai.store.look_one", "Look into the new one")
                    : t("ai.store.look", "Look into the {0} new ones", never), AiIcon.EYE));
        }

        Object hit = AiKit.buttons(ui, x + 30.0F, by, 900.0F, 10.0F, row);
        if ("store-change".equals(hit)) {
            this.pops.openRoom(x + 30.0F, by - 10.0F);
        } else if ("store-look".equals(hit)) {
            this.start(new JobSpec.Sort(Storage.label(), true), shift());
        }

        String go = t("ai.store.sort_it", "Sort it");
        if (AiKit.button(ui, "store-sort", x + W - 30.0F - AiKit.buttonWidth(ui, Btn.PRI, go, AiIcon.PLAY, false), by, Btn.PRI, go, AiIcon.PLAY, false, used > 0)) {
            this.start(new JobSpec.Sort(Storage.label()), shift());
        }
    }

    private void items(Ui6Context ui, String typed, float x, float y) {
        List<StorageView.Total> shown = this.view.totals().stream().filter(i -> typed.isEmpty() || AiBlockPicker.matches(i.item(), AiKit.itemName(i.item()), typed)).toList();
        float h = H - 72.0F - 12.0F - 114.0F;
        float w = ACROSS * 114.0F - 10.0F;
        if (shown.isEmpty()) {
            String why = !typed.isEmpty() ? t("ai.store.no_match", "Nothing in it with that name") : this.view.containers().isEmpty()
                    ? t("ai.store.no_chests", "No chests, barrels or shulker boxes here. Change the room to where they are.") : this.view.neverOpened() > 0
                    ? t("ai.store.no_look", "Nobody has opened these chests yet. Look into them to see what is there.") : t("ai.store.all_empty", "The chests are empty.");
            AiIcon.BOX.drawCentered(ui.canvas(), x + w / 2.0F, y + 150.0F, 44.0F, AiLook.faint());
            AiKit.para(ui, why, x + 180.0F, y + 186.0F, w - 360.0F, 16.0F, 23.0F, AiLook.muted(), Ui6Canvas.Align.CENTER, 3, AiLook.ui());
            return;
        }

        int rows = (shown.size() + ACROSS - 1) / ACROSS;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "store-items");
        float top = y - scroll.begin(ui, "store-items", x, y, w + 14.0F, h, rows * 120.0F - 10.0F);
        String hovered = null;
        for (int i = 0; i < shown.size(); i++) {
            StorageView.Total item = shown.get(i);
            float tx = x + i % ACROSS * 114.0F;
            float ty = top + i / ACROSS * 120.0F;
            if (ty + 110.0F <= y || ty >= y + h) {
                continue;
            }

            Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("store-item", item.item()), tx, ty, 104.0F, 110.0F, true);
            float size = AiKit.stack(item.item()).getItem() instanceof BlockItem ? 42.0F : 40.0F;
            AiKit.item(ui, item.item(), tx + (104.0F - size) / 2.0F, ty + 21.5F, size);
            ui.textMiddle(AiLook.ui(), AiStorageWords.brief(item.count()), tx + 52.0F, ty + 81.0F, 16.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            if (st.hovered()) {
                hovered = AiKit.itemName(item.item()) + " · " + AiWords.num(item.count());
            }

            if (st.clicked()) {
                this.pops.openItem(item.item(), tx + 104.0F + 10.0F, ty);
            }
        }

        scroll.end(ui);
        ui.tooltip("store-item-name", hovered != null && !this.pops.isOpen(), hovered == null ? "" : hovered);
    }

    private void containers(Ui6Context ui, String typed, float x, float y, float h) {
        List<Chest> shown = this.chests.stream().filter(c -> typed.isEmpty() || c.box().items().keySet().stream()
                .anyMatch(id -> AiBlockPicker.matches(id, AiKit.itemName(id), typed))).toList();
        boolean never = this.unopened != null && typed.isEmpty();
        float w = 580.0F;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "store-chests");
        float at = y - 4.0F - scroll.begin(ui, "store-chests", x - 10.0F, y, w + 20.0F, h, (shown.size() + (never ? 1 : 0)) * 66.0F - 8.0F);
        for (Chest c : shown) {
            if (at + 58.0F > y && at < y + h) {
                Ui6Input.State st = AiKit.row(ui, AiKit.part("store-chest", c.pos()), x - 10.0F, at + 2.0F, w + 20.0F, 54.0F, false, true);
                if (st.clicked()) {
                    this.pops.openChest(c.pos(), x - AiStoragePops.CHEST_W - 20.0F, at);
                }

                boolean known = c.box().opened();
                boolean nearly = known && c.full() >= AiStorageWords.NEARLY;
                Chip kind = nearly ? Chip.WA : c.messy() ? Chip.BAD : Chip.NEU;
                String chip = c.box().leftOut() ? t("ai.store.left_out", "Left out") : c.box().shut() ? t("ai.store.shut", "Can't open")
                        : nearly ? t("ai.store.nearly", "Nearly full") : c.messy() ? t("ai.store.messy", "Messy") : null;
                line(ui, x, at, w, c.icon(), c.title(), c.sub(), known ? c.full() : -1.0F, chip, c.box().leftOut() || c.box().shut() ? Chip.NEU : kind);
            }

            at += 66.0F;
        }

        if (never) {
            line(ui, x, at, w, this.unopenedIcon, t("ai.store.unknown_title", "Not opened yet"), this.unopened, -1.0F, t("ai.store.unknown", "Unknown"), Chip.NEU);
        }

        scroll.end(ui);
    }

    private static void line(Ui6Context ui, float x, float y, float w, String icon, String title, String sub, float full, @Nullable String chip, Chip kind) {
        AiKit.item(ui, icon, x, y + 14.0F, 30.0F);
        AiKit.textFit(ui, AiLook.ui(), title, x + 44.0F, y + 12.0F, 16.0F, AiLook.ink(), 200.0F);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 44.0F, y + 31.0F, 12.5F, AiLook.muted(), 200.0F);
        AiKit.bar(ui, x + 258.0F, y + 29.0F - AiLook.barHeight() / 2.0F, 150.0F, Math.max(0.0F, full), full >= AiStorageWords.NEARLY ? AiLook.warning() : AiLook.accent());
        ui.textMiddle(AiLook.ui(), full < 0.0F ? "–" : percent(full), x + 422.0F, y + 29.0F, 13.0F, AiLook.muted());
        if (chip != null) {
            AiKit.chip(ui, chip, kind, false, x + w - AiKit.chipWidth(ui, chip, false, 13.0F), y + 16.0F);
        }
    }

    /** 1% at least when there is something in it, 100% only when it is full. */
    private static String percent(float full) {
        int p = full <= 0.0F ? 0 : full >= 1.0F ? 100 : Math.max(1, Math.min(99, Math.round(full * 100.0F)));
        return p + "%";
    }

    // ------------------------------------------------------------------------------------------------ shared by the tabs

    /** A small grey label over a value. */
    static void fact(Ui6Context ui, float x, float y, String label, String value) {
        AiKit.text(ui, AiLook.ui(), label, x, y, 13.0F, AiLook.muted());
        AiKit.text(ui, AiLook.medium(), value, x, y + 17.0F, 19.0F, AiLook.ink());
    }

    /** A switch with its name and a line under it; the new value. */
    static boolean option(Ui6Context ui, Object id, float x, float y, float w, String title, String sub, boolean on) {
        AiKit.textFit(ui, AiLook.ui(), title, x, y + 5.0F, 16.0F, AiLook.ink(), w - 70.0F);
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 24.0F, 12.5F, AiLook.muted(), w - 70.0F);
        return AiKit.toggle(ui, id, x + w - 46.0F, y + 9.0F, on, true);
    }
}
