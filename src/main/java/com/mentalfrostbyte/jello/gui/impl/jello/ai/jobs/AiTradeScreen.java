package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.jobs.TradeDesk;
import com.mentalfrostbyte.jello.ai.jobs.TradeWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeFinder;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Trade: every offer Jello has seen, bought from or sold to; how many, the highest price, "Get emeralds first", and what the
 * job would really do. Starts and queues the same trades {@code .ai buy} and {@code .ai sell} do.
 */
public final class AiTradeScreen extends AiScreen implements AiTradeWords.Names {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final float ROW = 82.0F;
    private static final float ROWS_TOP = 116.0F;
    private static final int MOST = 2304;
    private static final String BOOK = "minecraft:enchanted_book";
    /** Within this many blocks of a saved place a villager is "in" it. */
    private static final double NEAR = 48.0;
    /** What has no plural in English. */
    private static final Set<String> MASS = Set.of("wheat", "paper", "string", "coal", "leather", "flint", "rotten_flesh", "beef", "mutton",
            "chicken", "porkchop", "rabbit", "redstone", "lapis_lazuli", "glowstone", "quartz", "cod", "salmon", "bread", "stone", "granite", "diorite",
            "andesite", "clay_ball", "sweet_berries", "glass");

    /** What a trade is about: an item, and for a book its enchantment. */
    private record Thing(String item, @Nullable String enchantment, int level, String name) {
        boolean same(@Nullable Thing o) {
            return o != null && o.item.equals(this.item) && java.util.Objects.equals(o.enchantment, this.enchantment);
        }
    }

    /** An offer in the list. */
    private record Row(TradeMemory.Seen villager, TradeMemory.Offer offer, Thing thing, String place, double distance, @Nullable Chip chip, String said) {
    }

    private final boolean queue;
    private boolean buy = true;
    private final Ui6TextModel search = new Ui6TextModel().maxLength(64);
    private @Nullable Thing picked;
    private @Nullable UUID villager;
    private int count = 1;
    /** For each one; 0: any price. */
    private int most;
    private boolean sellFirst;

    private List<Row> rows = List.of();
    private boolean anySeen;
    private @Nullable Thing thing;
    private JobSpec.@Nullable Trade trade;
    private @Nullable String error;
    private TradeDesk.@Nullable Plan plan;
    private @Nullable String noReroll;
    private List<AiPlaces.Place> places = List.of();
    private long readAt;
    private @Nullable Object readFor;

    /** @param queue its main button adds to the queue */
    public AiTradeScreen(@Nullable Screen parent, boolean queue) {
        super("Trade", parent);
        this.queue = queue;
    }

    @Override
    protected boolean alwaysSix() {
        return true;
    }

    /** Everything set from {@code spec} (Tell Jello's Edit). */
    public AiTradeScreen fill(JobSpec.Trade spec) {
        this.buy = spec.buy();
        this.picked = new Thing(spec.item(), spec.enchantment(), spec.level(), name(spec.item(), spec.enchantment(), spec.level()));
        this.villager = spec.villager();
        this.count = spec.count();
        this.most = spec.each() || spec.maxPrice() == 0 ? spec.maxPrice() : Math.max(1, spec.maxPrice() / Math.max(1, spec.count()));
        this.sellFirst = spec.sellFirst();
        this.search.setText(TradeDesk.thing(spec));
        return this;
    }

    /** For the capture harness: typed into the search field. */
    public AiTradeScreen type(boolean buying, String text) {
        this.buy = buying;
        this.count = buying ? 1 : 0;
        this.search.setText(text);
        this.typed();
        return this;
    }

    // ------------------------------------------------------------------------------------------------ what is known

    private static Thing thing(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (id.equals(BOOK)) {
            for (Object2IntMap.Entry<Holder<Enchantment>> e : stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet()) {
                return new Thing(id, e.getKey().getRegisteredName(), e.getIntValue(), Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
            }
        }

        return new Thing(id, null, 0, stack.getHoverName().getString());
    }

    /** "Mending" for a book with it, else the item's name. */
    private static String name(String item, @Nullable String enchantment, int level) {
        var world = net.minecraft.client.Minecraft.getInstance().level;
        if (enchantment != null && item.equals(BOOK) && world != null) {
            for (Holder<Enchantment> e : world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).listElements().toList()) {
                if (e.getRegisteredName().equals(enchantment)) {
                    return level > 0 ? Enchantment.getFullname(e, level).getString() : e.value().description().getString();
                }
            }
        }

        JobSpec.Trade t = new JobSpec.Trade(true, item, enchantment, level, 1, 0, false, false, "");
        String full = TradeDesk.thing(t);
        return full.isEmpty() ? full : full.substring(0, 1).toUpperCase(Locale.ROOT) + full.substring(1);
    }

    /** The search changed: what it names is what is traded, with the count and the price when it says them. */
    private void typed() {
        this.villager = null;
        this.picked = null;
        TradeWords.Read read = this.search.text().isBlank() ? null : TradeDesk.read(this.buy, this.search.text());
        JobSpec.Trade t = read == null ? null : read.trade();
        if (t != null) {
            this.picked = new Thing(t.item(), t.enchantment(), t.level(), name(t.item(), t.enchantment(), t.level()));
            if (t.count() > 1) {
                this.count = t.count();
            }

            if (t.maxPrice() > 0) {
                this.most = t.each() ? t.maxPrice() : Math.max(1, t.maxPrice() / Math.max(1, t.count()));
            }

            this.sellFirst |= t.sellFirst();
        }
    }

    /** Reads the villagers, the bag and the chests again when something changed, and once a second. */
    private void read() {
        long now = System.currentTimeMillis();
        Object key = List.of(this.buy, this.search.text(), this.count, this.most, this.sellFirst, TradeMemory.version(), String.valueOf(this.picked), String.valueOf(this.villager));
        if (key.equals(this.readFor) && now - this.readAt < 1000L) {
            return;
        }

        this.readFor = key;
        this.readAt = now;
        this.places = AiPlaces.all();
        this.rows = this.rows(now);
        this.thing = this.picked != null ? this.picked : this.rows.isEmpty() ? null : this.rows.getFirst().thing();
        this.trade = null;
        this.error = null;
        this.plan = null;
        if (this.thing != null) {
            TradeWords.Read read = this.spec(this.sellFirst, false, this.villager);
            this.trade = read.trade();
            this.error = read.error();
            this.plan = this.trade == null ? null : TradeDesk.plan(this.trade);
        } else if (!this.search.text().isBlank()) {
            this.error = TradeDesk.read(this.buy, this.search.text()).error();
        }

        this.noReroll = TradeDesk.noReroll();
    }

    private TradeWords.Read spec(boolean selling, boolean reroll, @Nullable UUID only) {
        Thing t = java.util.Objects.requireNonNull(this.thing);
        TradeWords.Read read = TradeWords.check(this.buy, t.item(), this.buy ? t.enchantment() : null, t.level(), this.count, this.buy ? this.most : 0, this.buy && this.most > 0, reroll)
                .sellFirst(selling);
        return read.trade() == null || only == null ? read : new TradeWords.Read(read.trade().withVillager(only), null);
    }

    /** The offers the search finds, in stock and cheapest first; then librarians that could be rerolled for a book. */
    private List<Row> rows(long now) {
        List<Row> out = new ArrayList<>();
        List<Row> maybe = new ArrayList<>();
        this.anySeen = false;
        if (this.minecraft == null || this.minecraft.level == null || this.minecraft.player == null) {
            return out;
        }

        String q = this.search.text().strip().toLowerCase(Locale.ROOT);
        BlockPos at = this.minecraft.player.blockPosition();
        boolean book = this.buy && this.picked != null && this.picked.item().equals(BOOK) && this.picked.enchantment() != null;
        for (TradeMemory.Seen v : TradeMemory.all()) {
            if (!v.dimension().equals(this.minecraft.level.dimension())) {
                continue;
            }

            double d = Math.sqrt(v.pos().distSqr(at));
            boolean found = false;
            TradeMemory.Offer other = null;
            for (TradeMemory.Offer o : v.offers()) {
                boolean pays = is(o.result(), AiTradeWords.EMERALD);
                if (this.buy == pays || pays && !o.costB().isEmpty()) {
                    continue;
                }

                this.anySeen = true;
                Thing t = thing(this.buy ? o.result() : o.costA());
                boolean fits = q.isEmpty() || t.same(this.picked) && t.level() >= (this.picked == null ? 0 : this.picked.level())
                        || this.picked == null && t.name().toLowerCase(Locale.ROOT).contains(q);
                if (fits) {
                    found = true;
                    out.add(this.row(v, o, t, d, now));
                } else if (t.item().equals(BOOK)) {
                    other = o;
                }
            }

            if (book && !found && other != null && v.level() <= 1 && v.profession().equals("minecraft:librarian") && d <= TradeDesk.range()) {
                Thing t = thing(other.result());
                maybe.add(new Row(v, other, t, this.place(v.pos()), d, Chip.AC, AiWords.t("ai.trade.screen.maybe_reroll", "May be re-rolled")));
            }
        }

        out.sort(Comparator.comparing((Row r) -> r.chip() != Chip.OK).thenComparing(r -> r.thing().name())
                .thenComparingDouble(r -> (this.buy ? 1 : -1) * price(r.offer())).thenComparingDouble(Row::distance));
        maybe.sort(Comparator.comparingDouble(Row::distance));
        out.addAll(maybe);
        return out;
    }

    private Row row(TradeMemory.Seen v, TradeMemory.Offer o, Thing t, double d, long now) {
        Chip chip = Chip.OK;
        String said = this.buy ? AiWords.t("ai.trade.screen.in_stock", "In stock") : AiWords.t("ai.trade.screen.buying", "Buying");
        if (d > TradeDesk.range()) {
            chip = Chip.NEU;
            said = AiWords.t("ai.trade.screen.too_far", "Too far away");
        } else if (o.outOfStock()) {
            boolean back = TradeDesk.mayBeRestocked(v, now);
            chip = back ? Chip.WA : Chip.BAD;
            said = back ? AiWords.t("ai.trade.screen.maybe_back", "May be back") : AiWords.t("ai.trade.screen.out", "Out of stock");
        } else if (this.buy && this.most > 0 && emeralds(o) > (long) this.most * o.result().getCount()) {
            chip = Chip.WA;
            said = AiWords.t("ai.trade.screen.dear", "Over your price");
        }

        return new Row(v, o, t, this.place(v.pos()), d, chip, said);
    }

    private static boolean is(ItemStack stack, String id) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(id);
    }

    private static int emeralds(TradeMemory.Offer o) {
        return (is(o.costA(), AiTradeWords.EMERALD) ? o.costA().getCount() : 0) + (is(o.costB(), AiTradeWords.EMERALD) ? o.costB().getCount() : 0);
    }

    /** Emeralds for one item. */
    private double price(TradeMemory.Offer o) {
        return this.buy ? emeralds(o) / (double) Math.max(1, o.result().getCount()) : o.result().getCount() / (double) Math.max(1, o.costA().getCount());
    }

    // ------------------------------------------------------------------------------------------------ names

    private AiPlaces.@Nullable Place near(BlockPos pos) {
        AiPlaces.Place best = null;
        double bestD = NEAR * NEAR;
        for (AiPlaces.Place p : this.places) {
            double dx = p.pos().getX() - pos.getX();
            double dz = p.pos().getZ() - pos.getZ();
            if (p.kind() != AiPlaces.DEATH && dx * dx + dz * dz <= bestD) {
                bestD = dx * dx + dz * dz;
                best = p;
            }
        }

        return best;
    }

    private String place(BlockPos pos) {
        AiPlaces.Place p = this.near(pos);
        return p == null ? AiWords.coords(pos) : p.name();
    }

    @Override
    public String where(BlockPos pos) {
        AiPlaces.Place p = this.near(pos);
        return p == null ? AiWords.t("ai.trade.screen.at", "at {0}", AiWords.coords(pos)) : AiWords.t("ai.trade.screen.near", "near {0}", p.name());
    }

    @Override
    public String count(String item, int n) {
        String name = AiWords.lowerName(AiKit.itemName(item));
        return AiWords.num(n) + " " + (n == 1 || MASS.contains(item.substring(item.indexOf(':') + 1)) ? name : AiWords.plural(name));
    }

    @Override
    public String thing(JobSpec.Trade t, int n) {
        if (t.enchantment() == null) {
            return this.count(t.item(), n);
        }

        String name = TradeDesk.thing(t);
        return AiWords.num(n) + " " + (n == 1 || !t.item().equals(BOOK) ? name : AiWords.plural(name));
    }

    private static String icon(String profession) {
        return "minecraft:" + switch (profession.substring(profession.indexOf(':') + 1)) {
            case "armorer" -> "iron_chestplate";
            case "butcher" -> "porkchop";
            case "cartographer" -> "map";
            case "cleric" -> "ender_pearl";
            case "farmer" -> "wheat";
            case "fisherman" -> "cod";
            case "fletcher" -> "arrow";
            case "leatherworker" -> "leather";
            case "librarian" -> "book";
            case "mason" -> "brick";
            case "shepherd" -> "shears";
            case "toolsmith" -> "iron_pickaxe";
            case "weaponsmith" -> "iron_sword";
            default -> "emerald";
        };
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public HubPage hubPage() {
        return HubPage.TRADE;
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        this.read();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.name.trade", "Trade"), x, y, W, H);
        this.list(ui, x, y);
        AiKit.divV(ui, x + 930.0F, y + 24.0F, H - 48.0F);
        this.side(ui, x + 960.0F, y);
    }

    private void list(Ui6Context ui, float x, float y) {
        String[] sides = {AiWords.t("ai.trade.screen.buy", "Buy"), AiWords.t("ai.trade.screen.sell", "Sell")};
        int on = this.buy ? 0 : 1;
        int side = AiKit.seg(ui, "side", x + 30.0F, y + 28.0F, sides, on);
        if (side != on) {
            this.buy = side == 0;
            this.count = this.buy ? 1 : 0;
            this.typed();
            this.read();
        }

        float fx = x + 30.0F + AiKit.segWidth(ui, sides, 14.0F) + 12.0F;
        if (AiKit.field(ui, "search", this.search, fx, y + 26.0F, 380.0F, 40.0F, AiWords.t("ai.trade.screen.search", "Search items and enchantments"), AiIcon.SEARCH)) {
            this.typed();
            this.read();
        }

        AiKit.sect(ui, this.buy ? AiWords.t("ai.trade.screen.sellers", "Who sells it") : AiWords.t("ai.trade.screen.buyers", "Who buys it"), x + 30.0F, y + 92.0F);
        boolean book = this.buy && this.thing != null && this.thing.item().equals(BOOK) && this.thing.enchantment() != null;
        int shown = book ? Math.max(3, Math.min(5, this.rows.size())) : 7;
        float height = shown * ROW - 6.0F;
        float top = y + ROWS_TOP;
        if (this.rows.isEmpty()) {
            this.empty(ui, x + 30.0F, top + 4.0F);
        } else {
            UUID going = this.plan == null || this.plan.from() == null ? this.villager : this.plan.from().villager();
            Ui6Scroll scroll = Ui6Scroll.of(ui, "sellers");
            float off = scroll.begin(ui, "sellers", x + 16.0F, top, 898.0F, height, this.rows.size() * ROW - 6.0F);
            for (int i = 0; i < this.rows.size(); i++) {
                float ry = top + i * ROW - off;
                if (ry + 76.0F >= top && ry <= top + height) {
                    Row r = this.rows.get(i);
                    this.offer(ui, i, r, x + 20.0F, ry, r.villager().id().equals(going) && r.thing().same(this.thing));
                }
            }

            scroll.end(ui);
        }

        if (book) {
            this.reroll(ui, x + 30.0F, top + shown * ROW + 22.0F);
        }
    }

    private void empty(Ui6Context ui, float x, float y) {
        AiKit.dashedBox(ui, x, y, 870.0F, 150.0F, AiLook.rTile(), 1.5F, AiLook.divider());
        String title = !this.anySeen ? AiWords.t("ai.trade.screen.none", "No trades seen yet")
                : this.buy ? AiWords.t("ai.trade.screen.nobody_sells", "Nobody you have met sells that")
                : AiWords.t("ai.trade.screen.nobody_buys", "Nobody you have met buys that");
        String sub = this.thing != null ? AiWords.t("ai.trade.screen.looks", "Jello AI can look at the villagers near you: it opens their trades one by one.")
                : this.anySeen ? AiWords.t("ai.trade.screen.other_word", "Try another word, or its full name.")
                : TradeFinder.active() ? AiWords.t("ai.trade.screen.open_one", "Open a villager’s trades and they show up here, or type what you want.")
                : AiWords.t("ai.trade.screen.finder_off", "Type what you want and Jello AI looks for it. With Trade Finder on, trades you open yourself show up here too.");
        ui.textMiddle(AiLook.ui(), title, x + 435.0F, y + 60.0F, 16.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.ui(), sub, x + 435.0F, y + 86.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
    }

    private void offer(Ui6Context ui, int i, Row r, float x, float y, boolean going) {
        boolean clicked = AiKit.row(ui, AiKit.part("offer", i), x, y, 880.0F, 76.0F, going, true).clicked();
        ui.canvas().roundRect(x + 16.0F, y + 15.0F, 46.0F, 46.0F, 12.0F, AiLook.field());
        AiKit.item(ui, icon(r.villager().profession()), x + 25.0F, y + 24.0F, 28.0F);
        AiKit.textFit(ui, AiLook.ui(), r.villager().professionName(), x + 78.0F, y + 20.0F, 16.0F, AiLook.ink(), 290.0F);
        AiKit.textFit(ui, AiLook.ui(), r.place() + " · " + AiWords.distance(r.distance()) + " · "
                + AiWords.t("ai.trade.screen.seen", "seen {0}", AiWords.ago(r.villager().seenAt())), x + 78.0F, y + 41.0F, 12.5F, AiLook.muted(), 290.0F);

        ItemStack what = this.buy ? r.offer().result() : r.offer().costA();
        ui.canvas().item(what, x + 384.0F, y + 24.0F, 28.0F, false);
        String name = what.getCount() > 1 ? AiWords.num(what.getCount()) + " × " + r.thing().name() : r.thing().name();
        AiKit.textFit(ui, AiLook.ui(), name, x + 421.0F, y + 28.4F, 16.0F, AiLook.ink(), 148.0F);
        float px = x + 580.0F;
        for (ItemStack cost : this.buy ? List.of(r.offer().costA(), r.offer().costB()) : List.of(r.offer().result())) {
            if (!cost.isEmpty()) {
                ui.canvas().item(cost, px, y + 28.0F, 20.0F, false);
                px += 27.0F + ui.textMiddle(AiLook.ui(), AiWords.num(cost.getCount()), px + 27.0F, y + 38.0F, 17.0F, AiLook.ink()) + 12.0F;
            }
        }

        if (r.chip() != null) {
            AiKit.chip(ui, r.said(), r.chip(), false, x + 864.0F - AiKit.chipWidth(ui, r.said(), false, 13.0F), y + 25.0F);
        }

        if (clicked) {
            if (r.chip() == Chip.AC) {
                return; // it doesn't sell the book: the button below is what may change that
            }

            this.picked = r.thing();
            this.villager = r.villager().id().equals(this.villager) ? null : r.villager().id();
            if (this.buy && this.count < what.getCount()) {
                this.count = what.getCount();
            }

            this.read();
        }
    }

    private void reroll(Ui6Context ui, float x, float y) {
        AiKit.tile(ui, x, y, 870.0F, 150.0F);
        AiKit.sect(ui, AiWords.t("ai.trade.screen.none_good", "None of them any good?"), x + 22.0F, y + 18.0F);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.trade.screen.reroll_title", "Re-roll a librarian"), x + 22.0F, y + 44.0F, 16.0F, AiLook.ink());
        TradeDesk.Known sells = this.villager == null && this.plan != null ? this.plan.from() : null;
        String text = AiWords.t("ai.trade.screen.reroll_text", "Takes its lectern away and puts it back until it sells {0} at your price. Only works on a villager nobody has traded with. Stops after {1} tries.",
                this.thing == null ? "" : this.thing.name(), TradeDesk.mostRerolls());
        String not = sells != null ? AiWords.t("ai.trade.screen.reroll_has", "Not needed: the {0} {1} sells it at your price.", AiWords.lowerName(sells.profession()), this.where(sells.pos()))
                : this.noReroll == null ? null : this.noReroll + ".";
        float h = AiKit.para(ui, text, x + 22.0F, y + 67.0F, 600.0F, 13.5F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        if (not != null) {
            AiKit.textFit(ui, AiLook.ui(), not, x + 22.0F, y + 69.0F + h, 13.5F, AiLook.warnInk(), 640.0F);
        }

        String label = AiWords.t("ai.trade.screen.reroll", "Re-roll");
        float w = AiKit.buttonWidth(ui, Btn.SEC, label, AiIcon.RETRY, false);
        if (AiKit.button(ui, "reroll", x + 870.0F - 22.0F - w, y + 52.0F, Btn.SEC, label, AiIcon.RETRY, false, not == null)) {
            this.start(this.spec(this.sellFirst, true, null).trade(), false);
        }
    }

    // ------------------------------------------------------------------------------------------------ the right side

    private void side(Ui6Context ui, float x, float y) {
        Thing t = this.thing;
        if (t == null) {
            AiKit.h2(ui, AiWords.t("ai.trade.screen.nothing", "Nothing picked"), x, y + 34.0F, Ui6Canvas.Align.LEFT);
            AiKit.para(ui, this.error != null ? this.error : AiWords.t("ai.trade.screen.pick", "Pick an offer on the left, or type what you want: “mending book”, “16 ender pearls”."), x,
                    y + 70.0F, 610.0F, 15.0F, 22.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
            return;
        }

        TradeDesk.Plan p = this.plan;
        AiKit.item(ui, t.item(), x, y + 34.0F, 52.0F);
        AiKit.text(ui, AiLook.medium(), ui.canvas().fit(AiLook.medium(), t.name(), AiLook.h2(), 540.0F), x + 68.0F, y + 39.0F, AiLook.h2(), AiLook.ink());
        TradeMemory.Seen only = this.villager == null || p != null && p.from() != null ? null
                : this.rows.stream().map(Row::villager).filter(v -> v.id().equals(this.villager)).findFirst().orElse(null);
        String who = only != null ? only.professionName() : p == null || p.from() == null ? null : p.from().profession();
        BlockPos there = only != null ? only.pos() : p == null || p.from() == null ? null : p.from().pos();
        String from = who == null || there == null ? this.buy ? AiWords.t("ai.trade.screen.any_seller", "From whoever sells it near you")
                : AiWords.t("ai.trade.screen.any_buyer", "To whoever buys it near you")
                : this.buy ? AiWords.t("ai.trade.screen.from", "From the {0} {1}", AiWords.lowerName(who), this.where(there))
                : AiWords.t("ai.trade.screen.to", "To the {0} {1}", AiWords.lowerName(who), this.where(there));
        AiKit.textFit(ui, AiLook.ui(), from, x + 68.0F, y + 66.0F, 14.0F, AiLook.muted(), 540.0F);

        int per = p == null || p.from() == null ? 1 : Math.max(1, this.buy ? p.from().offer().result().getCount() : p.from().offer().costA().getCount());
        this.option(ui, x, y + 124.0F, AiWords.t("ai.trade.screen.how_many", "How many"), per == 1 ? null : this.buy ? AiWords.t("ai.trade.screen.come", "They come {0} at a time", per)
                : AiWords.t("ai.trade.screen.takes", "They take {0} at a time", per));
        this.count = AiKit.stepper(ui, "count", x + 610.0F - AiKit.STEPPER_W, y + 127.0F, this.count, this.buy ? per : 0, MOST, per,
                this.count == 0 ? AiWords.t("ai.trade.screen.all", "All") : AiWords.num(this.count));
        float facts = y + 316.0F;
        if (this.buy) {
            this.option(ui, x, y + 178.0F, AiWords.t("ai.trade.screen.most", "Pay at most"), AiWords.t("ai.trade.screen.each", "For each one"));
            AiKit.item(ui, AiTradeWords.EMERALD, x + 610.0F - AiKit.STEPPER_W - 30.0F, y + 188.0F, 20.0F);
            this.most = AiKit.stepper(ui, "most", x + 610.0F - AiKit.STEPPER_W, y + 182.0F, this.most, 0, 64, this.most == 0 ? AiWords.t("ai.trade.screen.any", "Any") : AiWords.num(this.most));
            this.option(ui, x, y + 236.0F, AiWords.t("ai.trade.screen.sell_first", "Get emeralds first"),
                    AiWords.t("ai.trade.screen.sell_first_sub", "Sells sticks, wheat and the like when you’re short, never tools or food"));
            this.sellFirst = AiKit.toggle(ui, "sell_first", x + 564.0F, y + 242.0F, this.sellFirst, true);
        }

        this.facts(ui, x, facts, p);
        AiKit.tile(ui, x, y + 396.0F, 610.0F, 138.0F);
        AiKit.sect(ui, AiWords.t("ai.trade.screen.will", "What Jello AI will do"), x + 22.0F, y + 414.0F);
        boolean legit = JelloAi.get().legit();
        boolean nothing = !this.buy && p != null && p.have().values().stream().mapToInt(Integer::intValue).sum() + p.chests().values().stream().mapToInt(Integer::intValue).sum() == 0;
        String what = legit ? AiWords.t("ai.trade.notLegit", "Trading runs in Jello, not in Jello Legit") + "." : this.trade == null || p == null ? this.error == null ? "" : this.error
                : nothing ? AiWords.t("ai.trade.noneToSell", "You have no {0} to sell", AiWords.lowerName(AiKit.itemName(t.item()))) + "."
                : AiTradeWords.what(this.trade, p, this);
        AiKit.para(ui, what, x + 22.0F, y + 440.0F, 566.0F, 15.0F, 22.0F, AiLook.ink(), Ui6Canvas.Align.LEFT, 4, AiLook.ui());

        boolean can = this.trade != null && !legit && !nothing;
        // Nobody known to buy from: it looks around, unless one villager was picked and that one can't.
        boolean now = can && p != null && (p.from() == null ? this.villager == null || p.why() == null : p.items() > 0);
        String get = this.buy ? AiWords.t("ai.trade.screen.get", "Get it") : AiWords.t("ai.trade.screen.sell_it", "Sell it");
        String add = AiWords.t("ai.goto.add_queue", "Add to queue");
        String main = this.queue ? add : get;
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.PLAY;
        String second = this.queue ? get : add;
        AiIcon secondIcon = this.queue ? AiIcon.PLAY : AiIcon.PLUS;
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false);
        float sw = AiKit.buttonWidth(ui, Btn.SEC, second, secondIcon, false);
        float bx = x + 610.0F - mw;
        float by = y + H - 72.0F;
        if (AiKit.button(ui, "main", bx, by, Btn.PRI, main, mainIcon, false, this.queue ? can : now)) {
            this.start(this.trade, this.queue || shift());
        }

        if (AiKit.button(ui, "second", bx - 10.0F - sw, by, Btn.SEC, second, secondIcon, false, this.queue ? now : can)) {
            this.start(this.trade, !this.queue);
        }
    }

    private void option(Ui6Context ui, float x, float y, String title, @Nullable String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + (sub == null ? 9.0F : 3.0F), 16.0F, AiLook.ink());
        if (sub != null) {
            AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), 548.0F);
        }
    }

    private void facts(Ui6Context ui, float x, float y, TradeDesk.@Nullable Plan p) {
        String unknown = AiWords.t("ai.trade.screen.unknown", "Not known yet");
        boolean offer = p != null && p.from() != null;
        Map<String, Integer> have = p == null ? Map.of() : p.have();
        boolean short_ = offer && p.cost().entrySet().stream().anyMatch(e -> have.getOrDefault(e.getKey(), 0) < e.getValue());
        String first = !offer ? unknown : this.buy ? AiTradeWords.counts(p.cost(), this) : this.count(AiTradeWords.EMERALD, p.gets());
        this.fact(ui, x, y, this.buy ? AiWords.t("ai.trade.screen.costs", "It costs") : AiWords.t("ai.trade.screen.gets", "You get"), first, AiLook.ink());
        this.fact(ui, x + 205.0F, y, AiWords.t("ai.trade.screen.have", "You have"), p == null ? unknown : AiTradeWords.counts(have, this), short_ ? AiLook.warnInk() : AiLook.ink());
        this.fact(ui, x + 410.0F, y, AiWords.t("ai.trade.screen.chests", "In chests"), p == null ? unknown : this.inChests(p.chests()), AiLook.ink());
    }

    private String inChests(Map<String, Integer> chests) {
        Map<String, Integer> there = new java.util.LinkedHashMap<>(chests);
        there.values().removeIf(n -> n == 0);
        return there.isEmpty() ? AiWords.t("ai.trade.screen.no_chests", "Nothing") : AiTradeWords.counts(there, this);
    }

    private void fact(Ui6Context ui, float x, float y, String label, String value, int color) {
        AiKit.text(ui, AiLook.ui(), label, x, y, 13.0F, AiLook.muted());
        AiKit.textFit(ui, AiLook.ui(), value, x, y + 20.0F, 16.0F, color, 195.0F);
    }

    private void start(JobSpec.@Nullable Trade spec, boolean queueIt) {
        if (spec != null && AiActions.run(spec, queueIt)) {
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }
}
