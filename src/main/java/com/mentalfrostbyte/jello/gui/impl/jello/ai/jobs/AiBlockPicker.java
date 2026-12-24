package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.jobs.FillLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.SwapFinder;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Choosing the block to build with (board Q4), or any item: what the player carries, what the known chests hold, then every one. */
final class AiBlockPicker {
    static final float W = 432.0F;
    static final float H = 452.0F;
    private static final float CELL = 52.0F;
    private static final float GAP = 6.0F;
    private static final int ACROSS = 7;
    private static final float HEAD = 24.0F;
    private static final float BETWEEN = 14.0F;

    private record Entry(String id, int count) {
    }

    private record Section(String title, List<Entry> blocks) {
        float height() {
            return HEAD + (this.blocks.size() + ACROSS - 1) / ACROSS * (CELL + GAP) - GAP;
        }
    }

    private static @Nullable List<Entry> every;
    private static @Nullable List<Entry> everyItem;

    /** Every item and not only blocks to build with. */
    private final boolean items;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(40);
    private boolean open;
    private boolean focus;
    private List<Entry> bag = List.of();
    private List<Entry> chests = List.of();
    /** Picking what stands for this block of a schematic: only what fits there, itself and its likes first. Else null. */
    private @Nullable Block swaps;
    private List<Entry> own = List.of();
    private List<Entry> like = List.of();
    private List<Entry> fitting = List.of();

    AiBlockPicker() {
        this(false);
    }

    AiBlockPicker(boolean items) {
        this.items = items;
    }

    boolean isOpen() {
        return this.open;
    }

    /** What {@code own}, a block of a schematic, can become (board R4); picking {@code own} itself keeps it. */
    void openFor(Block own) {
        List<Entry> likes = new ArrayList<>();
        List<Entry> all = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item instanceof BlockItem places && SwapFinder.fits(own, places.getBlock())
                    && BuiltInRegistries.ITEM.getKey(item).equals(BuiltInRegistries.BLOCK.getKey(places.getBlock()))) {
                Entry e = new Entry(BuiltInRegistries.ITEM.getKey(item).toString(), 0);
                all.add(e);
                // Doors with doors, stairs with stairs: a kind of block with a class of its own.
                if (own.getClass() != Block.class && (own.getClass().isInstance(places.getBlock()) || places.getBlock().getClass().isInstance(own))
                        && places.getBlock().getClass() != Block.class) {
                    likes.add(e);
                }
            }
        }

        this.open();
        this.swaps = own;
        this.own = List.of(new Entry(BuiltInRegistries.BLOCK.getKey(own).toString(), 0));
        this.like = List.copyOf(likes);
        this.fitting = List.copyOf(all);
        java.util.Set<String> fits = new java.util.HashSet<>(all.stream().map(Entry::id).toList());
        this.bag = this.carried.stream().filter(e -> fits.contains(e.id())).toList();
        this.chests = this.stored.stream().filter(e -> fits.contains(e.id())).toList();
    }

    void open() {
        this.swaps = null;
        this.open = true;
        this.focus = true;
        this.search.setText("");
        LocalPlayer player = Minecraft.getInstance().player;
        Map<Item, Integer> carried = new HashMap<>();
        Map<Item, Integer> stored = new HashMap<>();
        if (player != null) {
            for (ItemStack stack : player.getInventory()) {
                if (!stack.isEmpty()) {
                    carried.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }

            KnownStock.near(player).forEach((item, held) -> stored.put(item, held.count()));
        }

        this.carried = this.every(carried);
        this.stored = this.every(stored);
        this.bag = this.most(this.carried);
        this.chests = this.most(this.stored);
    }

    private List<Entry> carried = List.of();
    private List<Entry> stored = List.of();

    void close() {
        this.open = false;
    }

    /** The block {@code item} places when Jello can build with it, else null. */
    static @Nullable String block(Item item) {
        if (!(item instanceof BlockItem places)) {
            return null;
        }

        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return id.equals(BuiltInRegistries.BLOCK.getKey(places.getBlock())) && FillLook.placeable(id.toString()) ? id.toString() : null;
    }

    /** Those Jello can fill a box with; every one where any item will do. */
    private List<Entry> most(List<Entry> from) {
        return this.items ? from : from.stream().filter(e -> FillLook.placeable(e.id())).toList();
    }

    private List<Entry> every(Map<Item, Integer> counts) {
        List<Entry> out = new ArrayList<>();
        counts.forEach((item, n) -> {
            Identifier id = BuiltInRegistries.ITEM.getKey(item);
            if (this.items || item instanceof BlockItem places && id.equals(BuiltInRegistries.BLOCK.getKey(places.getBlock()))) {
                out.add(new Entry(id.toString(), n));
            }
        });
        out.sort(Comparator.comparingInt((Entry e) -> -e.count()).thenComparing(Entry::id));
        return out;
    }

    private static List<Entry> every() {
        if (every == null) {
            List<Entry> all = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                String id = block(item);
                if (id != null) {
                    all.add(new Entry(id, 0));
                }
            }

            every = List.copyOf(all);
        }

        return every;
    }

    private static List<Entry> everyItem() {
        if (everyItem == null) {
            everyItem = BuiltInRegistries.ITEM.stream().filter(i -> i != net.minecraft.world.item.Items.AIR)
                    .map(i -> new Entry(BuiltInRegistries.ITEM.getKey(i).toString(), 0)).toList();
        }

        return everyItem;
    }

    private List<Section> sections() {
        List<Section> out = new ArrayList<>();
        if (this.swaps != null) {
            this.section(out, AiWords.t("ai.blocks.keep", "Keep it"), this.own);
            this.section(out, AiWords.t("ai.blocks.like", "The same kind"), this.like);
        }

        this.section(out, AiWords.t("ai.blocks.bag", "In your bag"), this.bag);
        this.section(out, AiWords.t("ai.blocks.chests", "In your chests"), this.chests);
        if (this.items) {
            this.section(out, AiWords.t("ai.items.all", "All items"), everyItem());
        } else {
            this.section(out, AiWords.t("ai.blocks.all", "All blocks"), this.swaps != null ? this.fitting : every());
        }

        return out;
    }

    private void section(List<Section> out, String title, List<Entry> from) {
        String typed = this.search.text().trim().toLowerCase(Locale.ROOT);
        List<Entry> shown = typed.isEmpty() ? from : from.stream().filter(e -> matches(e.id(), AiKit.itemName(e.id()), typed)).toList();
        if (!shown.isEmpty()) {
            out.add(new Section(title, shown));
        }
    }

    /** Every word typed is in the block's name or its id. */
    static boolean matches(String id, String name, String typed) {
        String in = name.toLowerCase(Locale.ROOT) + " " + id.substring(id.indexOf(':') + 1).replace('_', ' ');
        for (String word : typed.split("[\\s_]+")) {
            if (!in.contains(word)) {
                return false;
            }
        }

        return true;
    }

    /** Draws it over the screen, last; returns the block picked this frame, or null. */
    @Nullable String draw(Ui6Context ui, float x, float y, String selected) {
        if (!this.open) {
            return null;
        }

        if (ui.input.escaped("blocks-esc")) {
            this.close();
            return null;
        }

        ui.input.escapable("blocks-esc");
        Ui6Input.State outside = ui.input.widget("blocks-outside", 0.0F, 0.0F, ui.width(), ui.height(), false);
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, W, H, AiLook.rMenu(), AiLook.menuShadow());
        c.roundRect(x, y, W, H, AiLook.rMenu(), AiLook.card());
        ui.input.block("blocks-box", x, y, W, H);
        AiKit.field(ui, "blocks-search", this.search, x + 16.0F, y + 16.0F, W - 32.0F, 38.0F,
                this.items ? AiWords.t("ai.items.search", "Search items") : AiWords.t("ai.blocks.search", "Search blocks"), AiIcon.SEARCH);
        if (this.focus) {
            this.focus = false;
            ui.input.focus("blocks-search");
        }

        List<Section> sections = this.sections();
        String picked = null;
        if (this.search.submitted() && !sections.isEmpty()) {
            picked = sections.getFirst().blocks().getFirst().id();
        }

        float top = y + 66.0F;
        float h = H - 66.0F - 8.0F;
        if (sections.isEmpty()) {
            ui.textMiddle(AiLook.ui(), this.items ? AiWords.t("ai.items.none", "No item with that name")
                    : AiWords.t("ai.blocks.none", "No block with that name"), x + W / 2.0F, top + 40.0F, 15.0F,
                    AiLook.muted(), Ui6Canvas.Align.CENTER);
        }

        float content = 8.0F;
        for (Section s : sections) {
            content += s.height() + BETWEEN;
        }

        Ui6Scroll scroll = Ui6Scroll.of(ui, "blocks");
        float at = top - scroll.begin(ui, "blocks", x, top, W, h, content);
        String hovered = null;
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            if (at + HEAD > top && at < top + h) {
                AiKit.sect(ui, s.title(), x + 16.0F, at + 3.0F);
            }

            for (int n = 0; n < s.blocks().size(); n++) {
                float cy = at + HEAD + n / ACROSS * (CELL + GAP);
                if (cy + CELL <= top || cy >= top + h) {
                    continue;
                }

                float cx = x + 16.0F + n % ACROSS * (CELL + GAP);
                Entry e = s.blocks().get(n);
                Ui6Input.State st = this.cell(ui, AiKit.part("blocks" + i, n), e, cx, cy, e.id().equals(selected));
                if (st.hovered()) {
                    hovered = e.id();
                }

                if (st.clicked()) {
                    picked = e.id();
                }
            }

            at += s.height() + BETWEEN;
        }

        scroll.end(ui);
        ui.tooltip("blocks-name", hovered != null, hovered == null ? "" : AiKit.itemName(hovered));
        if (picked != null || outside.clicked()) {
            this.close();
        }

        return picked;
    }

    private Ui6Input.State cell(Ui6Context ui, Object id, Entry e, float x, float y, boolean on) {
        Ui6Input.State st = ui.input.widget(id, x, y, CELL, CELL, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, CELL, CELL, AiLook.rRow(), on ? AiLook.selected() : st.hovered() ? Ui6Color.darken(AiLook.field(), 0.05F) : AiLook.field());
        if (on || st.focusVisible()) {
            c.roundRect(x, y, CELL, CELL, AiLook.rRow(), 0, 2.0F, AiLook.accent());
        }

        AiKit.item(ui, e.id(), x + 10.0F, y + 7.0F, 32.0F);
        if (e.count() > 0) {
            ui.textMiddle(AiLook.medium(), AiWords.num(e.count()), x + CELL - 4.0F, y + CELL - 8.0F, 12.0F, AiLook.ink(), Ui6Canvas.Align.RIGHT);
        }

        return st;
    }
}
