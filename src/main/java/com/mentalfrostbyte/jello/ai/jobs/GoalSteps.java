package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.AiMenu;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Fighter;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The steps of a goal that aren't walks or digs (CR-B5-AI-GOAL): crafting, smelting, hunting for food, and going back for
 * its things after a death. Each is a job the goal runs as one of its steps. Client thread.
 */
final class GoalSteps {
    private GoalSteps() {
    }

    /** Puts bag index {@code index} in the hand: a hotbar slot is selected, a main slot swapped into the held one. */
    static boolean hold(LocalPlayer player, int index) {
        Inventory inventory = player.getInventory();
        if (index < 0) {
            return false;
        }
        if (index < 9) {
            inventory.setSelectedSlot(index);
            return true;
        }
        if (player.containerMenu != player.inventoryMenu) {
            return false;
        }
        ItemModuleUtil.click(player.inventoryMenu.containerId, index, inventory.getSelectedSlot(), ContainerInput.SWAP);
        return true;
    }

    static int find(Inventory inventory, String id) {
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && Bag.id(stack).equals(id)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * A crafting table or furnace: put down beside the player, opened, used, closed, broken and picked up again, so it
     * goes along for the next step. Without {@code station} the work runs in the bag's own 2 × 2 grid.
     */
    abstract static class StationJob extends WalkJobs.TripJob {
        enum Stage {
            PLACE, OPEN, WORK, BREAK, PICKUP, DONE
        }

        static final int AIM_TICKS = 12;
        static final int OPEN_TICKS = 60;
        static final int BREAK_TICKS = 300;
        static final int PICKUP_TICKS = 100;
        static final int TRIES = 3;

        final @Nullable String station;
        private final Random random = new Random();
        private final Turner turner;
        private final Intent still = new Intent();
        Stage stage;
        private @Nullable BlockPos at;
        private int ticks;
        private int tries;
        private boolean clicked;
        private boolean breaking;
        private int had;
        @Nullable String detail;

        StationJob(JelloAiEngine ai, JobSpec spec, @Nullable String station) {
            super(ai, spec);
            this.station = station;
            this.turner = new Turner(ai.turning(), this.random);
            this.stage = station == null ? Stage.WORK : Stage.PLACE;
        }

        /** One tick of work in the open menu; DONE, FAILED or RUNNING. */
        abstract Tick work(AbstractContainerMenu menu, LocalPlayer player);

        abstract boolean rightMenu(AbstractContainerMenu menu);

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null || mc.gameMode == null) {
                return Tick.RUNNING;
            }
            return switch (this.stage) {
                case PLACE -> this.place(mc, player, level);
                case OPEN -> this.open(mc, player);
                case WORK -> this.working(player);
                case BREAK -> this.breakIt(mc, player, level);
                case PICKUP -> this.pickup(player);
                case DONE -> Tick.DONE;
            };
        }

        private Tick place(Minecraft mc, LocalPlayer player, ClientLevel level) {
            String item = java.util.Objects.requireNonNull(this.station);
            // Down already? Asked first: the only one it had is out of the bag then.
            if (this.at != null && level.getBlockState(this.at).getBlock() == blockOf(item)) {
                this.had = Workbench.count(player.getInventory(), item);
                this.next(Stage.OPEN);
                return Tick.RUNNING;
            }
            int index = find(player.getInventory(), item);
            if (index < 0) {
                if (this.clicked && ++this.ticks <= AIM_TICKS + 20) {
                    return Tick.RUNNING; // put down a moment ago; the block comes or the item does
                }
                return Tick.failed(JelloText.t("ai.goal.noStation", "No {0} to put down", GoalPlan.itemName(item)));
            }
            if (this.at == null) {
                this.at = spot(level, player);
                if (this.at == null) {
                    return Tick.failed(JelloText.t("ai.goal.noRoom", "No room to put down a {0}", GoalPlan.itemName(item)));
                }
                this.ticks = 0;
                this.clicked = false;
            }
            BlockPos at = this.at;
            if (!hold(player, index)) {
                return Tick.RUNNING;
            }
            Vec3 face = new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            if (this.aim(player, face) && !this.clicked) {
                BlockHitResult hit = new BlockHitResult(face, Direction.UP, at.below(), false);
                if (mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit).consumesAction()) {
                    player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
                }
                this.clicked = true;
            }
            if (++this.ticks > AIM_TICKS + 20) {
                this.at = null;
                if (++this.tries >= TRIES) {
                    return Tick.failed(JelloText.t("ai.goal.didntPlace", "The {0} didn't go down", GoalPlan.itemName(item)));
                }
            }
            return Tick.RUNNING;
        }

        private Tick open(Minecraft mc, LocalPlayer player) {
            BlockPos at = java.util.Objects.requireNonNull(this.at);
            AbstractContainerMenu menu = AiMenu.opened(player);
            if (this.clicked && menu != null && this.rightMenu(menu)) {
                this.ai.executor().input().release();
                this.next(Stage.WORK);
                return Tick.RUNNING;
            }
            if (!this.clicked && AiMenu.playersOwn(player)) {
                player.closeContainer();
                return Tick.RUNNING;
            }
            Vec3 centre = Vec3.atCenterOf(at);
            if (this.aim(player, centre) && !this.clicked) {
                AiMenu.expect(true);
                mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(centre, Direction.UP, at, false));
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
                this.clicked = true;
            }
            if (++this.ticks > OPEN_TICKS) {
                AiMenu.expect(false);
                this.clicked = false;
                this.ticks = 0;
                if (++this.tries >= TRIES) {
                    return Tick.failed(JelloText.t("ai.goal.didntOpen", "The {0} didn't open",
                            GoalPlan.itemName(java.util.Objects.requireNonNull(this.station))));
                }
            }
            return Tick.RUNNING;
        }

        private Tick working(LocalPlayer player) {
            AbstractContainerMenu menu = this.station == null ? player.inventoryMenu : AiMenu.opened(player);
            if (menu == null || !this.rightMenu(menu)) {
                // Closed under it (the player, a mob hit): open it again.
                this.next(this.station == null ? Stage.WORK : Stage.OPEN);
                return Tick.RUNNING;
            }
            Tick tick = this.work(menu, player);
            if (tick.kind() == Kind.RUNNING) {
                return tick;
            }
            if (this.station == null) {
                return tick;
            }
            player.closeContainer();
            if (tick.kind() == Kind.FAILED) {
                this.failure = tick;
            }
            this.next(Stage.BREAK);
            return Tick.RUNNING;
        }

        /** The work failed: said once it has the station back. */
        private @Nullable Tick failure;

        private Tick breakIt(Minecraft mc, LocalPlayer player, ClientLevel level) {
            BlockPos at = java.util.Objects.requireNonNull(this.at);
            BlockState state = level.getBlockState(at);
            if (state.isAir() || state.getBlock() != blockOf(java.util.Objects.requireNonNull(this.station))) {
                this.stopBreaking(mc);
                this.trip = new Trip(this.ai, (radius, column) -> Goals.block(at.getX(), at.getY(), at.getZ()),
                        false, false, false, false).quiet();
                this.next(Stage.PICKUP);
                return Tick.RUNNING;
            }
            if (!this.breaking) {
                int tool = ToolPicker.best(player.getInventory(), state, false, this.ai.settings().toolFloor(), false);
                if (tool >= 0 && !hold(player, tool)) {
                    return Tick.RUNNING;
                }
            }
            if (this.aim(player, Vec3.atCenterOf(at))) {
                if (this.breaking && mc.gameMode.isDestroying()) {
                    mc.gameMode.continueDestroyBlock(at, Direction.UP);
                } else {
                    mc.gameMode.startDestroyBlock(at, Direction.UP);
                    this.breaking = true;
                }
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getAttackAnimation(), false);
            }
            if (++this.ticks > BREAK_TICKS) {
                // Left standing: the next step makes or finds another.
                this.stopBreaking(mc);
                return this.end(JelloText.t("ai.goal.leftStation", "Left the {0} behind",
                        GoalPlan.itemName(java.util.Objects.requireNonNull(this.station))));
            }
            return Tick.RUNNING;
        }

        private Tick pickup(LocalPlayer player) {
            String item = java.util.Objects.requireNonNull(this.station);
            if (Workbench.count(player.getInventory(), item) >= this.had + 1 || ++this.ticks > PICKUP_TICKS * 3) {
                return this.end(null);
            }
            Tick walk = this.walk();
            if (walk == null || walk.kind() == Kind.STUCK) {
                // There, or no way into the spot: the drop comes or it doesn't.
                if (++this.ticks > PICKUP_TICKS) {
                    return this.end(null);
                }
                return Tick.RUNNING;
            }
            return walk.kind() == Kind.SAFETY ? walk : Tick.RUNNING;
        }

        private Tick end(@Nullable String note) {
            this.stage = Stage.DONE;
            if (this.trip != null) {
                this.trip.stop();
            }
            Tick failed = this.failure;
            if (failed != null) {
                return failed;
            }
            return note != null ? Tick.done(note) : Tick.DONE;
        }

        private void next(Stage stage) {
            this.stage = stage;
            this.ticks = 0;
            this.tries = 0;
            this.clicked = false;
            this.breaking = false;
        }

        /** Turns toward {@code point}; true once it looks there (or has tried long enough). */
        private boolean aim(LocalPlayer player, Vec3 point) {
            Vec3 eye = player.getEyePosition();
            double dx = point.x - eye.x;
            double dy = point.y - eye.y;
            double dz = point.z - eye.z;
            float yaw = Aim.yaw(dx, dz);
            float pitch = Aim.pitch(dx, dy, dz);
            this.turner.setMode(this.ai.turning());
            this.turner.turn(player.getYRot(), player.getXRot(), yaw, pitch);
            this.still.clear();
            this.ai.executor().input().drive(player, this.still, this.turner.yaw(), this.turner.pitch());
            return Aim.off(this.turner.yaw(), this.turner.pitch(), yaw, pitch) < 6 || this.ticks > AIM_TICKS;
        }

        private void stopBreaking(Minecraft mc) {
            if (this.breaking && mc.gameMode != null) {
                mc.gameMode.stopDestroyBlock();
            }
            this.breaking = false;
        }

        @Override
        boolean breaking() {
            return this.breaking;
        }

        @Override
        boolean canPause() {
            return true;
        }

        @Override
        void pause() {
            super.pause();
            Minecraft mc = Minecraft.getInstance();
            this.stopBreaking(mc);
            LocalPlayer player = mc.player;
            if (player != null && this.stage == Stage.WORK && this.station != null && AiMenu.opened(player) != null) {
                player.closeContainer();
            }
            this.ai.executor().input().release();
        }

        @Override
        void resume() {
            if (this.stage == Stage.WORK && this.station != null) {
                this.next(Stage.OPEN);
            } else if (this.stage == Stage.PICKUP && this.trip != null) {
                this.trip.replan();
            } else {
                this.ticks = 0;
                this.clicked = false;
            }
        }

        @Override
        void end() {
            super.end();
            AiMenu.expect(false);
            this.stopBreaking(Minecraft.getInstance());
            this.ai.executor().input().release();
        }

        @Override
        boolean usesSupplies() {
            return true;
        }

        /** Where to put it down: a free block beside the player with ground under it and air over it. */
        static @Nullable BlockPos spot(ClientLevel level, LocalPlayer player) {
            BlockPos feet = player.blockPosition();
            AABB body = player.getBoundingBox();
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (int dy = 0; dy >= -1; dy--) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos c = feet.offset(dx, dy, dz);
                        if (new AABB(c).intersects(body)) {
                            continue;
                        }
                        BlockState here = level.getBlockState(c);
                        BlockState below = level.getBlockState(c.below());
                        if (!here.canBeReplaced() || !here.getFluidState().isEmpty()
                                || !below.isFaceSturdy(level, c.below(), Direction.UP)
                                || !level.getBlockState(c.above()).isAir()) {
                            continue;
                        }
                        double d = Vec3.atCenterOf(c).distanceToSqr(player.getEyePosition());
                        if (d < bestD && d > 1.2) {
                            bestD = d;
                            best = c;
                        }
                    }
                }
            }
            return best;
        }

        static net.minecraft.world.level.block.Block blockOf(String item) {
            return BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(item));
        }

        @Override
        @Nullable Long goal() {
            BlockPos at = this.at;
            return at == null ? null : Pos.pack(at.getX(), at.getY(), at.getZ());
        }
    }

    /** Makes {@code wanted} (item id to how many it should have), sticks and planks first; a table for the 3 × 3 ones. */
    static final class CraftStep extends StationJob {
        private final Map<String, Integer> wanted;
        private Workbench.@Nullable CraftRun run;
        /** The 3 × 3 crafts, done in the table after the small ones. */
        private @Nullable CraftStep then;
        private boolean small;

        /** The recipes it knows: the goal's own, and one the agent gave (CR-B5-AI-AGENT). */
        private final Map<String, Workbench.Recipe> book;

        CraftStep(JelloAiEngine ai, JobSpec spec, Map<String, Integer> wanted) {
            this(ai, spec, wanted, null, Workbench.RECIPES);
        }

        /** Makes what {@code wanted} says with {@code recipe} as well as the known ones. */
        CraftStep(JelloAiEngine ai, JobSpec spec, Map<String, Integer> wanted, Workbench.Recipe recipe) {
            this(ai, spec, wanted, null, with(recipe));
        }

        private static Map<String, Workbench.Recipe> with(Workbench.Recipe recipe) {
            Map<String, Workbench.Recipe> book = new java.util.HashMap<>(Workbench.RECIPES);
            book.put(recipe.output(), recipe);
            return book;
        }

        /** Exactly these, in this order: worked out already ({@link NeedsPlan}). */
        private @Nullable List<Workbench.Craft> exact;

        CraftStep(JelloAiEngine ai, JobSpec spec, List<Workbench.Craft> exact) {
            this(ai, spec, Map.of(), null, Workbench.RECIPES);
            this.exact = exact;
        }

        private CraftStep(JelloAiEngine ai, JobSpec spec, Map<String, Integer> wanted, @Nullable String station,
                          Map<String, Workbench.Recipe> book) {
            super(ai, spec, station);
            this.wanted = wanted;
            this.book = book;
        }

        @Override
        Tick tick() {
            if (this.then != null) {
                return this.then.tick();
            }
            return super.tick();
        }

        @Override
        boolean rightMenu(AbstractContainerMenu menu) {
            LocalPlayer player = Minecraft.getInstance().player;
            return this.station == null ? player != null && menu == player.inventoryMenu : menu instanceof CraftingMenu;
        }

        @Override
        Tick work(AbstractContainerMenu menu, LocalPlayer player) {
            if (this.run == null) {
                Inventory inventory = player.getInventory();
                List<Workbench.Ing> missing = new ArrayList<>();
                List<Workbench.Craft> crafts = this.exact != null ? this.exact : Workbench.crafts(this.wanted,
                        Workbench.counts(inventory, this.book.values()), Bag.counts(inventory), missing, this.book);
                if (!missing.isEmpty()) {
                    return Tick.failed(JelloText.t("ai.goal.missing", "Not enough {0}", missing.get(0).name()));
                }
                if (crafts.isEmpty()) {
                    return Tick.DONE;
                }
                if (this.station == null) {
                    List<Workbench.Craft> smalls = this.exact != null ? crafts.stream().takeWhile(c -> c.recipe().small()).toList()
                            : crafts.stream().filter(c -> c.recipe().small()).toList();
                    if (this.exact != null) {
                        this.exact = crafts.subList(smalls.size(), crafts.size());
                    }
                    boolean big = smalls.size() < crafts.size();
                    this.small = true;
                    this.run = new Workbench.CraftRun(smalls, 2);
                    if (big) {
                        // The rest in a crafting table, once the small ones (the table among them) are made.
                        this.pendingBig = true;
                    }
                } else {
                    this.run = new Workbench.CraftRun(crafts, 3);
                }
            }
            Workbench.CraftRun run = this.run;
            Workbench.Recipe now = run.current();
            this.detail = now == null ? null : JelloText.t("ai.goal.making", "Making {0}", GoalPlan.itemName(now.output()));
            return switch (run.tick(menu, player)) {
                case WORKING -> Tick.RUNNING;
                case FAILED -> Tick.failed(JelloText.t("ai.goal.couldntMake", "Couldn't make {0}", run.failed()));
                case DONE -> {
                    if (this.small && this.pendingBig) {
                        // The table it stands at is out of the bag: not one more of those.
                        Map<String, Integer> rest = new java.util.LinkedHashMap<>(this.wanted);
                        rest.remove("minecraft:crafting_table");
                        this.then = new CraftStep(this.ai, this.spec, rest, "minecraft:crafting_table", this.book);
                        this.then.exact = this.exact;
                        yield Tick.RUNNING;
                    }
                    yield Tick.DONE;
                }
            };
        }

        private boolean pendingBig;

        @Override
        @Nullable Trip trip() {
            return this.then != null ? this.then.trip() : super.trip();
        }

        @Override
        boolean breaking() {
            return this.then != null ? this.then.breaking() : super.breaking();
        }

        @Override
        void pause() {
            if (this.then != null) {
                this.then.pause();
            } else {
                super.pause();
            }
        }

        @Override
        void resume() {
            if (this.then != null) {
                this.then.resume();
            } else {
                super.resume();
            }
        }

        @Override
        void end() {
            if (this.then != null) {
                this.then.end();
            }
            super.end();
        }

        @Override
        com.mentalfrostbyte.jello.ai.api.RouteView route() {
            return this.then != null ? this.then.route() : super.route();
        }

        @Nullable String detail() {
            return this.then != null ? this.then.detail : this.detail;
        }
    }

    /** Smelts {@code loads} in a furnace it puts down and takes back. */
    static final class SmeltStep extends StationJob {
        private final Workbench.SmeltRun run;

        SmeltStep(JelloAiEngine ai, JobSpec spec, List<Workbench.Smelt> loads) {
            super(ai, spec, "minecraft:furnace");
            this.run = new Workbench.SmeltRun(loads);
        }

        @Override
        boolean rightMenu(AbstractContainerMenu menu) {
            return menu instanceof FurnaceMenu;
        }

        @Override
        Tick work(AbstractContainerMenu menu, LocalPlayer player) {
            Workbench.Smelt now = this.run.current();
            this.detail = now == null ? null : JelloText.t("ai.goal.smelting", "Smelting {0} {1}", now.n(), GoalPlan.itemName(now.input()));
            return switch (this.run.tick(menu, player)) {
                case WORKING -> Tick.RUNNING;
                case FAILED -> Tick.failed(JelloText.t("ai.goal.missing", "Not enough {0}", this.run.failed()));
                case DONE -> Tick.DONE;
            };
        }

        int taken() {
            return this.run.taken();
        }
    }

    /**
     * Hunts animals for meat until it has {@code wanted} more raw meat: walks up to the nearest grown cow, pig, sheep,
     * chicken or rabbit, has the engine's fighter take it on, and picks up what drops. Explores when none is near.
     */
    static final class HuntStep extends WalkJobs.TripJob {
        static final double SEARCH = 64;
        static final int PLAN_EVERY = 20;
        static final int GIVE_UP_TICKS = 20 * 60 * 6;
        private final int wanted;
        private final int had;
        private @Nullable Animal prey;
        private @Nullable ItemEntity drop;
        private int nextPlan;
        private int ticks;
        private int explored;
        private WalkJobs.@Nullable Explore explore;

        HuntStep(JelloAiEngine ai, JobSpec spec, int wanted) {
            super(ai, spec);
            this.wanted = wanted;
            LocalPlayer player = Minecraft.getInstance().player;
            this.had = player == null ? 0 : rawMeat(player.getInventory());
        }

        static int rawMeat(Inventory inventory) {
            Map<String, Integer> counts = Bag.counts(inventory);
            int total = 0;
            for (String id : GoalPlan.RAW_MEAT) {
                total += counts.getOrDefault(id, 0);
            }
            return total;
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) {
                return Tick.RUNNING;
            }
            if (rawMeat(player.getInventory()) - this.had >= this.wanted) {
                return Tick.DONE;
            }
            if (++this.ticks > GIVE_UP_TICKS) {
                return Tick.failed(JelloText.t("ai.goal.noAnimals", "No animals to hunt nearby"));
            }
            if (this.explore != null) {
                Tick t = this.explore.tick();
                if (t.kind() == Kind.RUNNING && this.nearest(level, player) == null) {
                    return t;
                }
                this.explore.end();
                this.explore = null;
            }
            ItemEntity drop = this.drop != null && this.drop.isAlive() ? this.drop : this.meatNear(level, player);
            this.drop = drop;
            if (drop != null) {
                return this.walkTo(drop.blockPosition());
            }
            Animal prey = this.prey != null && this.prey.isAlive() ? this.prey : this.nearest(level, player);
            this.prey = prey;
            if (prey == null) {
                if (++this.explored > 3) {
                    return Tick.failed(JelloText.t("ai.goal.noAnimals", "No animals to hunt nearby"));
                }
                this.explore = new WalkJobs.Explore(this.ai, new JobSpec.Explore(null, 96, ""));
                return Tick.RUNNING;
            }
            if (player.distanceTo(prey) <= Fighter.REACH - 0.3 && player.hasLineOfSight(prey)) {
                if (this.trip != null) {
                    this.trip.stop();
                    this.trip = null;
                }
                if (!this.ai.huntDown(player, prey)) {
                    return Tick.failed(JelloText.t("ai.goal.noHunting", "Jello AI may not hunt here"));
                }
                return Tick.RUNNING;
            }
            return this.walkTo(prey.blockPosition());
        }

        private Tick walkTo(BlockPos at) {
            if (this.trip == null || --this.nextPlan <= 0) {
                if (this.trip != null) {
                    this.trip.stop();
                }
                this.nextPlan = PLAN_EVERY;
                this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), 1 + radius),
                        false, false, false, false).quiet();
            }
            Tick walk = this.walk();
            if (walk == null) {
                return Tick.RUNNING;
            }
            if (walk.kind() == Kind.STUCK) {
                // That one can't be reached: another.
                if (this.prey != null) {
                    this.skipped.add(this.prey.getId());
                }
                this.prey = null;
                this.drop = null;
                this.trip = null;
                return Tick.RUNNING;
            }
            return walk;
        }

        private final it.unimi.dsi.fastutil.ints.IntOpenHashSet skipped = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();

        private @Nullable Animal nearest(ClientLevel level, LocalPlayer player) {
            Animal best = null;
            double bestD = SEARCH * SEARCH;
            for (Entity e : level.entitiesForRendering()) {
                if (!(e instanceof Animal animal) || !animal.isAlive() || animal.isBaby() || animal.hasCustomName()
                        || this.skipped.contains(animal.getId()) || !meaty(animal)) {
                    continue;
                }
                double d = animal.distanceToSqr(player);
                if (d < bestD) {
                    bestD = d;
                    best = animal;
                }
            }
            return best;
        }

        private static boolean meaty(Animal animal) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).getPath();
            return switch (id) {
                case "cow", "pig", "sheep", "chicken", "rabbit", "mooshroom" -> true;
                default -> false;
            };
        }

        private @Nullable ItemEntity meatNear(ClientLevel level, LocalPlayer player) {
            ItemEntity best = null;
            double bestD = 12 * 12;
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(12))) {
                String id = Bag.id(item.getItem());
                if (!GoalPlan.RAW_MEAT.contains(id) && !id.equals("minecraft:leather")) {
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

        @Override
        @Nullable Trip trip() {
            return this.explore != null ? this.explore.trip() : this.trip;
        }

        @Override
        void resume() {
            this.nextPlan = 0;
            if (this.explore != null) {
                this.explore.resume();
            }
        }

        @Override
        void end() {
            super.end();
            if (this.explore != null) {
                this.explore.end();
            }
        }
    }

    /**
     * After a death: walks back to where it died and picks up what is still there, for at most {@link #TICKS}.
     */
    static final class RecoverStep extends WalkJobs.TripJob {
        static final int TICKS = 20 * 90;
        static final double RANGE = 10;
        private final GlobalPos where;
        private boolean there;
        private int ticks;
        private int picked;
        private @Nullable ItemEntity drop;

        RecoverStep(JelloAiEngine ai, JobSpec spec, GlobalPos where) {
            super(ai, spec);
            this.where = where;
            BlockPos p = where.pos();
            this.trip = new Trip(ai, (radius, column) -> Goals.near(p.getX(), p.getY(), p.getZ(), 2 + radius),
                    false, false, true, true).quiet();
        }

        int picked() {
            return this.picked;
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) {
                return Tick.RUNNING;
            }
            if (!level.dimension().equals(this.where.dimension())) {
                return Tick.failed(JelloText.t("ai.goal.thingsElsewhere", "Its things are in another dimension"));
            }
            if (!this.there) {
                Tick walk = this.walk();
                if (walk == null) {
                    this.there = true;
                    this.trip = null;
                    return Tick.RUNNING;
                }
                return walk.kind() == Kind.STUCK
                        ? Tick.failed(JelloText.t("ai.goal.cantGetBack", "Couldn't get back to where it died")) : walk;
            }
            if (++this.ticks > TICKS) {
                return Tick.DONE;
            }
            BlockPos centre = this.where.pos();
            ItemEntity drop = this.drop != null && this.drop.isAlive() ? this.drop : null;
            if (drop == null) {
                double bestD = Double.MAX_VALUE;
                for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(centre).inflate(RANGE))) {
                    double d = item.distanceToSqr(player);
                    if (d < bestD) {
                        bestD = d;
                        drop = item;
                    }
                }
                if (drop == null) {
                    return Tick.DONE;
                }
                this.drop = drop;
                if (this.trip != null) {
                    this.trip.stop();
                }
                BlockPos at = drop.blockPosition();
                this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), radius),
                        false, false, true, false).quiet();
            }
            Tick walk = this.walk();
            if (walk == null || walk.kind() == Kind.STUCK) {
                if (!drop.isAlive()) {
                    this.picked++;
                }
                this.drop = null;
                this.trip = null;
                return Tick.RUNNING;
            }
            if (!drop.isAlive()) {
                this.picked++;
                this.drop = null;
            }
            return walk.kind() == Kind.SAFETY ? walk : Tick.RUNNING;
        }

        @Override
        @Nullable Long goal() {
            BlockPos p = this.where.pos();
            return Pos.pack(p.getX(), p.getY(), p.getZ());
        }
    }
}
