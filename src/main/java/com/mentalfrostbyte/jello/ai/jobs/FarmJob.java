package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.InvOps;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.farm.FarmBag;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Farming ({@link JobSpec.Farm}, CR-B5-AI-FARM): scans the box for crops that are fully grown ({@link FarmCrops}),
 * walks within reach, harvests them with the crosshair on the crop, replants the same crop from the inventory and
 * picks up the drops. Walks are walk-only (nothing broken or placed on the way) and never drop onto farmland, so
 * nothing is trampled; a crop is only broken while the crosshair is on it and it is still grown. When the inventory
 * fills, the harvest goes into a chest ({@link ChestTrip}) or the job ends. Once round, or keep farming: wait for
 * regrowth and look again. Jello Legit: only crops the player has seen, human-speed turns, hotbar items only.
 */
final class FarmJob extends WalkJobs.TripJob {
    /** Widest box across (a radius of 64). */
    static final int MAX_ACROSS = 129;
    /** Tallest box. */
    static final int MAX_HEIGHT = 32;
    /** Blocks looked at per tick while scanning the box. */
    private static final int SCAN_PER_TICK = 16_384;
    /** Keep farming: ticks between looks at a farm with nothing to do. */
    private static final int WAIT_TICKS = 100;
    /** Where to stand for a crop: eyes within this of it. */
    private static final double STAND = 3.0;
    /**
     * The farthest a work trip's goal widens to (eyes to the block's centre): inside the 4.5 survival reach, so a crop
     * it can't get this close to goes to the stuck choice instead of being walked to and never reached.
     */
    private static final double REACH = 4.0;
    /** Ticks to get the crosshair on a target before trying something else. */
    private static final int AIM_TICKS = 60;
    /** Ticks a break or a click may take before giving up on it. */
    private static final int ACT_TICKS = 100;
    /** Drops this near the player are picked up before the next crop. */
    private static final double NEAR_DROPS = 4.0;
    /** Drops younger than this, still in the air, are waited for before the round ends. */
    private static final int SETTLE_TICKS = 30;
    /** A crop across a water channel counts as this much further: first what grows on this side. */
    private static final double ACROSS = 16;
    /** Closer than this a crop across a channel is cut from this side. */
    private static final double OVER_WATER = 2.5;
    /** Spots to try a target from when something hides it, before it is left. */
    private static final int SIGHT_TRIES = 4;
    /** How high on a crop to aim when one in front hid its middle: the eyes see over a crop of the same height. */
    private static final double OVER = 0.95;
    /** A chest trip that would leave fewer free slots than this puts the spare seeds away too. */
    private static final int ROOM = 3;

    private enum Step {
        SCAN, NEXT, GO, ACT, PICKUP, STORE, TAKE, WAIT
    }

    private enum Kind {
        HARVEST, REPLANT, BONE_MEAL
    }

    /** One thing to do with the hands: on {@code block}, with {@code item} held (null: any). */
    private record Work(Kind kind, BlockPos block, @Nullable Direction face, @Nullable Item item,
                        FarmCrops.@Nullable Harvest harvest, FarmCrops.@Nullable Replant replant, JobSpec.@Nullable Crop crop) {
    }

    private final JobSpec.Farm farm;
    private final Set<JobSpec.Crop> wanted;
    private final int x0;
    private final int y0;
    private final int z0;
    private final int x1;
    private final int y1;
    private final int z1;
    private final Random random = new Random();
    private final Turner turner;
    private final Intent still = new Intent();

    /** Farmland in the box: never dropped onto. */
    private final LongOpenHashSet soft = new LongOpenHashSet();
    private final List<FarmCrops.Harvest> ripe = new ArrayList<>();
    private final List<BlockPos> growing = new ArrayList<>();
    private final List<BlockPos> chests = new ArrayList<>();
    /** Harvested and not planted back yet, by the crop's block. */
    private final Map<BlockPos, FarmCrops.Replant> replants = new LinkedHashMap<>();
    /** Targets given up on since the last look (can't reach, something in the way): tried again on the next. */
    private final Set<BlockPos> skipped = new HashSet<>();
    /** Targets the crosshair never got on (out of sight, behind something): not tried again this job. */
    private final Set<BlockPos> unseen = new HashSet<>();
    /**
     * Where the player stood when something hid a target, and whether that was solid: it is tried from elsewhere, over the
     * top of what is in front.
     */
    private final Map<BlockPos, Map<Long, Boolean>> blind = new HashMap<>();
    /** What hid the work last was a plant, not something solid. */
    private boolean behindPlant;
    /** Spots cut and not planted back although there were seeds: the summary counts them. */
    private final Set<BlockPos> leftBare = new HashSet<>();
    /** Where this job harvested: once round, bone meal doesn't grow those again. */
    private final Set<BlockPos> harvestedAt = new HashSet<>();
    private final Set<Integer> skippedDrops = new HashSet<>();
    private final Map<String, Integer> loot = new LinkedHashMap<>();
    /** Crops harvested, by crop (the status' counts). */
    private final Map<JobSpec.Crop, Integer> byCrop = new EnumMap<>(JobSpec.Crop.class);
    /** Grown crops found by the looks of this round. */
    private final Set<BlockPos> roundRipe = new HashSet<>();
    /** 1-based; keep farming starts another after each wait that ends with something grown. */
    private int round = 1;
    /** From the last look: about how many ticks until the next crop is grown, -1 when none is growing. */
    private double waitTicks = -1;
    private JobSpec.@Nullable Crop waitCrop;
    /** The look under way: the soonest crop to grow so far. */
    private double scanWait;
    private JobSpec.@Nullable Crop scanWaitCrop;
    /** The chest the harvest is going to, while storing. */
    private @Nullable BlockPos storeChest;
    /** Crops and spots given up on this round: out of reach, or the crosshair couldn't get on them. */
    private final Set<BlockPos> roundSkipped = new HashSet<>();
    /** The crop it has no seeds for, while it asks (NO_SEEDS) and while it fetches them; else null. */
    private JobSpec.@Nullable Crop seedsOut;
    /** Crops the player chose to leave bare (Leave bare). */
    private final Set<JobSpec.Crop> bare = EnumSet.noneOf(JobSpec.Crop.class);
    /** Crops whose seeds it went to the chest for and found none: not offered again. */
    private final Set<JobSpec.Crop> chestTried = EnumSet.noneOf(JobSpec.Crop.class);
    /** "Skip them": for the rest of this round, crops it can't reach are skipped without asking. */
    private boolean skipUnreachable;
    /** Fetching seeds from the chest. */
    private @Nullable ChestTrip take;
    /** Keep farming with a chosen chest: this round's harvest has gone in (or there was none to put in). */
    private boolean storedThisRound;
    /** The store under way is the round's end one, not a full bag's: an empty or full chest doesn't end the job. */
    private boolean storeAtRoundEnd;
    /** A chest trip this round put nothing in: what to say when the bag is full again, no more trips. */
    private @Nullable String storeOver;

    private Step step = Step.SCAN;
    private int scanX;
    private int scanZ;
    private @Nullable Work work;
    private @Nullable ItemEntity drop;
    private @Nullable ChestTrip store;
    private int aiming;
    private int acting;
    private boolean breaking;
    private boolean clicked;
    private int waited;
    private int harvested;
    private int replanted;
    private boolean scannedOnce;
    /** The farm was looked at again since the last thing done: nothing found then ends the round. */
    private boolean lookedSinceWork;
    /** Keep farming: waiting for regrowth, looks between waits included, until there is something to do. */
    private boolean waitingRound;
    /** An item swap into the hotbar this job started is under way. */
    private boolean swapping;

    FarmJob(JelloAiEngine ai, JobSpec.Farm farm) {
        super(ai, farm);
        this.farm = farm;
        this.wanted = farm.crops().isEmpty() ? Set.of() : Set.copyOf(farm.crops());
        this.x0 = Math.min(farm.corner1().getX(), farm.corner2().getX());
        this.y0 = Math.min(farm.corner1().getY(), farm.corner2().getY());
        this.z0 = Math.min(farm.corner1().getZ(), farm.corner2().getZ());
        this.x1 = Math.max(farm.corner1().getX(), farm.corner2().getX());
        this.y1 = Math.max(farm.corner1().getY(), farm.corner2().getY());
        this.z1 = Math.max(farm.corner1().getZ(), farm.corner2().getZ());
        this.turner = new Turner(ai.legit() ? Turner.Mode.HUMAN : ai.turning(), this.random);
        this.startScan();
    }

    // ---- tick ----

    @Override
    Tick tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null || mc.gameMode == null) {
            return Tick.RUNNING;
        }
        InvOps inv = this.ai.executor().inventory();
        if (this.swapping) {
            if (inv.busy()) {
                this.ai.executor().input().release();
                inv.tick();
                return Tick.RUNNING;
            }
            this.swapping = false;
        }
        return switch (this.step) {
            case SCAN -> this.scan(level);
            case NEXT -> this.next(player, level);
            case GO -> this.go();
            case ACT -> this.act(mc, player, level);
            case PICKUP -> this.pickup();
            case STORE -> this.storing();
            case TAKE -> this.taking();
            case WAIT -> this.waiting();
        };
    }

    // ---- scanning ----

    /**
     * Looks at the farm again, and tries again what was given up on. Only work done leads to another look, so a target
     * that keeps failing is tried once per look, not forever.
     */
    private void startScan() {
        this.scanX = this.x0;
        this.scanZ = this.z0;
        this.soft.clear();
        this.ripe.clear();
        this.growing.clear();
        this.chests.clear();
        this.skipped.clear();
        this.skippedDrops.clear();
        this.scanWait = Double.MAX_VALUE;
        this.scanWaitCrop = null;
        this.step = Step.SCAN;
    }

    /** Looks at the box a slice at a time: farmland, grown crops, growing ones, chests. Legit: seen crops and chests only. */
    private Tick scan(ClientLevel level) {
        SeenMap seen = this.ai.seenOrNull();
        int height = this.y1 - this.y0 + 1;
        int budget = Math.max(1, SCAN_PER_TICK / height);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (budget-- > 0 && this.scanX <= this.x1) {
            for (int y = this.y0; y <= this.y1; y++) {
                p.set(this.scanX, y, this.scanZ);
                BlockState state = level.getBlockState(p);
                if (state.isAir()) {
                    continue;
                }
                if (FarmCrops.soft(state)) {
                    // Seen or not: it is only ever kept off, never acted on.
                    this.soft.add(Pos.pack(this.scanX, y, this.scanZ));
                } else if (seen != null && !seen.seen(this.scanX, y, this.scanZ)) {
                    continue;
                } else if (FarmCrops.chest(state)) {
                    this.chests.add(p.immutable());
                } else if (FarmCrops.crop(state) != null || FarmCrops.growing(state, this.wanted)) {
                    BlockPos at = p.immutable();
                    FarmCrops.Harvest h = FarmCrops.harvest(level::getBlockState, at, this.wanted);
                    if (h != null) {
                        this.ripe.add(h);
                    } else {
                        if (this.farm.boneMeal() && FarmCrops.growing(state, this.wanted)) {
                            this.growing.add(at);
                        }
                        JobSpec.Crop plant = FarmCrops.plantOf(state);
                        if (plant != null && this.farm.farms(plant)) {
                            double t = FarmCrops.ticksToGrown(level::getBlockState, at);
                            if (t > 0 && t < this.scanWait) {
                                this.scanWait = t;
                                this.scanWaitCrop = plant;
                            }
                        }
                    }
                }
            }
            if (++this.scanZ > this.z1) {
                this.scanZ = this.z0;
                this.scanX++;
            }
        }
        if (this.scanX > this.x1) {
            this.scannedOnce = true;
            this.waitTicks = this.scanWait == Double.MAX_VALUE ? -1 : this.scanWait;
            this.waitCrop = this.scanWaitCrop;
            if (this.waitingRound && !this.ripe.isEmpty()) {
                // Grown back after a wait: a new round.
                this.round++;
                this.roundRipe.clear();
                this.roundSkipped.clear();
                this.skipUnreachable = false;
                this.storedThisRound = false;
                this.storeOver = null;
                this.waitingRound = false;
            }
            for (FarmCrops.Harvest h : this.ripe) {
                this.roundRipe.add(h.pos());
            }
            this.step = Step.NEXT;
        }
        return Tick.RUNNING;
    }

    // ---- choosing ----

    /**
     * Picks what to do next: plant back what was harvested, pick up drops close by, the nearest grown crop, drops
     * anywhere in the farm, bone meal; with nothing left, look again, then wait (keep farming) or end. Planting comes
     * before a full bag, and the bag is full only when no crop left fits in.
     */
    private Tick next(LocalPlayer player, ClientLevel level) {
        Inventory inventory = player.getInventory();
        long feet = this.ai.feet();
        // 1. Plant back, nearest first, what there are seeds for.
        FarmCrops.Replant plant = null;
        double best = Double.MAX_VALUE;
        for (var it = this.replants.values().iterator(); it.hasNext(); ) {
            FarmCrops.Replant r = it.next();
            if (!level.getBlockState(r.pos()).isAir()) {
                it.remove();
                continue;
            }
            if (this.skipped.contains(r.pos()) || this.unseen.contains(r.pos()) || seedSlot(i -> inventory.getItem(i).getItem(), r.item()) < 0) {
                continue;
            }
            double d = effort(feet, r.pos(), level);
            if (d < best) {
                best = d;
                plant = r;
            }
        }
        if (plant != null) {
            this.start(new Work(Kind.REPLANT, plant.click(), plant.face(), plant.item(), null, plant, plant.crop()));
            return Tick.RUNNING;
        }
        List<FarmBag.Slot> bag = slots(inventory);
        int stacks = harvestStacks(inventory, this.seedsToKeep(false));
        if (this.farm.store() && this.chest() != null && this.storeOver == null && FarmBag.worthATrip(bag, stacks)) {
            return this.full(inventory);
        }
        // 2. Drops close by.
        ItemEntity near = this.nearestDrop(player, level, NEAR_DROPS, bag);
        if (near != null) {
            this.startPickup(near);
            return Tick.RUNNING;
        }
        // 3. The nearest grown crop, still grown, that fits into the bag.
        FarmCrops.Harvest crop = null;
        boolean noRoom = false;
        best = Double.MAX_VALUE;
        for (var it = this.ripe.iterator(); it.hasNext(); ) {
            FarmCrops.Harvest h = it.next();
            if (this.skipped.contains(h.pos()) || this.unseen.contains(h.pos())
                    || FarmCrops.harvest(level::getBlockState, h.pos(), this.wanted) == null) {
                it.remove();
                continue;
            }
            if (!FarmBag.fits(bag, drops(h.crop()))) {
                noRoom = true;
                continue;
            }
            double d = effort(feet, h.pos(), level);
            if (d < best) {
                best = d;
                crop = h;
            }
        }
        if (crop != null) {
            this.ripe.remove(crop);
            this.start(new Work(Kind.HARVEST, crop.pos(), null, null, crop, null, crop.crop()));
            return Tick.RUNNING;
        }
        if (noRoom) {
            return this.full(inventory);
        }
        // 4. Drops anywhere in the farm; for one that doesn't fit, the harvest goes into the chest first.
        ItemEntity drop = this.nearestDrop(player, level, Double.MAX_VALUE, bag);
        if (drop != null) {
            this.startPickup(drop);
            return Tick.RUNNING;
        }
        if (this.farm.store() && this.chest() != null && harvestStacks(inventory, this.seedsToKeep(true)) > 0
                && this.nearestDrop(player, level, Double.MAX_VALUE, null) != null) {
            return this.full(inventory);
        }
        // 5. Bone meal on what is still growing.
        if (this.farm.boneMeal() && this.slotOf(inventory, Items.BONE_MEAL) >= 0) {
            for (var it = this.growing.iterator(); it.hasNext(); ) {
                BlockPos g = it.next();
                it.remove();
                // One bone meal per crop per look; once round, not on what this job already harvested and planted back.
                if (!this.skipped.contains(g) && !this.unseen.contains(g) && (this.farm.keep() || !this.harvestedAt.contains(g))
                        && FarmCrops.growing(level.getBlockState(g), this.wanted)) {
                    this.start(new Work(Kind.BONE_MEAL, g, null, Items.BONE_MEAL, null, null, FarmCrops.plantOf(level.getBlockState(g))));
                    return Tick.RUNNING;
                }
            }
        }
        // 6. Nothing left: wait for drops still falling, then look again; a look that finds nothing ends the round.
        if (this.settling(level)) {
            return Tick.RUNNING;
        }
        if (this.scannedOnce && !this.lookedSinceWork) {
            this.lookedSinceWork = true;
            this.startScan();
            return Tick.RUNNING;
        }
        // The round is over. A spot harvested and still bare with nothing in the bag to plant it with: ask, once per
        // crop, unless the player said to leave that crop bare.
        for (FarmCrops.Replant r : this.replants.values()) {
            if (!this.bare.contains(r.crop()) && !this.skipped.contains(r.pos()) && !this.unseen.contains(r.pos())
                    && seedSlot(i -> inventory.getItem(i).getItem(), r.item()) < 0) {
                this.seedsOut = r.crop();
                return Tick.ask(AiStatus.SafetyStop.Reason.NO_SEEDS);
            }
        }
        if (this.farm.keep()) {
            // Keep farming with a chosen chest: the round's harvest goes in before the wait, not only when the bag is full.
            if (storesAtRoundEnd(this.farm, this.storedThisRound, stacks > 0)) {
                this.storedThisRound = true;
                this.startStore(Objects.requireNonNull(this.farm.chest()), inventory, this.seedsToKeep(false),
                        JelloText.t("ai.farm.storingRound", "Round done: putting the harvest away"), true);
                return Tick.RUNNING;
            }
            this.step = Step.WAIT;
            this.waited = 0;
            this.waitingRound = true;
            return Tick.RUNNING;
        }
        return Tick.done(this.summary());
    }

    private String summary() {
        LocalPlayer player = Minecraft.getInstance().player;
        int bareSpots = this.leftBare.size();
        boolean seedsShort = false;
        for (FarmCrops.Replant r : this.replants.values()) {
            if (player == null || seedSlot(i -> player.getInventory().getItem(i).getItem(), r.item()) < 0) {
                seedsShort = true;
            } else {
                bareSpots++;
            }
        }
        return summary(this.harvested, this.replanted, bareSpots, seedsShort);
    }

    /** {@code bareSpots}: cut and not planted back for another reason than no seeds. */
    static String summary(int harvested, int replanted, int bareSpots, boolean seedsShort) {
        String done = JelloText.t("ai.farm.summary", "Harvested {0}, replanted {1}", harvested, replanted);
        if (bareSpots > 0) {
            done += " · " + (bareSpots == 1 ? JelloText.t("ai.farm.leftBare_one", "1 spot left bare")
                    : JelloText.t("ai.farm.leftBare", "{0} spots left bare", bareSpots));
        }
        return seedsShort ? done + " · " + JelloText.t("ai.farm.noSeeds", "No seeds left for some crops") : done;
    }

    /** The nearest of the farm's drops; with a {@code bag}, one that goes into it. */
    private @Nullable ItemEntity nearestDrop(LocalPlayer player, ClientLevel level, double within, @Nullable List<FarmBag.Slot> bag) {
        AABB box = new AABB(this.x0 - 2, this.y0 - 2, this.z0 - 2, this.x1 + 3, this.y1 + 3, this.z1 + 3);
        ItemEntity best = null;
        double bestD = within * within;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (this.skippedDrops.contains(item.getId()) || !FarmCrops.yield(item.getItem()) || !landed(item)
                    || bag != null && !FarmBag.takes(bag, item.getItem().getItem())) {
                continue;
            }
            double d = item.distanceToSqr(player);
            if (d < bestD) {
                bestD = d;
                best = item;
            }
        }
        return best;
    }

    /** On the ground, in water, or long enough in the air to be stuck there: worth walking to. */
    private static boolean landed(ItemEntity item) {
        return item.onGround() || item.isInWater() || item.getAge() >= SETTLE_TICKS;
    }

    /** A fresh drop of the farm's is still falling. */
    private boolean settling(ClientLevel level) {
        AABB box = new AABB(this.x0 - 2, this.y0 - 2, this.z0 - 2, this.x1 + 3, this.y1 + 3, this.z1 + 3);
        return !level.getEntitiesOfClass(ItemEntity.class, box,
                item -> FarmCrops.yield(item.getItem()) && !landed(item) && !this.skippedDrops.contains(item.getId())).isEmpty();
    }

    // ---- walking ----

    private void start(Work work) {
        this.work = work;
        this.waitingRound = false;
        this.aiming = 0;
        this.acting = 0;
        this.breaking = false;
        this.clicked = false;
        this.trip = new Trip(this.ai, (radius, column) -> this.stand(work, Math.min(STAND + radius, REACH)),
                true, true, true, false).soft(this.soft::contains);
        this.step = Step.GO;
    }

    /** Within reach, in front of the face to click, and not where something hid it before. */
    private Goal stand(Work work, double reach) {
        BlockPos b = work.block();
        Map<Long, Boolean> tried = Map.copyOf(this.blind.getOrDefault(this.target(work), Map.of()));
        Goal near = Goals.reach(b.getX(), b.getY(), b.getZ(), reach);
        return new Goal() {
            @Override
            public boolean isAt(int x, int y, int z) {
                return near.isAt(x, y, z) && inFront(b, work.face(), x, y, z) && !hiddenFrom(b, tried, x, y, z);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return near.heuristic(x, y, z);
            }

            @Override
            public long anchor() {
                return near.anchor();
            }
        };
    }

    /** Eyes over feet at x y z look at {@code face} of {@code b} from in front of it, not from beside or behind. */
    static boolean inFront(BlockPos b, @Nullable Direction face, int x, int y, int z) {
        return face == null || (x - b.getX()) * face.getStepX() + (y + 1.12 - b.getY()) * face.getStepY()
                + (z - b.getZ()) * face.getStepZ() - 0.5 > 0.4;
    }

    /**
     * {@code b} was hidden from this spot, or by something solid from one on the same side of it: behind a wall every spot
     * is as bad as the next.
     */
    static boolean hiddenFrom(BlockPos b, Map<Long, Boolean> tried, int x, int y, int z) {
        for (Map.Entry<Long, Boolean> spot : tried.entrySet()) {
            long from = spot.getKey();
            if (from == Pos.pack(x, y, z)) {
                return true;
            }
            if (spot.getValue()) {
                int dx = x - b.getX();
                int dz = z - b.getZ();
                int fx = Pos.x(from) - b.getX();
                int fz = Pos.z(from) - b.getZ();
                if (dx * fx + dz * fz > 0.7 * Math.hypot(dx, dz) * Math.hypot(fx, fz)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Something hides the work from here: from somewhere else, a few times. Behind something solid it is left then; a
     * plant may be gone by the next look.
     */
    private void hidden(Work w, boolean byPlant) {
        BlockPos at = this.target(w);
        Map<Long, Boolean> tried = this.blind.computeIfAbsent(at, p -> new HashMap<>());
        tried.put(this.ai.feet(), !byPlant);
        this.behindPlant = byPlant;
        if (tried.size() < SIGHT_TRIES) {
            this.start(w);
        } else {
            this.notFromHere(w);
        }
    }

    /** No other spot shows it. */
    private void notFromHere(Work w) {
        if (this.behindPlant) {
            this.blind.remove(this.target(w));
            this.giveUp(w);
        } else {
            this.leave(w);
        }
    }

    /** Not again this job: out of sight from everywhere. A spot to plant back counts as left bare. */
    private void leave(Work w) {
        BlockPos at = this.target(w);
        this.unseen.add(at);
        if (this.replants.remove(at) != null) {
            this.leftBare.add(at);
        }
        this.giveUp(w);
    }

    private void startPickup(ItemEntity item) {
        this.drop = item;
        this.waitingRound = false;
        BlockPos at = item.blockPosition();
        this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), 1 + radius),
                true, true, true, false).soft(this.soft::contains);
        this.step = Step.PICKUP;
    }

    private Tick go() {
        Work w = this.work;
        if (w == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Tick walk = this.walk();
        if (walk == null) {
            this.endTrip();
            this.step = Step.ACT;
            return Tick.RUNNING;
        }
        if (walk == Tick.STUCK) {
            if (this.blind.containsKey(this.target(w))) {
                this.notFromHere(w); // it was there already: only no other spot shows it
                return Tick.RUNNING;
            }
            if (this.skipUnreachable) {
                this.giveUp(w);
                return Tick.RUNNING;
            }
            // The trip stays for the stuck card: Skip them, Try again or Stop.
            return Tick.STUCK;
        }
        return walk;
    }

    private Tick pickup() {
        ItemEntity item = this.drop;
        if (item == null || item.isRemoved()) {
            this.lookedSinceWork = false;
            this.endTrip();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Tick walk = this.walk();
        if (walk == null || walk == Tick.STUCK) {
            // Next to it, it is picked up in a moment. Otherwise it lies where no walk gets to (among berry bushes), and
            // a new look for its sake would find it there again, for ever. Either way not this drop again.
            LocalPlayer player = Minecraft.getInstance().player;
            if (walk == null && player != null && player.getBoundingBox().inflate(1, 0.5, 1).intersects(item.getBoundingBox())) {
                this.lookedSinceWork = false;
            }
            this.skippedDrops.add(item.getId());
            this.endTrip();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        return walk;
    }

    private void endTrip() {
        Trip trip = this.trip;
        if (trip != null) {
            trip.stop();
        }
        this.trip = null;
        this.ai.executor().stop();
    }

    private void giveUp(Work w) {
        this.endTrip();
        this.ai.executor().input().release();
        this.stopBreaking();
        this.skipped.add(this.target(w));
        if (w.kind() != Kind.BONE_MEAL) {
            this.roundSkipped.add(this.target(w));
        }
        this.work = null;
        this.step = Step.NEXT;
    }

    /** The block a piece of work is about: the crop, or where a replant goes. */
    private BlockPos target(Work w) {
        return w.kind() == Kind.REPLANT && w.replant() != null ? w.replant().pos() : w.block();
    }

    // ---- hands ----

    /** Turns to the work at human speed (Legit) and acts once the crosshair is on it. */
    private Tick act(Minecraft mc, LocalPlayer player, ClientLevel level) {
        Work w = this.work;
        if (w == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        if (this.finished(w, level)) {
            this.done(w);
            return Tick.RUNNING;
        }
        if (!this.stillWanted(w, level)) {
            this.giveUp(w);
            return Tick.RUNNING;
        }
        Inventory inventory = player.getInventory();
        if (!this.hold(inventory, w, level)) {
            return Tick.RUNNING;
        }
        // Aim at the middle of the face to click, or of the crop's own outline (a sprout is low, a grown crop taller).
        BlockPos b = w.block();
        double tx = b.getX() + 0.5;
        double ty = b.getY() + (w.kind() == Kind.REPLANT ? 0.5 : this.height(level, b) * (this.blind.containsKey(b) ? OVER : 0.5));
        double tz = b.getZ() + 0.5;
        if (w.face() != null) {
            tx += w.face().getStepX() * 0.5;
            ty += w.face().getStepY() * 0.5;
            tz += w.face().getStepZ() * 0.5;
        }
        double dx = tx - player.getX();
        double dy = ty - player.getEyeY();
        double dz = tz - player.getZ();
        this.turner.turn(player.getYRot(), player.getXRot(), Aim.yaw(dx, dz), Aim.pitch(dx, dy, dz));
        this.still.clear();
        this.ai.executor().input().drive(player, this.still, this.turner.yaw(), this.turner.pitch());
        HitResult hit = mc.hitResult;
        BlockPos other = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block.getBlockPos() : null;
        boolean onIt = other != null && other.equals(b) && (w.face() == null || ((BlockHitResult) hit).getDirection() == w.face());
        if (!onIt) {
            this.stopBreaking();
            // The time to aim counts across a switch, so the crosshair can't trade targets for ever.
            if (++this.aiming > AIM_TICKS) {
                if (other != null) {
                    this.hidden(w, this.plant(level.getBlockState(other)));
                } else {
                    this.giveUp(w);
                }
            } else if (other != null) {
                this.retarget(w, other, level);
            }
            return Tick.RUNNING;
        }
        BlockHitResult on = (BlockHitResult) hit;
        if (++this.acting > ACT_TICKS) {
            this.giveUp(w);
            return Tick.RUNNING;
        }
        if (w.kind() == Kind.HARVEST && w.harvest() != null && w.harvest().act() == FarmCrops.Act.BREAK) {
            // Only while it's still a grown crop (checked above) and under the crosshair.
            if (this.breaking && mc.gameMode.isDestroying()) {
                mc.gameMode.continueDestroyBlock(b, on.getDirection());
            } else {
                mc.gameMode.startDestroyBlock(b, on.getDirection());
                this.breaking = true;
            }
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
        } else if (!this.clicked) {
            if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, on).consumesAction()) {
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
            }
            this.clicked = true;
            this.acting = ACT_TICKS - (this.ai.legit() ? 8 + this.random.nextInt(6) : 6);
        }
        return Tick.RUNNING;
    }

    /**
     * The crosshair is on another crop in front of the one aimed at that wants the same (grown: harvest; growing: bone
     * meal): that one first, as a player would. The one aimed at goes back on its list.
     */
    private void retarget(Work w, BlockPos at, ClientLevel level) {
        if (this.unseen.contains(at) || this.skipped.contains(at)) {
            return;
        }
        if (w.kind() == Kind.HARVEST && w.harvest() != null) {
            FarmCrops.Harvest first = FarmCrops.harvest(level::getBlockState, at, this.wanted);
            if (first == null || first.act() != w.harvest().act()) {
                return;
            }
            this.ripe.removeIf(r -> r.pos().equals(at));
            this.ripe.add(w.harvest());
            this.work = new Work(Kind.HARVEST, at, null, null, first, null, first.crop());
        } else if (w.kind() == Kind.BONE_MEAL && FarmCrops.growing(level.getBlockState(at), this.wanted)
                && (this.farm.keep() || !this.harvestedAt.contains(at))) {
            this.growing.remove(at);
            this.growing.add(w.block());
            this.work = new Work(Kind.BONE_MEAL, at, null, w.item(), null, null, FarmCrops.plantOf(level.getBlockState(at)));
        }
    }

    /** The height of the block's outline, for a crop of any size. */
    private double height(ClientLevel level, BlockPos at) {
        var shape = level.getBlockState(at).getShape(level, at);
        return shape.isEmpty() ? 0.6 : Math.max(0.1, shape.max(Direction.Axis.Y));
    }

    /** A plant or farmland: in the way of the crosshair now, not hiding the target for good. */
    private boolean plant(BlockState state) {
        return FarmCrops.crop(state) != null || FarmCrops.growing(state, Set.of()) || FarmCrops.soft(state) || state.canBeReplaced();
    }

    /** The work shows as done in the world: the crop gone, the seed planted, the bone meal used. */
    private boolean finished(Work w, ClientLevel level) {
        return switch (w.kind()) {
            case HARVEST -> w.harvest() != null && FarmCrops.harvest(level::getBlockState, w.harvest().pos(), this.wanted) == null
                    && (this.breaking || this.clicked);
            case REPLANT -> w.replant() != null && FarmCrops.crop(level.getBlockState(w.replant().pos())) == w.replant().crop();
            // Done once it took (the crop grew up) or after a short wait (it grew a stage or two).
            case BONE_MEAL -> this.clicked && (this.acting >= ACT_TICKS || !FarmCrops.growing(level.getBlockState(w.block()), this.wanted));
        };
    }

    /** The work still makes sense: the crop still grown, the spot still empty, the crop still growing. */
    private boolean stillWanted(Work w, ClientLevel level) {
        return switch (w.kind()) {
            case HARVEST -> w.harvest() != null && FarmCrops.harvest(level::getBlockState, w.harvest().pos(), this.wanted) != null;
            case REPLANT -> w.replant() != null && level.getBlockState(w.replant().pos()).isAir();
            case BONE_MEAL -> FarmCrops.growing(level.getBlockState(w.block()), this.wanted);
        };
    }

    private void done(Work w) {
        this.lookedSinceWork = false;
        this.stopBreaking();
        this.ai.executor().input().release();
        switch (w.kind()) {
            case HARVEST -> {
                FarmCrops.Harvest h = w.harvest();
                if (h != null) {
                    this.harvested++;
                    this.harvestedAt.add(h.pos());
                    this.roundSkipped.remove(h.pos());
                    this.byCrop.merge(h.crop(), 1, Integer::sum);
                    String id = BuiltInRegistries.ITEM.getKey(yieldOf(h.crop())).toString();
                    this.loot.merge(id, 1, Integer::sum);
                    if (h.replant() != null) {
                        this.replants.put(h.pos(), h.replant());
                    }
                }
            }
            case REPLANT -> {
                if (w.replant() != null) {
                    this.replants.remove(w.replant().pos());
                    this.roundSkipped.remove(w.replant().pos());
                    this.replanted++;
                }
            }
            case BONE_MEAL -> {
                // Grown or not, the next look decides.
            }
        }
        this.work = null;
        this.step = Step.NEXT;
    }

    /** Holds what the work needs: the seed or bone meal; for a break, the best tool (or anything). */
    private boolean hold(Inventory inventory, Work w, ClientLevel level) {
        Item item = w.item();
        if (item == null) {
            if (w.kind() == Kind.HARVEST && w.harvest() != null && w.harvest().act() == FarmCrops.Act.BREAK && !this.breaking) {
                int tool = ToolPicker.best(inventory, level.getBlockState(w.block()), this.ai.legit(),
                        this.ai.execOptions().toolFloor(), false);
                return tool < 0 || this.select(inventory, tool);
            }
            return true;
        }
        // Seeds come from anywhere in the bag; in Jello Legit bone meal is hotbar only.
        int slot = w.kind() == Kind.REPLANT ? seedSlot(i -> inventory.getItem(i).getItem(), item) : this.slotOf(inventory, item);
        if (slot < 0) {
            this.giveUp(w);
            return false;
        }
        if (slot >= Inventory.getSelectionSize() && this.ai.legit()
                && !standingStill(inventory.player.getDeltaMovement(), inventory.player.onGround())) {
            // Jello Legit opens the inventory for the swap only once the player has stopped, as a person would.
            this.ai.executor().input().release();
            return false;
        }
        return this.select(inventory, slot);
    }

    /** Where a seed is: the hotbar first, then the main inventory (Jello Legit too: it swaps it in), or -1. */
    static int seedSlot(IntFunction<Item> bag, Item item) {
        for (int i = 0; i < Bag.SLOTS; i++) {
            if (bag.apply(i) == item) {
                return i;
            }
        }
        return -1;
    }

    /** On the ground and stopped (under 0.01 of a block a tick across): the moment Jello Legit opens the inventory. */
    static boolean standingStill(Vec3 motion, boolean onGround) {
        return onGround && motion.horizontalDistanceSqr() < 1.0E-4;
    }

    /** Keep farming with a chosen chest, at a round's end: put the harvest in, once a round, when there is some. */
    static boolean storesAtRoundEnd(JobSpec.Farm farm, boolean storedThisRound, boolean hasHarvest) {
        return farm.keep() && farm.store() && farm.chest() != null && !storedThisRound && hasHarvest;
    }

    /** Stacks the store would put in: what the farm yields, beyond the first stack of each of {@code seeds}. */
    private static int harvestStacks(Inventory inventory, Set<Item> seeds) {
        int n = 0;
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && FarmCrops.yield(stack) && !keptSeed(inventory, stack, seeds)) {
                n++;
            }
        }
        return n;
    }

    private static List<FarmBag.Slot> slots(Inventory inventory) {
        List<FarmBag.Slot> out = new ArrayList<>(Bag.SLOTS);
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            out.add(new FarmBag.Slot(stack.getItem(), stack.getMaxStackSize() - stack.getCount()));
        }
        return out;
    }

    /** Where {@code item} is (hotbar only in Jello Legit), or -1. */
    private int slotOf(Inventory inventory, Item item) {
        int slots = ToolPicker.slots(this.ai.legit());
        for (int i = 0; i < slots; i++) {
            if (inventory.getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    /** Holds inventory index {@code slot}; false while it is being swapped in from the main inventory. */
    private boolean select(Inventory inventory, int slot) {
        if (slot < Inventory.getSelectionSize()) {
            inventory.setSelectedSlot(slot);
            return true;
        }
        int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
        this.ai.executor().inventory().swapToHotbar(slot, hotbar, this.ai.legit());
        inventory.setSelectedSlot(hotbar);
        this.swapping = true;
        return false;
    }

    private void stopBreaking() {
        if (this.breaking) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gameMode != null && mc.gameMode.isDestroying()) {
                mc.gameMode.stopDestroyBlock();
            }
        }
        this.breaking = false;
    }

    // ---- full bag ----

    /** The farm's chest: the one chosen, else the nearest found in the farm; null when there is none. */
    private @Nullable BlockPos chest() {
        BlockPos chest = this.farm.chest();
        if (chest == null) {
            long feet = this.ai.feet();
            double best = Double.MAX_VALUE;
            for (BlockPos c : this.chests) {
                double d = dist(feet, c);
                if (d < best) {
                    best = d;
                    chest = c;
                }
            }
        }
        return chest;
    }

    /** The bag is full: into the chest (the one chosen, else the nearest in the farm), or end here. */
    private Tick full(Inventory inventory) {
        if (this.storeOver != null) {
            return this.close(this.storeOver);
        }
        if (!this.farm.store()) {
            return this.close(JelloText.t("ai.farm.full", "Inventory full"));
        }
        BlockPos chest = this.chest();
        if (chest == null) {
            return this.close(JelloText.t("ai.farm.noChest", "Inventory full and no chest in the farm"));
        }
        Set<Item> seeds = this.seedsToKeep(false);
        int stacks = harvestStacks(inventory, seeds);
        if (FarmBag.free(slots(inventory)) + stacks < ROOM) {
            // Seeds fill what is free: only those a bare spot waits for stay, the next harvest brings its own.
            seeds = this.seedsToKeep(true);
            stacks = harvestStacks(inventory, seeds);
        }
        if (stacks == 0) {
            // Full of what the farm doesn't grow: a trip to the chest wouldn't help.
            return this.close(JelloText.t("ai.farm.full", "Inventory full"));
        }
        this.startStore(chest, inventory, seeds, JelloText.t("ai.farm.storing", "Inventory full: putting the harvest away"), false);
        return Tick.RUNNING;
    }

    /**
     * The bag is full and can't be emptied. What was given up on gets its second look first, so no spot stays bare that
     * could be planted; then the end.
     */
    private Tick close(String reason) {
        if (!this.lookedSinceWork) {
            this.lookedSinceWork = true;
            this.startScan();
            return Tick.RUNNING;
        }
        return Tick.done(reason + " · " + this.summary());
    }

    /**
     * Seeds of which one stack stays in the bag: for spots bare now and, unless {@code spare}, for crops still to cut,
     * whose own seeds may fall where they can't be picked up. Every crop planted back drops its own seed.
     */
    private Set<Item> seedsToKeep(boolean spare) {
        List<JobSpec.Crop> toCut = new ArrayList<>();
        if (!spare) {
            this.ripe.forEach(h -> toCut.add(h.crop()));
            if (this.farm.keep()) {
                toCut.addAll(List.of(JobSpec.Crop.values()));
            }
            toCut.removeIf(crop -> !this.farm.farms(crop));
        }
        return seeds(this.replants.values().stream().map(FarmCrops.Replant::item).toList(), toCut);
    }

    static Set<Item> seeds(Collection<Item> bareSpots, Collection<JobSpec.Crop> toCut) {
        Set<Item> out = new HashSet<>(bareSpots);
        for (JobSpec.Crop crop : toCut) {
            if (replanted(crop)) {
                out.add(FarmCrops.seed(crop));
            }
        }
        return out;
    }

    /** To the chest with the harvest: everything the farm yields goes in but one stack of each of {@code seeds}. */
    private void startStore(BlockPos chest, Inventory inventory, Set<Item> seeds, String message, boolean roundEnd) {
        ResourceKey<Level> dim = this.ai.dimension();
        this.store = new ChestTrip(this.ai, new JobSpec.Place("chest", chest, dim != null ? dim : Level.OVERWORLD),
                stack -> !FarmCrops.yield(stack) || keptSeed(inventory, stack, seeds));
        this.store.trip().soft(this.soft::contains);
        this.ai.message(message);
        this.storeChest = chest;
        this.storeAtRoundEnd = roundEnd;
        this.step = Step.STORE;
        this.waitingRound = false;
    }

    /**
     * {@code stack} is the first stack in the bag of one of {@code seeds}. Asked as each stack is looked at: opening the
     * chest syncs the bag, so the stacks then are new ones.
     */
    private static boolean keptSeed(Inventory inventory, ItemStack stack, Set<Item> seeds) {
        if (!seeds.contains(stack.getItem())) {
            return false;
        }
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack at = inventory.getItem(i);
            if (at.is(stack.getItem())) {
                return at == stack;
            }
        }
        return false;
    }

    /** The crop is planted back after a harvest. */
    static boolean replanted(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT, CARROTS, POTATOES, BEETROOT, NETHER_WART, COCOA -> true;
            default -> false;
        };
    }

    private Tick storing() {
        ChestTrip store = this.store;
        if (store == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        return switch (store.tick()) {
            case DONE -> {
                this.store = null;
                this.storeChest = null;
                this.lookedSinceWork = false;
                if (store.moved() == 0 && !this.storeAtRoundEnd) {
                    // Nothing went in. What still fits is cut and planted back, then it ends with this.
                    this.storeOver = store.full() ? JelloText.t("ai.farm.chestFull", "The chest is full")
                            : JelloText.t("ai.farm.full", "Inventory full");
                }
                this.step = Step.NEXT;
                yield Tick.RUNNING;
            }
            case FAILED -> {
                String why = store.failure();
                this.store = null;
                this.storeChest = null;
                if (this.storeAtRoundEnd) {
                    // The round's end store didn't make it: keep farming goes on, and a full bag tries again.
                    this.lookedSinceWork = false;
                    this.step = Step.NEXT;
                    yield Tick.RUNNING;
                }
                yield Tick.failed(why != null ? why : JelloText.t("ai.stash.closed", "The stash closed"));
            }
            default -> Tick.RUNNING;
        };
    }

    // ---- no seeds ----

    /** Take from the chest: every stack of the crop's seed it holds, then back to work. */
    private void startTake(JobSpec.Crop crop, BlockPos chest) {
        Item seed = FarmCrops.seed(crop);
        ResourceKey<Level> dim = this.ai.dimension();
        this.take = ChestTrip.take(this.ai, new JobSpec.Place("chest", chest, dim != null ? dim : Level.OVERWORLD),
                stack -> stack.is(seed));
        this.take.trip().soft(this.soft::contains);
        this.storeChest = chest;
        this.step = Step.TAKE;
    }

    private Tick taking() {
        ChestTrip take = this.take;
        if (take == null) {
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        ChestTrip.State state = take.tick();
        if (state != ChestTrip.State.DONE && state != ChestTrip.State.FAILED) {
            return Tick.RUNNING;
        }
        // Still nothing to plant it with (none there, no way to it, or in Jello Legit nowhere in the hotbar): not
        // offered for this crop again, and the next round end asks Leave bare or Stop.
        LocalPlayer player = Minecraft.getInstance().player;
        JobSpec.Crop crop = this.seedsOut;
        if (crop != null && (take.moved() == 0 || player == null || seedSlot(i -> player.getInventory().getItem(i).getItem(), FarmCrops.seed(crop)) < 0)) {
            this.chestTried.add(crop);
        }
        this.take = null;
        this.storeChest = null;
        this.seedsOut = null;
        this.lookedSinceWork = false;
        this.step = Step.NEXT;
        return Tick.RUNNING;
    }

    @Override
    List<AiChoice> seedChoices() {
        List<AiChoice> out = new ArrayList<>();
        if (this.seedsOut != null && !this.chestTried.contains(this.seedsOut) && this.chest() != null) {
            out.add(AiChoice.TAKE_FROM_CHEST);
        }
        out.add(AiChoice.LEAVE_BARE);
        return out;
    }

    @Override
    List<AiChoice> stuckChoices() {
        return List.of(AiChoice.SKIP_THEM, AiChoice.RETRY, AiChoice.STOP);
    }

    @Override
    boolean breaking() {
        return this.breaking;
    }

    @Override
    AiChoice autoAnswer() {
        return autoAnswer(this.farm);
    }

    /** Keep farming answers Skip them by itself after a while stuck, so a farm left alone keeps going. */
    static @Nullable AiChoice autoAnswer(JobSpec.Farm farm) {
        return farm.keep() ? AiChoice.SKIP_THEM : null;
    }

    @Override
    boolean choose(AiChoice choice) {
        switch (choice) {
            case TAKE_FROM_CHEST -> {
                JobSpec.Crop crop = this.seedsOut;
                BlockPos chest = this.chest();
                if (crop == null || chest == null) {
                    return false;
                }
                this.startTake(crop, chest);
            }
            case LEAVE_BARE -> {
                if (this.seedsOut != null) {
                    this.bare.add(this.seedsOut);
                }
                this.seedsOut = null;
                this.step = Step.NEXT;
            }
            case SKIP_THEM -> {
                this.skipUnreachable = true;
                Work w = this.work;
                if (w != null) {
                    this.giveUp(w);
                } else {
                    this.endTrip();
                    this.step = Step.NEXT;
                }
            }
            default -> {
                return super.choose(choice);
            }
        }
        return true;
    }

    // ---- keep farming ----

    private Tick waiting() {
        this.ai.executor().input().release();
        if (this.waited % 50 == 0) {
            this.ai.message(JelloText.t("ai.farm.waiting", "Waiting for crops to grow"));
        }
        if (++this.waited >= WAIT_TICKS) {
            // A fresh look: finding nothing goes straight back to waiting.
            this.lookedSinceWork = true;
            this.startScan();
        }
        return Tick.RUNNING;
    }

    // ---- job ----

    private static Item yieldOf(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT -> Items.WHEAT;
            case CARROTS -> Items.CARROT;
            case POTATOES -> Items.POTATO;
            case BEETROOT -> Items.BEETROOT;
            case NETHER_WART -> Items.NETHER_WART;
            case SUGAR_CANE -> Items.SUGAR_CANE;
            case MELON -> Items.MELON_SLICE;
            case PUMPKIN -> Items.PUMPKIN;
            case COCOA -> Items.COCOA_BEANS;
            case SWEET_BERRIES -> Items.SWEET_BERRIES;
        };
    }

    /** What one of these drops when cut. */
    static Set<Item> drops(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT, BEETROOT -> Set.of(yieldOf(crop), FarmCrops.seed(crop));
            default -> Set.of(yieldOf(crop));
        };
    }

    /** How far off work is; a water channel in between makes it further, since crossing one can trample the field. */
    private static double effort(long feet, BlockPos p, ClientLevel level) {
        double d = Math.sqrt(dist(feet, p));
        return d > OVER_WATER && waterBetween(feet, p, at -> level.getBlockState(at).is(Blocks.WATER) && level.getBlockState(at.above()).isAir())
                ? d + ACROSS : d;
    }

    /** Open water at the field's level on the straight line from {@code feet} to {@code p}. */
    static boolean waterBetween(long feet, BlockPos p, Predicate<BlockPos> water) {
        int dx = p.getX() - Pos.x(feet);
        int dz = p.getZ() - Pos.z(feet);
        int n = Math.max(Math.abs(dx), Math.abs(dz));
        for (int i = 1; i < n; i++) {
            if (water.test(new BlockPos(Pos.x(feet) + Math.round((float) dx * i / n), p.getY() - 1, Pos.z(feet) + Math.round((float) dz * i / n)))) {
                return true;
            }
        }
        return false;
    }

    private static double dist(long feet, BlockPos p) {
        double dx = Pos.x(feet) - p.getX();
        double dy = Pos.y(feet) - p.getY();
        double dz = Pos.z(feet) - p.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    @Nullable Trip trip() {
        if (this.step == Step.STORE && this.store != null) {
            return this.store.trip();
        }
        if (this.step == Step.TAKE && this.take != null) {
            return this.take.trip();
        }
        return this.trip;
    }

    /** The first look at the farm, and keep farming's wait for regrowth (the card shows the waiting words). */
    @Override
    boolean planning() {
        return this.step == Step.SCAN && !this.scannedOnce || this.waitingRound;
    }

    @Override
    boolean usesSupplies() {
        return true;
    }

    @Override
    AiStatus.Farming farming() {
        AiStatus.Farming.Stage stage = this.step == Step.STORE ? AiStatus.Farming.Stage.STORING
                : this.waitingRound ? AiStatus.Farming.Stage.WAITING
                : this.seedsOut != null || this.work != null && this.work.kind() == Kind.REPLANT ? AiStatus.Farming.Stage.REPLANTING
                : AiStatus.Farming.Stage.HARVESTING;
        Work w = this.work;
        BlockPos chest = this.step == Step.STORE || this.step == Step.TAKE ? this.storeChest : null;
        LocalPlayer player = Minecraft.getInstance().player;
        double chestDistance = chest != null && player != null ? Math.sqrt(chest.distToCenterSqr(player.position())) : -1;
        return new AiStatus.Farming(stage, this.harvested, this.replanted, this.roundRipe.size(), this.replants.size(),
                w != null ? w.crop() : null, this.round, this.waitTicks, this.waitCrop, chest, chestDistance, Map.copyOf(this.byCrop),
                this.seedsOut, this.roundSkipped.size());
    }

    /** At most this many crops and spots are marked in the world. */
    static final int MARKS = 32;

    /**
     * The trip's route, with the farm's marks for the world (CR-B5-AI-FARM): {@code toBreak} the grown crops next in
     * line (the one in hand first, then the nearest), {@code toPlace} the spots waiting to be planted back. Between
     * walks the state is NONE with only the marks.
     */
    @Override
    RouteView route() {
        RouteView v = super.route();
        List<BlockPos> cut = new ArrayList<>();
        Work w = this.work;
        if (w != null && w.kind() == Kind.HARVEST) {
            cut.add(w.block());
        }
        long feet = this.ai.feet();
        List<FarmCrops.Harvest> next = new ArrayList<>(this.ripe);
        next.removeIf(h -> this.skipped.contains(h.pos()) || this.unseen.contains(h.pos()) || cut.contains(h.pos()));
        if (next.size() > MARKS) {
            next.sort(java.util.Comparator.comparingDouble(h -> dist(feet, h.pos())));
        }
        for (FarmCrops.Harvest h : next) {
            if (cut.size() >= MARKS) {
                break;
            }
            cut.add(h.pos());
        }
        List<BlockPos> plant = new ArrayList<>();
        for (BlockPos p : this.replants.keySet()) {
            if (plant.size() >= MARKS) {
                break;
            }
            plant.add(p);
        }
        if (cut.isEmpty() && plant.isEmpty()) {
            return v;
        }
        return new RouteView(v.state(), v.dimension() != null ? v.dimension() : this.ai.dimension(), v.path(), v.rough(),
                v.index(), List.copyOf(cut), List.copyOf(plant), v.goal(), v.nextDig(), v.seenOres(), v.blockedAt(),
                v.withBreaking(), v.distance(), v.etaTicks(), v.climb(), v.maxDrop(), v.swims(), v.lavaNear(), v.planMillis(),
                v.note(), v.failure(), v.detail());
    }

    @Override
    Map<String, Integer> loot() {
        return Map.copyOf(this.loot);
    }

    @Override
    @Nullable Long goal() {
        Work w = this.work;
        if (w != null) {
            return Pos.pack(w.block().getX(), w.block().getY(), w.block().getZ());
        }
        ItemEntity d = this.drop;
        return d != null && this.step == Step.PICKUP ? Pos.pack(d.getBlockX(), d.getBlockY(), d.getBlockZ()) : null;
    }

    @Override
    void pause() {
        super.pause();
        this.stopBreaking();
        this.ai.executor().input().release();
    }

    @Override
    void resume() {
        // Start the current thing over from where the player is.
        Work w = this.work;
        if (w != null && this.step == Step.ACT) {
            this.start(w);
        } else {
            super.resume();
        }
    }

    @Override
    void end() {
        super.end();
        ChestTrip store = this.store;
        if (store != null) {
            store.stop();
        }
        ChestTrip take = this.take;
        if (take != null) {
            take.stop();
        }
        this.stopBreaking();
        this.ai.executor().input().release();
    }
}
