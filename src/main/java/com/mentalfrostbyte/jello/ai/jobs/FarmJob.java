package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.InvOps;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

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
    /** Ticks to get the crosshair on a target before trying something else. */
    private static final int AIM_TICKS = 60;
    /** Ticks a break or a click may take before giving up on it. */
    private static final int ACT_TICKS = 100;
    /** Drops this near the player are picked up before the next crop. */
    private static final double NEAR_DROPS = 4.0;
    /** Drops younger than this, still in the air, are waited for before the round ends. */
    private static final int SETTLE_TICKS = 30;
    /** A full bag: this few free slots left. */
    private static final int FULL_SLOTS = 1;

    private enum Step {
        SCAN, NEXT, GO, ACT, PICKUP, STORE, WAIT
    }

    private enum Kind {
        HARVEST, REPLANT, BONE_MEAL
    }

    /** One thing to do with the hands: on {@code block}, with {@code item} held (null: any). */
    private record Work(Kind kind, BlockPos block, @Nullable Direction face, @Nullable Item item,
                        FarmCrops.@Nullable Harvest harvest, FarmCrops.@Nullable Replant replant) {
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
    /** Targets given up on this round (can't reach, can't aim, nothing to plant). */
    private final Set<BlockPos> skipped = new HashSet<>();
    private final Set<Integer> skippedDrops = new HashSet<>();
    private final Set<JobSpec.Crop> noSeeds = EnumSet.noneOf(JobSpec.Crop.class);
    private final Map<String, Integer> loot = new LinkedHashMap<>();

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
            case WAIT -> this.waiting();
        };
    }

    // ---- scanning ----

    private void startScan() {
        this.scanX = this.x0;
        this.scanZ = this.z0;
        this.soft.clear();
        this.ripe.clear();
        this.growing.clear();
        this.chests.clear();
        this.skipped.clear();
        this.skippedDrops.clear();
        this.step = Step.SCAN;
    }

    /** Looks at the box a slice at a time: farmland, grown crops, growing ones, chests. Legit: seen blocks only. */
    private Tick scan(ClientLevel level) {
        SeenMap seen = this.ai.seenOrNull();
        int height = this.y1 - this.y0 + 1;
        int budget = Math.max(1, SCAN_PER_TICK / height);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (budget-- > 0 && this.scanX <= this.x1) {
            for (int y = this.y0; y <= this.y1; y++) {
                p.set(this.scanX, y, this.scanZ);
                if (seen != null && !seen.seen(this.scanX, y, this.scanZ)) {
                    continue;
                }
                BlockState state = level.getBlockState(p);
                if (state.isAir()) {
                    continue;
                }
                if (FarmCrops.soft(state)) {
                    this.soft.add(Pos.pack(this.scanX, y, this.scanZ));
                } else if (FarmCrops.chest(state)) {
                    this.chests.add(p.immutable());
                } else if (FarmCrops.crop(state) != null || FarmCrops.growing(state, this.wanted)) {
                    BlockPos at = p.immutable();
                    FarmCrops.Harvest h = FarmCrops.harvest(level::getBlockState, at, this.wanted);
                    if (h != null) {
                        this.ripe.add(h);
                    } else if (this.farm.boneMeal() && FarmCrops.growing(state, this.wanted)) {
                        this.growing.add(at);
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
            this.step = Step.NEXT;
        }
        return Tick.RUNNING;
    }

    // ---- choosing ----

    /**
     * Picks what to do next: plant back what was harvested, pick up drops close by, the nearest grown crop, drops
     * anywhere in the farm, bone meal; with nothing left, look again, then wait (keep farming) or end.
     */
    private Tick next(LocalPlayer player, ClientLevel level) {
        Inventory inventory = player.getInventory();
        if (Bag.SLOTS - Bag.used(inventory) <= FULL_SLOTS) {
            Tick full = this.full(inventory);
            if (full != null) {
                return full;
            }
            return Tick.RUNNING;
        }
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
            if (this.skipped.contains(r.pos()) || this.slotOf(inventory, r.item()) < 0) {
                continue;
            }
            double d = dist(feet, r.pos());
            if (d < best) {
                best = d;
                plant = r;
            }
        }
        if (plant != null) {
            this.start(new Work(Kind.REPLANT, plant.click(), plant.face(), plant.item(), null, plant));
            return Tick.RUNNING;
        }
        // 2. Drops close by.
        ItemEntity near = this.nearestDrop(player, level, NEAR_DROPS);
        if (near != null) {
            this.startPickup(near);
            return Tick.RUNNING;
        }
        // 3. The nearest grown crop, still grown.
        FarmCrops.Harvest crop = null;
        best = Double.MAX_VALUE;
        for (var it = this.ripe.iterator(); it.hasNext(); ) {
            FarmCrops.Harvest h = it.next();
            if (this.skipped.contains(h.pos()) || FarmCrops.harvest(level::getBlockState, h.pos(), this.wanted) == null) {
                it.remove();
                continue;
            }
            double d = dist(feet, h.pos());
            if (d < best) {
                best = d;
                crop = h;
            }
        }
        if (crop != null) {
            this.ripe.remove(crop);
            this.start(new Work(Kind.HARVEST, crop.pos(), null, null, crop, null));
            return Tick.RUNNING;
        }
        // 4. Drops anywhere in the farm.
        ItemEntity drop = this.nearestDrop(player, level, Double.MAX_VALUE);
        if (drop != null) {
            this.startPickup(drop);
            return Tick.RUNNING;
        }
        // 5. Bone meal on what is still growing.
        if (this.farm.boneMeal() && this.slotOf(inventory, Items.BONE_MEAL) >= 0) {
            for (var it = this.growing.iterator(); it.hasNext(); ) {
                BlockPos g = it.next();
                it.remove();
                if (!this.skipped.contains(g) && FarmCrops.growing(level.getBlockState(g), this.wanted)) {
                    this.start(new Work(Kind.BONE_MEAL, g, null, Items.BONE_MEAL, null, null));
                    return Tick.RUNNING;
                }
            }
        }
        // 6. Nothing left: wait for drops still falling, then look again; a look that finds nothing ends the round.
        if (this.settling(level)) {
            return Tick.RUNNING;
        }
        if (!this.replants.isEmpty()) {
            // Harvested but nothing to plant back with.
            this.noteNoSeeds();
        }
        if (this.scannedOnce && !this.lookedSinceWork) {
            this.lookedSinceWork = true;
            this.startScan();
            return Tick.RUNNING;
        }
        if (this.farm.keep()) {
            this.step = Step.WAIT;
            this.waited = 0;
            return Tick.RUNNING;
        }
        return Tick.done(this.summary());
    }

    private void noteNoSeeds() {
        for (FarmCrops.Replant r : this.replants.values()) {
            this.noSeeds.add(r.crop());
        }
    }

    private String summary() {
        String done = JelloText.t("ai.farm.summary", "Harvested {0}, replanted {1}", this.harvested, this.replanted);
        if (this.noSeeds.isEmpty()) {
            return done;
        }
        return done + " · " + JelloText.t("ai.farm.noSeeds", "No seeds left for some crops");
    }

    private @Nullable ItemEntity nearestDrop(LocalPlayer player, ClientLevel level, double within) {
        AABB box = new AABB(this.x0 - 2, this.y0 - 2, this.z0 - 2, this.x1 + 3, this.y1 + 3, this.z1 + 3);
        ItemEntity best = null;
        double bestD = within * within;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (this.skippedDrops.contains(item.getId()) || !FarmCrops.yield(item.getItem()) || !landed(item)) {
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
        this.lookedSinceWork = false;
        this.aiming = 0;
        this.acting = 0;
        this.breaking = false;
        this.clicked = false;
        BlockPos b = work.block();
        this.trip = new Trip(this.ai, (radius, column) -> Goals.reach(b.getX(), b.getY(), b.getZ(), STAND + radius),
                true, true, true, false).soft(this.soft::contains);
        this.step = Step.GO;
    }

    private void startPickup(ItemEntity item) {
        this.drop = item;
        this.lookedSinceWork = false;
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
            this.giveUp(w);
            return Tick.RUNNING;
        }
        return walk;
    }

    private Tick pickup() {
        ItemEntity item = this.drop;
        if (item == null || item.isRemoved()) {
            this.endTrip();
            this.step = Step.NEXT;
            return Tick.RUNNING;
        }
        Tick walk = this.walk();
        if (walk == null || walk == Tick.STUCK) {
            // There (picked up in a moment) or no way: either way not this drop again.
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
        this.skipped.add(w.kind() == Kind.REPLANT && w.replant() != null ? w.replant().pos() : w.block());
        this.work = null;
        this.step = Step.NEXT;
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
        // Aim at the middle of the face to click, or of the crop.
        BlockPos b = w.block();
        double tx = b.getX() + 0.5;
        double ty = b.getY() + (w.kind() == Kind.REPLANT ? 0.5 : 0.3);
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
        boolean onIt = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                && block.getBlockPos().equals(b) && (w.face() == null || block.getDirection() == w.face());
        if (!onIt) {
            this.stopBreaking();
            if (++this.aiming > AIM_TICKS) {
                this.giveUp(w);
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
            if (this.breaking) {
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

    /** The work shows as done in the world: the crop gone, the seed planted, the bone meal used. */
    private boolean finished(Work w, ClientLevel level) {
        return switch (w.kind()) {
            case HARVEST -> w.harvest() != null && FarmCrops.harvest(level::getBlockState, w.harvest().pos(), this.wanted) == null
                    && (this.breaking || this.clicked);
            case REPLANT -> w.replant() != null && FarmCrops.crop(level.getBlockState(w.replant().pos())) == w.replant().crop();
            case BONE_MEAL -> this.clicked && this.acting >= ACT_TICKS;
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
        this.stopBreaking();
        this.ai.executor().input().release();
        switch (w.kind()) {
            case HARVEST -> {
                FarmCrops.Harvest h = w.harvest();
                if (h != null) {
                    this.harvested++;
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
                    this.replanted++;
                }
            }
            case BONE_MEAL -> this.skipped.add(w.block());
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
        int slot = this.slotOf(inventory, item);
        if (slot < 0) {
            if (w.replant() != null) {
                this.noSeeds.add(w.replant().crop());
            }
            this.giveUp(w);
            return false;
        }
        return this.select(inventory, slot);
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

    /** The bag is full: into the chest (the one chosen, else the nearest in the farm), or end here. */
    private @Nullable Tick full(Inventory inventory) {
        if (!this.farm.store()) {
            return Tick.done(JelloText.t("ai.farm.full", "Inventory full") + " · " + this.summary());
        }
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
        if (chest == null) {
            return Tick.done(JelloText.t("ai.farm.noChest", "Inventory full and no chest in the farm"));
        }
        // Everything the farm yields goes in but one stack of each seed it plants back.
        ResourceKey<Level> dim = this.ai.dimension();
        this.store = new ChestTrip(this.ai, new JobSpec.Place("chest", chest, dim != null ? dim : Level.OVERWORLD),
                stack -> !FarmCrops.yield(stack) || this.keptSeed(inventory, stack));
        this.ai.message(JelloText.t("ai.farm.storing", "Inventory full: putting the harvest away"));
        this.step = Step.STORE;
        return null;
    }

    /**
     * {@code stack} is the first stack in the bag of a seed the farm plants back. Asked as each stack is looked at:
     * opening the chest syncs the bag, so the stacks then are new ones.
     */
    private boolean keptSeed(Inventory inventory, ItemStack stack) {
        boolean seed = false;
        for (JobSpec.Crop crop : JobSpec.Crop.values()) {
            if (this.farm.farms(crop) && replanted(crop) && stack.is(FarmCrops.seed(crop))) {
                seed = true;
                break;
            }
        }
        if (!seed) {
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
    private static boolean replanted(JobSpec.Crop crop) {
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
                if (store.moved() == 0) {
                    // Nothing went in: the chest is full, or the bag is full of what the farm keeps or doesn't grow.
                    yield Tick.done((store.full() ? JelloText.t("ai.farm.chestFull", "The chest is full")
                            : JelloText.t("ai.farm.full", "Inventory full")) + " · " + this.summary());
                }
                this.step = Step.NEXT;
                yield Tick.RUNNING;
            }
            case FAILED -> {
                String why = store.failure();
                this.store = null;
                yield Tick.failed(why != null ? why : JelloText.t("ai.stash.closed", "The stash closed"));
            }
            default -> Tick.RUNNING;
        };
    }

    // ---- keep farming ----

    private Tick waiting() {
        this.ai.executor().input().release();
        if (this.waited % 50 == 0) {
            this.ai.message(JelloText.t("ai.farm.waiting", "Waiting for crops to grow"));
        }
        if (++this.waited >= WAIT_TICKS) {
            this.lookedSinceWork = false;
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
        return this.trip;
    }

    @Override
    boolean planning() {
        return this.step == Step.SCAN && !this.scannedOnce;
    }

    @Override
    boolean usesSupplies() {
        return true;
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
        this.stopBreaking();
        this.ai.executor().input().release();
    }
}
