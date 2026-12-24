package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeMemory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.impl.world.villager.LibrarianReroll;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Buys an item from villagers or sells one to them (CR-B5-AI-TRADE). It goes to the best villager {@link TradeMemory}
 * knows, else looks at the trades of loaded villagers with the right job, and with {@code reroll} at last rerolls a
 * librarian nobody has traded with. Trades one whole step at a time and counts what really came once the screen is closed.
 * What the bag lacks to pay comes from chests Jello knows, and with {@code sellFirst} then from selling what
 * {@link SellFirst} allows, each sale a trade of its own inside this one. Never hits a villager and digs no way through a village.
 */
final class TradeJob extends WalkJobs.TripJob implements AgentSteps.Says {
    /** How far a remembered villager may be. */
    static final int RANGE = 256;
    static final int REROLLS = 200;
    /** How near the eyes are to a lectern the job breaks and puts back. */
    private static final double LECTERN_REACH = 3.0;
    private static final double REACH = 3.0;
    private static final int OPEN_TICKS = 60;
    private static final int MOST_OPENS = 4;
    private static final int MOST_WALKS = 6;
    private static final int GONE_TICKS = 40;
    private static final int STEP_TICKS = 20;
    /** Ticks between two clicks. */
    private static final int PACE = 2;

    private enum Stage {
        PICK, FETCH, SELL, WALK, OPEN, READ, TRADE, SETTLE, REROLL
    }

    private final JobSpec.Trade trade;
    private final AgentSteps.Looker looker;
    private Stage stage = Stage.PICK;
    private int wait;
    /** Items wanted in all; set at the first pick when everything is sold. */
    private int wanted;
    private boolean counted;
    private int done;
    private final Map<String, Integer> spent = new LinkedHashMap<>();
    private final Map<String, Integer> gained = new LinkedHashMap<>();

    /** The villager it is after, and where it was last. */
    private @Nullable UUID target;
    private @Nullable BlockPos targetAt;
    private @Nullable BlockPos tripTo;
    private int walks;
    private int gone;
    private int opened;
    private final Map<UUID, Integer> opens = new HashMap<>();
    /** Villagers it is through with, and why the last useful one was. */
    private final Set<UUID> skip = new HashSet<>();
    private @Nullable String skipped;
    private int tradedNothing;

    private @Nullable ChestTrip chest;
    private JobSpec.@Nullable Place chestAt;
    private final Set<BlockPos> badChests = new HashSet<>();
    /** The bag was full on the last fetch: trade with what it holds first. */
    private boolean noFetch;

    /** Selling something for the emeralds that are missing, what that sold, and items it doesn't work for. */
    private @Nullable TradeJob sale;
    private final Map<String, Integer> sold = new LinkedHashMap<>();
    private final Set<String> noSale = new HashSet<>();

    /** The visit: the bag before it, and what the clicks should have brought so far. */
    private @Nullable Map<String, Integer> before;
    private int wantedBefore;
    private int expected;
    private int expectedSpent;
    /** What the trades of this visit cost, by item id. */
    private final Set<String> costs = new HashSet<>();
    private boolean selected;
    private boolean bagFull;

    private @Nullable LibrarianReroll reroll;
    private final Set<UUID> noReroll = new HashSet<>();
    private int tries;
    private @Nullable String rerollEnd;
    private boolean pickingUp;
    private @Nullable Vec3 aimed;

    /** The one that runs, for {@link TradeDesk}. */
    private static @Nullable TradeJob running;

    private @Nullable String said;

    TradeJob(JelloAiEngine ai, JobSpec.Trade trade) {
        super(ai, trade);
        this.trade = trade;
        this.wanted = trade.count();
        this.looker = new AgentSteps.Looker(ai);
    }

    // ---- what is read from outside ----

    static @Nullable TradeJob running() {
        return running;
    }

    @Override
    public @Nullable String said() {
        return this.said;
    }

    JobSpec.Trade trade() {
        return this.trade;
    }

    TradeDesk.View view() {
        TradeDesk.Step step = switch (this.stage) {
            case PICK, WALK -> TradeDesk.Step.WALKING;
            case FETCH -> TradeDesk.Step.FETCHING;
            case SELL -> TradeDesk.Step.SELLING;
            case OPEN, READ -> TradeDesk.Step.OPENING;
            case TRADE, SETTLE -> TradeDesk.Step.TRADING;
            case REROLL -> TradeDesk.Step.REROLLING;
        };
        int now = this.stage == Stage.TRADE || this.stage == Stage.SETTLE ? this.done + this.expected : this.done;
        return new TradeDesk.View(this.trade, step, now, this.wanted, Map.copyOf(this.spent), Map.copyOf(this.gained), this.targetAt, this.tries());
    }

    private int tries() {
        return this.tries + (this.reroll != null ? this.reroll.tries() : 0);
    }

    @Override
    Map<String, Integer> loot() {
        return this.trade.buy() ? this.done > 0 ? Map.of(this.trade.item(), this.done) : Map.of() : Map.copyOf(this.gained);
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    @Nullable Trip trip() {
        if (this.sale != null) {
            return this.sale.trip();
        }
        return this.stage == Stage.FETCH && this.chest != null ? this.chest.trip() : this.trip;
    }

    @Override
    @Nullable Long goal() {
        if (this.sale != null) {
            return this.sale.goal();
        }
        BlockPos p = this.stage == Stage.FETCH && this.chestAt != null ? this.chestAt.pos() : this.targetAt;
        return p == null ? null : Pos.pack(p.getX(), p.getY(), p.getZ());
    }

    @Override
    boolean planning() {
        Trip t = this.trip();
        return t != null && t.steps().isEmpty() && t.state() == Trip.State.PLANNING;
    }

    @Override
    RouteView route() {
        if (this.sale != null) {
            return this.sale.route();
        }
        return this.stage == Stage.FETCH && this.chest != null && this.chestAt != null
                ? StashJob.route(this.ai, this.chest.trip(), this.chestAt.pos()) : super.route();
    }

    // ---- the run ----

    @Override
    Tick tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return Tick.RUNNING;
        }
        running = this;
        if (this.wait > 0) {
            this.wait--;
            return Tick.RUNNING;
        }
        return switch (this.stage) {
            case PICK -> this.pick(player, level);
            case FETCH -> this.fetch();
            case SELL -> this.selling();
            case WALK -> this.walkThere(player, level);
            case OPEN -> this.open(player, level);
            case READ -> this.read(player, level);
            case TRADE -> this.trade(player);
            case SETTLE -> this.settle(player);
            case REROLL -> this.rerolling(player, level);
        };
    }

    private int left() {
        return this.wanted - this.done;
    }

    private int paid() {
        return this.spent.getOrDefault(TradePick.EMERALD, 0);
    }

    /** Where to go next: a villager, a chest with what is missing to pay, a librarian to reroll, or the end. */
    private Tick pick(LocalPlayer player, ClientLevel level) {
        Map<String, Integer> bag = Bag.counts(player.getInventory());
        if (!this.counted) {
            this.counted = true;
            if (this.trade.count() == 0) {
                int has = bag.getOrDefault(this.trade.item(), 0);
                this.wanted = has > 0 ? has : this.stocked(level, player, this.trade.item());
                if (this.wanted == 0) {
                    return Tick.failed(JelloText.t("ai.trade.noneToSell", "You have no {0} to sell", TradeWords.itemName(this.trade.item())));
                }
            }
        }
        if (this.left() <= 0) {
            return this.finish(null);
        }
        if (this.bagFull) {
            return this.finish(JelloText.t("ai.stash.bagFull", "Your bag is full"));
        }
        List<TradePick.Choice> known = TradePick.order(this.trade, TradeMemory.all(), level.dimension(), player.blockPosition(), RANGE,
                this.left(), this.paid(), System.currentTimeMillis());
        String unpaid = null;
        for (TradePick.Choice c : known) {
            if (this.skip.contains(c.villager().id()) || c.verdict() != TradePick.Verdict.OK) {
                continue;
            }
            Map<String, Integer> have = new HashMap<>(bag);
            Map<String, Integer> cost = TradePick.payment(c.offer(), c.steps());
            if (!this.noFetch) {
                cost.keySet().forEach(id -> have.merge(id, this.stocked(level, player, id), Integer::sum));
            }
            int steps = TradePick.payable(c.offer(), c.steps(), have);
            if (steps < c.steps() && this.trade.sellFirst() && this.raise(player, level, c, bag, have)) {
                return Tick.RUNNING;
            }
            if (steps == 0) {
                if (unpaid == null) {
                    Map.Entry<String, Integer> short_ = TradePick.missing(c.offer(), 1, have);
                    unpaid = this.trade.buy() ? JelloText.t("ai.trade.cantPay", "One costs {0}, and {1} is missing",
                            TradeWords.amounts(TradePick.payment(c.offer(), 1)), TradeWords.amounts(short_ == null ? Map.of() : Map.ofEntries(short_)))
                            : JelloText.t("ai.trade.tooFew", "You have {0} {1}, and villagers take {2} at a time", AiWords.num(have.getOrDefault(this.trade.item(), 0)),
                            TradeWords.itemName(this.trade.item()), TradePick.perStep(this.trade, c.offer()));
                }
                continue;
            }
            Map.Entry<String, Integer> missing = TradePick.missing(c.offer(), steps, bag);
            if (missing != null && !this.noFetch && this.fetchFrom(player, missing.getKey(), missing.getValue())) {
                return Tick.RUNNING;
            }
            this.goTo(c.villager().id(), c.villager().pos());
            return Tick.RUNNING;
        }
        if (unpaid != null) {
            return this.finish(unpaid);
        }
        Villager look = this.trade.villager() != null ? null : this.unknown(player, level);
        if (look != null) {
            this.ai.message(JelloText.t("ai.trade.looking", "Looking at what the villagers here offer"));
            this.goTo(look.getUUID(), look.blockPosition());
            return Tick.RUNNING;
        }
        if (this.trade.reroll() && this.trade.villager() == null && this.rerollEnd == null) {
            Tick tick = this.startReroll(player, level, bag);
            if (tick != null) {
                return tick;
            }
        }
        return this.finish(this.why(known));
    }

    /** Why there is nothing left to do. */
    private String why(List<TradePick.Choice> known) {
        String thing = TradeWords.thing(this.trade.item(), this.trade.enchantment(), this.trade.level());
        if (this.rerollEnd != null) {
            return this.rerollEnd;
        }
        for (TradePick.Choice c : known) {
            TradePick.Verdict v = c.verdict();
            if (v == TradePick.Verdict.OK) {
                continue; // skipped: said below
            }
            return refusal(this.trade, c);
        }
        if (this.skipped != null) {
            return this.skipped;
        }
        if (this.trade.buy()) {
            return this.trade.enchantment() != null && this.trade.item().equals(TradePick.BOOK) && !this.trade.reroll()
                    ? JelloText.t("ai.trade.noBook", "No villager here sells a {0}. Add “reroll” to let a librarian change its offers", thing)
                    : JelloText.t("ai.trade.noSeller", "No villager here sells {0}", thing);
        }
        return JelloText.t("ai.trade.noBuyer", "No villager here buys {0}", thing);
    }

    /** Why {@code c}, an offer that fits, can't be used now. */
    static String refusal(JobSpec.Trade trade, TradePick.Choice c) {
        return switch (c.verdict()) {
            case PRICE -> JelloText.t("ai.trade.tooDear", "The cheapest {0} costs {1}", TradeWords.thing(trade.item(), trade.enchantment(), trade.level()),
                    TradeWords.amounts(TradePick.payment(c.offer(), 1)));
            case STEP -> trade.buy()
                    ? JelloText.t("ai.trade.byStep", "They come {0} at a time", TradePick.perStep(trade, c.offer()))
                    : JelloText.t("ai.trade.takeStep", "Villagers take {0} at a time", TradePick.perStep(trade, c.offer()));
            default -> JelloText.t("ai.trade.outOfStock", "Out of stock: the villagers restock while they work, twice a day");
        };
    }

    /** Ends with what was traded, or why nothing was. */
    private Tick finish(@Nullable String why) {
        if (this.done <= 0) {
            this.said = why;
            return Tick.failed(why != null ? why : JelloText.t("ai.trade.noTrade", "Nothing was traded"));
        }
        String thing = TradeWords.thing(this.trade.item(), this.trade.enchantment(), this.trade.level());
        boolean all = this.done >= this.wanted;
        String n = all ? AiWords.num(this.done) : JelloText.t("ai.trade.ofAll", "{0} of {1}", AiWords.num(this.done), AiWords.num(this.wanted));
        String line = this.trade.buy() ? JelloText.t("ai.trade.bought", "Bought {0} × {1} for {2}", n, thing, TradeWords.amounts(this.spent))
                : JelloText.t("ai.trade.sold", "Sold {0} × {1} for {2}", n, thing, TradeWords.amounts(this.gained));
        if (!this.sold.isEmpty()) {
            line += " " + JelloText.t("ai.trade.afterSelling", "after selling {0}", TradeWords.amounts(this.sold));
        }
        if (this.tries > 0) {
            line += " " + JelloText.t("ai.trade.afterTries", "after {0} rerolls", this.tries);
        }
        this.said = all || why == null ? line : line + ". " + why;
        return Tick.done(this.said);
    }

    // ---- payment from chests ----

    /** How many of {@code id} known chests hold. */
    private int stocked(ClientLevel level, LocalPlayer player, String id) {
        return stocked(level, player, id, this.badChests);
    }

    static int stocked(ClientLevel level, LocalPlayer player, String id, Set<BlockPos> without) {
        int n = 0;
        for (ContainerCache.Entry e : ContainerCache.all()) {
            if (e.dimension().equals(level.dimension()) && e.pos().closerThan(player.blockPosition(), KnownStock.RANGE) && !without.contains(e.pos())) {
                for (ItemStack stack : e.items()) {
                    n += !stack.isEmpty() && Bag.id(stack).equals(id) ? stack.getCount() : 0;
                }
            }
        }
        return n;
    }

    private boolean fetchFrom(LocalPlayer player, String id, int count) {
        ContainerCache.Entry e = KnownChests.holding(player, s -> Bag.id(s).equals(id), this.badChests::contains);
        if (e == null) {
            return false;
        }
        this.chestAt = KnownChests.place(e);
        this.chest = ChestTrip.take(this.ai, this.chestAt, s -> Bag.id(s).equals(id), count);
        this.stage = Stage.FETCH;
        this.ai.message(JelloText.t("ai.trade.fetching", "Getting {0} from {1}", TradeWords.amounts(Map.of(id, count)), this.chestAt.name()));
        return true;
    }

    private Tick fetch() {
        ChestTrip trip = java.util.Objects.requireNonNull(this.chest);
        ChestTrip.State s = trip.tick();
        if (s != ChestTrip.State.DONE && s != ChestTrip.State.FAILED) {
            return Tick.RUNNING;
        }
        if (trip.full()) {
            this.noFetch = true;
        } else if (trip.moved() == 0) {
            this.badChests.add(java.util.Objects.requireNonNull(this.chestAt).pos());
        }
        this.ai.executor().input().release();
        this.chest = null;
        this.stage = Stage.PICK;
        this.wait = 4;
        return Tick.RUNNING;
    }

    // ---- payment from selling ----

    /** Gets the emeralds {@code c} is short of: the chests' first, then sells. False when that doesn't pay for more of it. */
    private boolean raise(LocalPlayer player, ClientLevel level, TradePick.Choice c, Map<String, Integer> bag, Map<String, Integer> have) {
        Map<String, Integer> spare = spare(player, this.ai.keepList(), c.offer());
        spare.keySet().removeAll(this.noSale);
        SellFirst.Plan plan = SellFirst.plan(c.offer(), c.steps(), have, spare, TradeMemory.all(), level.dimension(), player.blockPosition(), RANGE,
                System.currentTimeMillis());
        if (plan.sales().isEmpty()) {
            return false;
        }
        int short_ = TradePick.payment(c.offer(), plan.steps()).getOrDefault(TradePick.EMERALD, 0) - bag.getOrDefault(TradePick.EMERALD, 0);
        if (!this.noFetch && this.stocked(level, player, TradePick.EMERALD) > 0 && this.fetchFrom(player, TradePick.EMERALD, short_)) {
            return true;
        }
        SellFirst.Sale first = plan.sales().getFirst();
        this.sale = new TradeJob(this.ai, first.spec());
        this.stage = Stage.SELL;
        this.ai.message(JelloText.t("ai.trade.sellingFirst", "Short of emeralds: selling {0} first", TradeWords.amounts(Map.of(first.item(), first.count()))));
        return true;
    }

    /** What the player's bag can spare to pay for {@code offer}. */
    static Map<String, Integer> spare(LocalPlayer player, Map<String, Integer> keep, TradeMemory.Offer offer) {
        return SellFirst.spare(player.getInventory().getNonEquipmentItems(), keep.keySet(), TradePick.payment(offer, 1).keySet());
    }

    private Tick selling() {
        TradeJob sale = java.util.Objects.requireNonNull(this.sale);
        Tick tick = sale.tick();
        running = this;
        if (tick.kind() != Kind.DONE && tick.kind() != Kind.FAILED) {
            return tick;
        }
        if (sale.done > 0) {
            this.sold.merge(sale.trade.item(), sale.done, Integer::sum);
        } else {
            this.noSale.add(sale.trade.item());
        }
        sale.end();
        this.sale = null;
        this.stage = Stage.PICK;
        this.wait = 4;
        return Tick.RUNNING;
    }

    // ---- to the villager ----

    private void goTo(UUID id, BlockPos at) {
        if (!id.equals(this.target)) {
            this.walks = 0;
        }
        this.target = id;
        this.targetAt = at;
        this.gone = 0;
        this.opened = 0;
        this.stage = Stage.WALK;
    }

    /** The nearest loaded villager with the right job that isn't known, or has learned more since. */
    private @Nullable Villager unknown(LocalPlayer player, ClientLevel level) {
        List<String> professions = TradeWords.professions(this.trade.buy(), this.trade.item());
        Villager best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Villager v) || v.isBaby() || !v.isAlive() || this.skip.contains(v.getUUID())) {
                continue;
            }
            String profession = TradeMemory.profession(v);
            if (professions.isEmpty() ? profession.matches("minecraft:(none|nitwit)") : !professions.contains(profession)) {
                continue;
            }
            TradeMemory.Seen seen = TradeMemory.get(v.getUUID());
            if (seen != null && seen.profession().equals(profession) && seen.level() >= v.getVillagerData().level()) {
                continue;
            }
            if (v.isSleeping()) {
                this.skipped = asleep();
                continue;
            }
            double d = v.distanceToSqr(player);
            if (d < bestD) {
                bestD = d;
                best = v;
            }
        }
        return best;
    }

    private static String asleep() {
        return JelloText.t("ai.trade.asleep", "The villager is asleep: try again in the morning");
    }

    private Tick skip(String why) {
        if (this.target != null) {
            this.skip.add(this.target);
        }
        this.skipped = why;
        this.stopTrip();
        this.stage = Stage.PICK;
        return Tick.RUNNING;
    }

    private void stopTrip() {
        if (this.trip != null) {
            this.trip.stop();
            this.trip = null;
        }
        this.tripTo = null;
    }

    private @Nullable Villager villager(ClientLevel level) {
        return this.target != null && level.getEntity(this.target) instanceof Villager v && v.isAlive() ? v : null;
    }

    private Tick walkThere(LocalPlayer player, ClientLevel level) {
        Villager v = this.villager(level);
        BlockPos at = v != null ? v.blockPosition() : java.util.Objects.requireNonNull(this.targetAt);
        if (v == null && player.blockPosition().closerThan(at, 8)) {
            this.stopTrip();
            this.ai.executor().stop();
            return ++this.gone > GONE_TICKS ? this.skip(JelloText.t("ai.trade.gone", "The villager isn't there any more")) : Tick.RUNNING;
        }
        if (v != null) {
            this.targetAt = at;
            if (v.isSleeping()) {
                return this.skip(asleep());
            }
            if (WorldActions.canReach(player, v, REACH) && sees(player, v)) {
                this.arrived();
                return Tick.RUNNING;
            }
        }
        Tick walk = this.walkTo(at, near(at));
        if (walk != null) {
            return walk;
        }
        if (v != null && WorldActions.canReach(player, v, REACH)) {
            this.arrived(); // behind a trapdoor or a half slab: as close as it gets
            return Tick.RUNNING;
        }
        this.stopTrip();
        return ++this.walks > MOST_WALKS ? this.skip(cantReach()) : Tick.RUNNING;
    }

    private static String cantReach() {
        return JelloText.t("ai.trade.cantReach", "Can't get to the villager");
    }

    private void arrived() {
        this.stopTrip();
        this.looker.reset();
        this.stage = Stage.OPEN;
    }

    private static Goal near(BlockPos at) {
        return Goals.reach(at.getX(), at.getY(), at.getZ(), 2.8);
    }

    /** Walks to {@code goal}, planning again when {@code at} moved; null once it is there (or gave up the trip). */
    private @Nullable Tick walkTo(BlockPos at, Goal goal) {
        if (this.trip == null || this.tripTo == null || !this.tripTo.closerThan(at, 2.5)) {
            this.stopTrip();
            this.tripTo = at;
            this.trip = new Trip(this.ai, (radius, column) -> goal, false, false, true, false).quiet().noBreaking();
        }
        Tick walk = this.walk();
        return walk != null && walk.kind() == Kind.STUCK ? null : walk;
    }

    private static boolean sees(LocalPlayer player, Villager v) {
        for (Vec3 to : List.of(v.getEyePosition(), v.getBoundingBox().getCenter())) {
            if (player.level().clip(new ClipContext(player.getEyePosition(), to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
                    .getType() == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    // ---- its trades ----

    private Tick open(LocalPlayer player, ClientLevel level) {
        Villager v = this.villager(level);
        if (v == null || !WorldActions.canReach(player, v, REACH + 0.5)) {
            this.stage = Stage.WALK;
            return Tick.RUNNING;
        }
        if (v.isSleeping()) {
            return this.skip(asleep());
        }
        if (AiMenu.playersOwn(player)) {
            return Tick.RUNNING; // the player has something open: it waits
        }
        if (!this.looker.at(player, v.getEyePosition())) {
            return Tick.RUNNING;
        }
        if (this.opened == 0 && this.opens.merge(v.getUUID(), 1, Integer::sum) > MOST_OPENS) {
            return this.skip(JelloText.t("ai.trade.noDeal", "The villager didn't trade"));
        }
        click(player, v);
        this.stage = Stage.READ;
        this.opened++;
        this.gone = 0;
        return Tick.RUNNING;
    }

    private static void click(LocalPlayer player, Villager v) {
        // A name tag, a lead or a spawn egg would be used on the villager instead.
        for (int i = 0; i < WorldActions.hotbarSize() && usedOnMobs(player.getMainHandItem()); i++) {
            if (!usedOnMobs(player.getInventory().getItem(i))) {
                WorldActions.holdSlot(player, i);
            }
        }
        AiMenu.expect(true);
        WorldActions.interact(player, v);
    }

    private static boolean usedOnMobs(ItemStack stack) {
        return stack.is(Items.NAME_TAG) || stack.is(Items.LEAD) || stack.getItem() instanceof SpawnEggItem;
    }

    private Tick read(LocalPlayer player, ClientLevel level) {
        this.ai.executor().input().release();
        AbstractContainerMenu menu = AiMenu.opened(player);
        if (menu instanceof MerchantMenu merchant && !merchant.getOffers().isEmpty()) {
            return this.look(player, level, merchant);
        }
        if (menu != null && !(menu instanceof MerchantMenu)) {
            this.close(player);
            return this.skip(JelloText.t("ai.trade.noDeal", "The villager didn't trade"));
        }
        if (++this.gone > OPEN_TICKS) {
            this.close(player);
            if (this.opened >= 3) {
                return this.skip(JelloText.t("ai.trade.busy", "The villager didn't open its trades (someone else may be trading with it)"));
            }
            this.gone = 0;
            this.stage = Stage.WALK;
        }
        return Tick.RUNNING;
    }

    /** Its offers are here: trades when it is the best there is and the bag can pay, else goes by what is known now. */
    private Tick look(LocalPlayer player, ClientLevel level, MerchantMenu menu) {
        Villager v = this.villager(level);
        if (v == null) {
            this.close(player);
            this.stage = Stage.PICK;
            return Tick.RUNNING;
        }
        TradeMemory.note(v, menu.getTraderLevel(), menu.getOffers());
        for (TradePick.Choice c : TradePick.order(this.trade, TradeMemory.all(), level.dimension(), player.blockPosition(), RANGE,
                this.left(), this.paid(), System.currentTimeMillis())) {
            if (c.verdict() != TradePick.Verdict.OK || this.skip.contains(c.villager().id())) {
                continue;
            }
            Map<String, Integer> bag = Bag.counts(player.getInventory());
            boolean enough = TradePick.payable(c.offer(), 1, bag) > 0
                    && (this.noFetch || TradePick.missing(c.offer(), c.steps(), bag) == null || !this.moreInChests(level, player, c, bag));
            if (c.villager().id().equals(v.getUUID()) && enough) {
                this.before = bag;
                this.wantedBefore = this.count(player.getInventory());
                this.expected = 0;
                this.expectedSpent = 0;
                this.costs.clear();
                this.selected = false;
                this.gone = 0;
                this.stage = Stage.TRADE;
                return Tick.RUNNING;
            }
            break;
        }
        this.close(player);
        this.stage = Stage.PICK;
        this.wait = 4;
        return Tick.RUNNING;
    }

    /** Chests hold more of what the bag is short of for {@code c}. */
    private boolean moreInChests(ClientLevel level, LocalPlayer player, TradePick.Choice c, Map<String, Integer> bag) {
        Map.Entry<String, Integer> missing = TradePick.missing(c.offer(), c.steps(), bag);
        return missing != null && this.stocked(level, player, missing.getKey()) > 0;
    }

    /** What the job counts: matching items bought, or the item sold. */
    private int count(Inventory inventory) {
        int n = 0;
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && (this.trade.buy() ? TradePick.wanted(this.trade, stack) : Bag.id(stack).equals(this.trade.item()))) {
                n += stack.getCount();
            }
        }
        return n;
    }

    /** One whole trade: choose the offer, then take the result into the bag. The offers are read again for every one. */
    private Tick trade(LocalPlayer player) {
        if (!(AiMenu.opened(player) instanceof MerchantMenu menu)) {
            return this.leave(player); // closed by the player or the server: counts what came
        }
        TradePick.Choice best = this.best(player, menu);
        if (best == null) {
            return this.leave(player);
        }
        MerchantOffer offer = menu.getOffers().get(best.index());
        if (!this.selected) {
            menu.setSelectionHint(best.index());
            menu.tryMoveItems(best.index());
            player.connection.send(new ServerboundSelectTradePacket(best.index()));
            this.selected = true;
            this.gone = 0;
            this.wait = PACE;
            return Tick.RUNNING;
        }
        ItemStack result = menu.getSlot(2).getItem();
        if (!menu.getCarried().isEmpty()) {
            return this.leave(player);
        }
        boolean pays = offer.satisfiedBy(menu.getSlot(0).getItem(), menu.getSlot(1).getItem());
        if (!pays || !ItemStack.isSameItemSameComponents(result, offer.getResult()) || result.getCount() != offer.getResult().getCount()) {
            return ++this.gone > STEP_TICKS ? this.leave(player) : Tick.RUNNING;
        }
        int to = room(menu, result, offer);
        if (to < 0) {
            this.bagFull = true;
            return this.leave(player);
        }
        ItemModuleUtil.click(menu.containerId, 2, 0, ContainerInput.PICKUP);
        ItemModuleUtil.click(menu.containerId, to, 0, ContainerInput.PICKUP);
        this.expected += TradePick.perStep(this.trade, best.offer());
        this.expectedSpent += this.trade.buy() ? TradePick.emeralds(this.trade, best.offer()) : 0;
        this.costs.addAll(TradePick.payment(best.offer(), 1).keySet());
        this.selected = false;
        this.wait = PACE;
        return Tick.RUNNING;
    }

    /** The best offer of the open screen that is still inside the count, the price and the bag; null for none. */
    private TradePick.@Nullable Choice best(LocalPlayer player, MerchantMenu menu) {
        Map<String, Integer> bag = Bag.counts(player.getInventory());
        for (int i = 0; i < 2; i++) { // what lies in the payment slots is the player's too
            ItemStack stack = menu.getSlot(i).getItem();
            if (!stack.isEmpty()) {
                bag.merge(Bag.id(stack), stack.getCount(), Integer::sum);
            }
        }
        TradeMemory.Seen now = new TradeMemory.Seen(java.util.Objects.requireNonNull(this.target), "", 0, player.blockPosition(),
                player.level().dimension(), System.currentTimeMillis(), TradeMemory.offers(menu.getOffers()));
        for (TradePick.Choice c : TradePick.order(this.trade, List.of(now), player.level().dimension(), player.blockPosition(), RANGE,
                this.left() - this.expected, this.paid() + this.expectedSpent, now.seenAt())) {
            if (c.verdict() == TradePick.Verdict.OK && TradePick.payable(c.offer(), 1, bag) > 0) {
                return c;
            }
        }
        return null;
    }

    /**
     * The slot the result goes to: a stack it fits on, else a free one. A free slot has to stay for each payment that is
     * left over, or the game throws it on the ground when the screen closes. -1 when the bag is too full.
     */
    private static int room(MerchantMenu menu, ItemStack result, MerchantOffer offer) {
        int free = 0;
        int empty = -1;
        int merge = -1;
        for (int i = 3; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            ItemStack has = slot.getItem();
            if (has.isEmpty()) {
                free++;
                empty = empty < 0 ? i : empty;
            } else if (merge < 0 && ItemStack.isSameItemSameComponents(has, result) && has.getCount() + result.getCount() <= has.getMaxStackSize()) {
                merge = i;
            }
        }
        int over = 0;
        over += menu.getSlot(0).getItem().getCount() > offer.getCostA().getCount() ? 1 : 0;
        over += menu.getSlot(1).getItem().getCount() > offer.getCostB().getCount() ? 1 : 0;
        if (merge >= 0) {
            return free >= over ? merge : -1;
        }
        return free > over ? empty : -1;
    }

    /** Closes the screen and waits for the server's word on the bag. */
    private Tick leave(LocalPlayer player) {
        ClientLevel level = Minecraft.getInstance().level;
        Villager v = level == null ? null : this.villager(level);
        if (v != null && AiMenu.opened(player) instanceof MerchantMenu menu && !menu.getOffers().isEmpty()) {
            TradeMemory.note(v, menu.getTraderLevel(), menu.getOffers());
        }
        this.close(player);
        this.stage = Stage.SETTLE;
        PlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
        this.wait = Math.min(60, 10 + (info == null ? 0 : info.getLatency() / 50));
        return Tick.RUNNING;
    }

    /** Counts what the visit really brought. */
    private Tick settle(LocalPlayer player) {
        Map<String, Integer> was = this.before == null ? Map.of() : this.before;
        Map<String, Integer> now = Bag.counts(player.getInventory());
        int change = this.count(player.getInventory()) - this.wantedBefore;
        int came = Math.max(0, this.trade.buy() ? change : -change);
        this.done += came;
        if (came > 0) {
            for (String id : this.trade.buy() ? this.costs : Set.of(TradePick.EMERALD)) {
                int diff = now.getOrDefault(id, 0) - was.getOrDefault(id, 0);
                if (diff != 0) {
                    (this.trade.buy() ? this.spent : this.gained).merge(id, Math.abs(diff), Integer::sum);
                }
            }
            this.opens.remove(this.target);
            this.noFetch = false;
            this.tradedNothing = 0;
        } else if (this.expected > 0 && ++this.tradedNothing >= 2) {
            this.tradedNothing = 0;
            this.before = null;
            return this.skip(JelloText.t("ai.trade.noDeal", "The villager didn't trade"));
        }
        this.before = null;
        this.expected = 0;
        this.expectedSpent = 0;
        this.stage = Stage.PICK;
        return Tick.RUNNING;
    }

    private void close(LocalPlayer player) {
        boolean ours = AiMenu.opened(player) != null; // before the next line, or a menu that has just opened isn't the job's
        AiMenu.expect(false);
        if (ours) {
            player.closeContainer();
        }
    }

    // ---- rerolling a librarian ----

    /** Picks a librarian to reroll; null when there is none left. */
    private @Nullable Tick startReroll(LocalPlayer player, ClientLevel level, Map<String, Integer> bag) {
        Villager best = null;
        BlockPos lectern = null;
        boolean traded = false;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Villager v) || v.isBaby() || !v.isAlive() || !LibrarianReroll.isLibrarian(v) || this.noReroll.contains(v.getUUID())) {
                continue;
            }
            if (v.getVillagerData().level() > 1) {
                traded = true; // only trading raises it: its offers are fixed
                continue;
            }
            BlockPos at = v.isSleeping() ? null : LibrarianReroll.lecternOf(level, v, 3);
            if (at != null && (best == null || v.distanceToSqr(player) < best.distanceToSqr(player))) {
                best = v;
                lectern = at;
            }
        }
        if (best == null) {
            this.rerollEnd = traded || !this.noReroll.isEmpty()
                    ? JelloText.t("ai.trade.rerollFixed", "The librarians here have been traded with, so their offers are fixed")
                    : JelloText.t("ai.trade.noLibrarian", "No librarian with its own lectern here to reroll");
            return null;
        }
        if (bag.getOrDefault("minecraft:lectern", 0) == 0) {
            if (this.stocked(level, player, "minecraft:lectern") > 0 && this.fetchFrom(player, "minecraft:lectern", 1)) {
                return Tick.RUNNING;
            }
            this.rerollEnd = JelloText.t("ai.trade.needsLectern", "Rerolling needs a spare lectern in your bag");
            return null;
        }
        this.target = best.getUUID();
        this.targetAt = best.blockPosition();
        this.walks = 0;
        this.reroll = new LibrarianReroll(best, lectern, offer -> {
            TradeMemory.Offer o = TradeMemory.offers(List.of(offer)).getFirst();
            return TradePick.fits(this.trade, o) && TradePick.verdict(this.trade, o, this.left(), this.paid(), false) == TradePick.Verdict.OK
                    ? this.trade.label() : null;
        }, 32, REROLLS - this.tries, true);
        this.stage = Stage.REROLL;
        this.ai.message(JelloText.t("ai.trade.rerolling", "Rerolling a librarian for {0}", this.trade.label()));
        return Tick.RUNNING;
    }

    private Tick rerolling(LocalPlayer player, ClientLevel level) {
        LibrarianReroll run = java.util.Objects.requireNonNull(this.reroll);
        Villager v = run.villager();
        BlockPos lectern = run.lectern();
        if (AiMenu.opened(player) == null && AiMenu.playersOwn(player)) { // opened() first: it is what makes a menu the job's
            return Tick.RUNNING;
        }
        // The broken lectern lies where it stood: it goes back into the bag, or the spare ones run out one by one.
        if (run.placing()) {
            ItemEntity dropped = null;
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(lectern).inflate(6.0),
                    e -> LibrarianReroll.isLectern(e.getItem()))) {
                if (dropped == null || e.distanceToSqr(player) < dropped.distanceToSqr(player)) {
                    dropped = e;
                }
            }
            if (dropped != null && this.walks <= MOST_WALKS) {
                this.pickingUp = true;
                BlockPos at = dropped.blockPosition();
                Tick walk = this.walkTo(at, Goals.near(at.getX(), at.getY(), at.getZ(), 0));
                if (walk == null) {
                    this.stopTrip();
                    this.walks++;
                    this.wait = 10;
                }
                return walk == null ? Tick.RUNNING : walk;
            }
        }
        if (this.pickingUp) {
            this.pickingUp = false;
            this.stopTrip();
        }
        // It breaks the lectern only from where it can also put it back: that click is on the block under or beside it,
        // which is further away than the lectern itself.
        boolean opening = run.opening() || run.reading();
        boolean far = opening ? !WorldActions.canReach(player, v, REACH)
                : player.getEyePosition().distanceTo(Vec3.atCenterOf(lectern)) > LECTERN_REACH + 0.5
                || run.placing() && player.getBoundingBox().inflate(0.05).intersects(new net.minecraft.world.phys.AABB(lectern)); // it is in the way itself
        if (far && !v.isRemoved()) {
            this.targetAt = v.blockPosition();
            Tick walk = opening ? this.walkTo(v.blockPosition(), near(v.blockPosition()))
                    : this.walkTo(lectern, beside(lectern));
            if (walk != null) {
                return walk;
            }
            this.stopTrip();
            if (++this.walks > MOST_WALKS) {
                return this.endReroll(player, cantReach());
            }
            return Tick.RUNNING;
        }
        this.stopTrip();
        if (!run.placing()) {
            this.walks = 0;
        }
        switch (run.tick(player, level, new JobHands())) {
            case RUNNING -> {
            }
            case FOUND -> {
                this.tries += run.tries();
                this.reroll = null;
                this.opened = 1;
                if (AiMenu.opened(player) instanceof MerchantMenu menu) {
                    return this.look(player, level, menu);
                }
                this.stage = Stage.PICK;
            }
            case NO_LUCK -> {
                if (AiMenu.opened(player) instanceof MerchantMenu menu) {
                    TradeMemory.note(v, menu.getTraderLevel(), menu.getOffers());
                }
                this.rerollEnd = JelloText.t("ai.trade.noLuck", "No luck after {0} rerolls", this.tries + run.tries());
                return this.endReroll(player, null);
            }
            case FIXED, LOST, NO_TAKE, KEEPS_JOB -> {
                return this.endReroll(player, null); // the next librarian, if there is one
            }
            case BLOCKED -> {
                this.rerollEnd = JelloText.t("ai.trade.lecternBlocked", "Couldn't put the lectern back: something is in its place");
                return this.endReroll(player, null);
            }
            case NO_LECTERN -> {
                this.rerollEnd = JelloText.t("ai.trade.lecternLost", "The lectern is broken and there is none in your bag to put back");
                return this.endReroll(player, null);
            }
        }
        return Tick.RUNNING;
    }

    /** Through with this librarian. */
    private Tick endReroll(LocalPlayer player, @Nullable String why) {
        LibrarianReroll run = this.reroll;
        if (run != null) {
            this.tries += run.tries();
            this.noReroll.add(run.villager().getUUID());
            run.stop(player, Minecraft.getInstance().level);
            if (!run.putBackNow(player, java.util.Objects.requireNonNull(Minecraft.getInstance().level)) && this.rerollEnd == null) {
                this.rerollEnd = lecternOut(run);
            }
        }
        this.reroll = null;
        this.close(player);
        this.stopTrip();
        this.skipped = why != null ? why : this.skipped;
        this.stage = Stage.PICK;
        return Tick.RUNNING;
    }

    private static String lecternOut(LibrarianReroll run) {
        return JelloText.t("ai.trade.lecternOut", "The librarian's lectern isn't back in its place at {0}", run.lectern().toShortString());
    }

    /** Turns with Jello AI's own turning and reads the menu the job opened. */
    private final class JobHands implements LibrarianReroll.Hands {
        @Override
        public boolean aim(Vec3 target) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (TradeJob.this.aimed == null || TradeJob.this.aimed.distanceTo(target) > 0.5) {
                TradeJob.this.looker.reset();
                TradeJob.this.aimed = target;
            }
            return player != null && TradeJob.this.looker.at(player, target);
        }

        @Override
        public void act(Runnable click) {
            click.run();
        }

        @Override
        public void open(LocalPlayer player, Villager villager) {
            click(player, villager);
            TradeJob.this.aimed = null;
        }

        @Override
        public LibrarianReroll.@Nullable Trades trades() {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null && AiMenu.opened(player) instanceof MerchantMenu menu && !menu.getOffers().isEmpty()
                    ? new LibrarianReroll.Trades(menu.getTraderXp(), menu.getOffers(), menu.containerId) : null;
        }

        @Override
        public void tried(int tries, MerchantOffers offers) {
            TradeJob.this.ai.message(JelloText.t("ai.trade.tried", "Reroll {0}: not the right book yet", TradeJob.this.tries + tries));
        }
    }

    /** Near enough to break and place at {@code at}, and a block away from it, so that the player is never in its place. */
    private static Goal beside(BlockPos at) {
        Goal reach = Goals.reach(at.getX(), at.getY(), at.getZ(), LECTERN_REACH);
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return Math.max(Math.abs(x - at.getX()), Math.abs(z - at.getZ())) >= 2 && reach.isAt(x, y, z);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return reach.heuristic(x, y, z);
            }

            @Override
            public long anchor() {
                return reach.anchor();
            }
        };
    }

    // ---- pauses and the end ----

    @Override
    void pause() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (this.sale != null) {
            this.sale.pause();
        } else if (player != null) {
            if (this.stage == Stage.TRADE) {
                this.leave(player);
            } else if (this.stage == Stage.READ) {
                this.stage = Stage.WALK;
            }
            if (this.reroll != null) {
                this.reroll.stop(player, Minecraft.getInstance().level);
            }
            this.close(player);
        }
        super.pause();
    }

    @Override
    void end() {
        if (running == this) {
            running = null;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = Minecraft.getInstance().level;
        if (this.sale != null) {
            this.sale.end();
            this.sale = null;
        }
        if (this.chest != null) {
            this.chest.stop();
        }
        if (player != null) {
            this.close(player);
            if (this.reroll != null && level != null) {
                this.reroll.stop(player, level);
                if (!this.reroll.putBackNow(player, level)) {
                    WorldActions.chat("Jello AI", lecternOut(this.reroll));
                }
            }
        }
        super.end();
        this.ai.executor().input().release();
    }
}
