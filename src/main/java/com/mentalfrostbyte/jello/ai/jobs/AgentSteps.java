package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Fighter;
import com.mentalfrostbyte.jello.ai.exec.Intent;
import com.mentalfrostbyte.jello.ai.exec.Turner;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The goal agent's own actions (CR-B5-AI-AGENT) that aren't already jobs: through a portal, a click on a block or
 * entity, placing a block, a fight, using the held item, a wait, and a chest trip for chosen items. Each ends with a
 * line for the agent ({@link #said}). Client thread.
 */
final class AgentSteps {
    private AgentSteps() {
    }

    /** What a step tells the agent when it ends, besides done or failed. */
    interface Says {
        @Nullable String said();
    }

    /** Puts {@code item} in the hand; null when that worked, else why not. */
    static @Nullable String hold(LocalPlayer player, @Nullable String item) {
        if (item == null || item.isBlank()) {
            return null;
        }
        String id = item.contains(":") ? item : "minecraft:" + item;
        if (Bag.id(player.getMainHandItem()).equals(id)) {
            return null;
        }
        int index = GoalSteps.find(player.getInventory(), id);
        if (index < 0) {
            return JelloText.t("ai.agent.notInBag", "No {0} in the bag", id);
        }
        return GoalSteps.hold(player, index) ? null : JelloText.t("ai.agent.cantHold", "Couldn't take {0} in hand", id);
    }

    /** Turns toward points a tick at a time, as the station jobs do. */
    static final class Looker {
        private final JelloAiEngine ai;
        private final Turner turner;
        private final Intent still = new Intent();
        private int ticks;

        Looker(JelloAiEngine ai) {
            this.ai = ai;
            this.turner = new Turner(ai.turning(), new Random());
        }

        /** True once it looks at {@code point} (or has tried long enough). */
        boolean at(LocalPlayer player, Vec3 point) {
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
            return Aim.off(this.turner.yaw(), this.turner.pitch(), yaw, pitch) < 5 || ++this.ticks > 16;
        }

        void reset() {
            this.ticks = 0;
        }
    }

    // ---- through a portal ----

    /** Walks into a nether or end portal and waits there until the dimension changes ({@link #crossed}). */
    static final class PortalStep extends WalkJobs.TripJob implements Says {
        static final int RADIUS = 96;
        static final int WAIT_TICKS = 20 * 15;
        static final int WALK_TICKS = 20 * 60 * 4;
        private final @Nullable BlockPos asked;
        private @Nullable BlockPos portal;
        private final ResourceKey<Level> from;
        private int inside;
        private int ticks;
        private int pushes;
        private boolean crossed;
        private int settled;
        static final int SETTLE_TICKS = 40;
        private @Nullable String said;

        PortalStep(JelloAiEngine ai, JobSpec spec, @Nullable BlockPos asked) {
            super(ai, spec);
            this.asked = asked;
            ClientLevel level = Minecraft.getInstance().level;
            this.from = level != null ? level.dimension() : Level.OVERWORLD;
        }

        private boolean loadedAround(ClientLevel level, LocalPlayer player) {
            // The planner's own copy of the blocks, not just the game's chunks: it fills a few sections a tick.
            com.mentalfrostbyte.jello.ai.world.NavGrid grid = com.mentalfrostbyte.jello.ai.world.McNavWorld.get().grid();
            int cx = player.blockPosition().getX() >> 4;
            int cy = player.blockPosition().getY() >> 4;
            int cz = player.blockPosition().getZ() >> 4;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (!level.getChunkSource().hasChunk(cx + dx, cz + dz)) {
                        return false;
                    }
                    for (int dy = -1; dy <= 1; dy++) {
                        int sy = cy + dy;
                        if (sy << 4 >= grid.minY() && sy << 4 < grid.maxY() && grid.section(cx + dx, sy, cz + dz) == null) {
                            return false;
                        }
                    }
                }
            }
            return true;
        }

        /** The dimension changed under it: done. */
        void crossed(LocalPlayer player) {
            this.crossed = true;
            this.said = JelloText.t("ai.agent.crossed", "Went through: now in the {0} at {1}",
                    GoalSight.dim(player.level().dimension().identifier().getPath()), GoalSight.xyz(player.blockPosition()));
        }

        @Override
        public @Nullable String said() {
            return this.said;
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (this.crossed || level != null && !level.dimension().equals(this.from)) {
                if (!this.crossed && player != null) {
                    this.crossed(player);
                }
                // A few seconds on the far side, and the chunks around loaded, before the next step plans a way there.
                if (++this.settled < SETTLE_TICKS || player != null && level != null && !this.loadedAround(level, player)
                        && this.settled < SETTLE_TICKS * 5) {
                    return Tick.RUNNING;
                }
                return Tick.DONE;
            }
            if (player == null || level == null) {
                return Tick.RUNNING;
            }
            if (this.portal == null) {
                this.portal = this.nearest(level, player);
                if (this.portal == null) {
                    return Tick.failed(JelloText.t("ai.agent.noPortal", "No portal within {0} blocks", RADIUS));
                }
                BlockPos p = this.portal;
                this.trip = new Trip(this.ai, (radius, column) -> radius == 0 ? Goals.block(p.getX(), p.getY(), p.getZ())
                        : Goals.near(p.getX(), p.getY(), p.getZ(), radius), false, false, true, false).quiet();
            }
            BlockState feet = level.getBlockState(player.blockPosition());
            if (feet.is(Blocks.NETHER_PORTAL) || feet.is(Blocks.END_PORTAL)) {
                if (this.trip != null) {
                    this.trip.stop();
                    this.trip = null;
                }
                this.ai.executor().stop();
                this.ai.executor().input().release();
                if (++this.inside > WAIT_TICKS) {
                    return Tick.failed(JelloText.t("ai.agent.portalNothing", "Stood in the portal, but nothing happened"));
                }
                return Tick.RUNNING;
            }
            this.inside = 0;
            if (++this.ticks > WALK_TICKS) {
                return Tick.failed(JelloText.t("ai.agent.portalFar", "Couldn't get into the portal"));
            }
            if (this.trip == null) {
                this.portal = null;
                return Tick.RUNNING;
            }
            Tick walk = this.walk();
            if (walk == null || walk.kind() == Kind.STUCK) {
                // Beside it, or no path into the frame itself: step in by hand.
                BlockPos p = java.util.Objects.requireNonNull(this.portal);
                Vec3 to = Vec3.atBottomCenterOf(p);
                if (player.position().distanceTo(to) > 3.5 || ++this.pushes > 60) {
                    if (walk != null && this.pushes > 60) {
                        return Tick.failed(JelloText.t("ai.agent.portalFar", "Couldn't get into the portal"));
                    }
                    this.trip.replan();
                    return Tick.RUNNING;
                }
                Intent go = new Intent();
                float yaw = Aim.yaw(to.x - player.getX(), to.z - player.getZ());
                go.moveYaw = yaw;
                this.ai.executor().input().drive(player, go, yaw, 10);
                return Tick.RUNNING;
            }
            return walk;
        }

        private @Nullable BlockPos nearest(ClientLevel level, LocalPlayer player) {
            if (this.asked != null) {
                return this.asked;
            }
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (String found : GoalSight.find(level, player.blockPosition(),
                    Set.of("minecraft:nether_portal", "minecraft:end_portal"), RADIUS, 40)) {
                String[] w = found.split(" ");
                BlockPos p = new BlockPos(Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4]));
                // The lowest block of a column: the one a player walks into.
                while (level.getBlockState(p.below()).is(level.getBlockState(p).getBlock())) {
                    p = p.below();
                }
                double d = p.distSqr(player.blockPosition());
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
            return best;
        }

        @Override
        void end() {
            super.end();
            this.ai.executor().input().release();
        }

        @Override
        @Nullable Long goal() {
            BlockPos p = this.portal;
            return p == null ? null : Pos.pack(p.getX(), p.getY(), p.getZ());
        }
    }

    // ---- a click on a block or an entity, or a block put down ----

    static final class UseStep extends WalkJobs.TripJob implements Says {
        enum What {
            BLOCK, ENTITY, PLACE
        }

        static final int TICKS = 20 * 60 * 3;
        private final What what;
        private final @Nullable BlockPos pos;
        private final int entity;
        private final @Nullable String item;
        private final Looker looker;
        private int ticks;
        private int after = -1;
        private int replans;
        private @Nullable String said;

        UseStep(JelloAiEngine ai, JobSpec spec, What what, @Nullable BlockPos pos, int entity, @Nullable String item) {
            super(ai, spec);
            this.what = what;
            this.pos = pos;
            this.entity = entity;
            this.item = item;
            this.looker = new Looker(ai);
        }

        @Override
        public @Nullable String said() {
            return this.said;
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null || mc.gameMode == null) {
                return Tick.RUNNING;
            }
            if (this.after >= 0) {
                if (++this.after > 8) {
                    this.said = this.result(mc, level);
                    return Tick.DONE;
                }
                return Tick.RUNNING;
            }
            if (++this.ticks > TICKS) {
                return Tick.failed(JelloText.t("ai.agent.cantReach", "Couldn't get within reach"));
            }
            Entity target = this.what == What.ENTITY ? level.getEntity(this.entity) : null;
            if (this.what == What.ENTITY && (target == null || !target.isAlive())) {
                return Tick.failed(JelloText.t("ai.agent.gone", "That entity isn't there any more"));
            }
            Vec3 point = target != null ? target.getBoundingBox().getCenter() : Vec3.atCenterOf(java.util.Objects.requireNonNull(this.pos));
            double reach = 4.2;
            if (player.getEyePosition().distanceTo(point) > reach) {
                if (this.trip == null) {
                    BlockPos at = target != null ? target.blockPosition() : java.util.Objects.requireNonNull(this.pos);
                    this.trip = new Trip(this.ai, (radius, column) -> Goals.reach(at.getX(), at.getY(), at.getZ(), 3.5),
                            false, false, true, false).quiet();
                }
                Tick walk = this.walk();
                if (walk == null || walk.kind() == Kind.STUCK) {
                    this.trip = null;
                    if (++this.replans > 4) {
                        return Tick.failed(JelloText.t("ai.agent.cantReach", "Couldn't get within reach"));
                    }
                    return Tick.RUNNING;
                }
                if (target != null && this.ticks % 40 == 0) {
                    this.trip = null;
                }
                return walk;
            }
            if (this.trip != null) {
                this.trip.stop();
                this.trip = null;
            }
            String held = hold(player, this.item);
            if (held != null) {
                return Tick.failed(held);
            }
            BlockHitResult hit = null;
            if (this.what == What.PLACE) {
                hit = this.against(level, java.util.Objects.requireNonNull(this.pos));
                if (hit == null) {
                    return Tick.failed(JelloText.t("ai.agent.nothingAgainst", "Nothing to place it against"));
                }
                point = hit.getLocation();
            }
            if (!this.looker.at(player, point)) {
                return Tick.RUNNING;
            }
            if (target != null) {
                mc.gameMode.interact(player, target, new EntityHitResult(target, point), InteractionHand.MAIN_HAND);
            } else {
                if (hit == null) {
                    BlockPos p = java.util.Objects.requireNonNull(this.pos);
                    Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(p)));
                    hit = new BlockHitResult(Vec3.atCenterOf(p).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5)), face, p, false);
                }
                mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
            }
            player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
            this.after = 0;
            return Tick.RUNNING;
        }

        /** The face of a solid neighbour of {@code pos} to click so a block goes into {@code pos}. */
        private @Nullable BlockHitResult against(ClientLevel level, BlockPos pos) {
            for (Direction d : Direction.values()) {
                BlockPos n = pos.relative(d);
                BlockState s = level.getBlockState(n);
                if (!s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty()) {
                    Direction face = d.getOpposite();
                    Vec3 at = Vec3.atCenterOf(n).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
                    return new BlockHitResult(at, face, n, false);
                }
            }
            return null;
        }

        private String result(Minecraft mc, ClientLevel level) {
            LocalPlayer player = java.util.Objects.requireNonNull(mc.player);
            if (player.containerMenu != player.inventoryMenu) {
                return JelloText.t("ai.agent.opened", "Opened: {0}", GoalSight.screenTitle(mc));
            }
            if (this.pos != null) {
                return JelloText.t("ai.agent.blockNow", "The block there is now {0}", GoalSight.id(level.getBlockState(this.pos).getBlock()));
            }
            return JelloText.t("ai.agent.clicked", "Clicked it");
        }

        @Override
        @Nullable Long goal() {
            BlockPos p = this.pos;
            return p == null ? null : Pos.pack(p.getX(), p.getY(), p.getZ());
        }

        @Override
        void end() {
            super.end();
            this.ai.executor().input().release();
        }
    }

    // ---- a fight ----

    /** Kills {@code count} mobs: the numbered one first, then the nearest of its type. Never a player. */
    static final class AttackStep extends WalkJobs.TripJob implements Says {
        static final int GIVE_UP_TICKS = 20 * 60 * 4;
        static final int LOOT_TICKS = 100;
        private final int first;
        private @Nullable String type;
        private final int count;
        private @Nullable Mob prey;
        private int kills;
        private int ticks;
        private int loot = -1;
        private @Nullable BlockPos lootAt;
        private int nextPlan;

        AttackStep(JelloAiEngine ai, JobSpec spec, int entity, @Nullable String type, int count) {
            super(ai, spec);
            this.first = entity;
            this.type = type == null ? null : type.contains(":") ? type : "minecraft:" + type;
            this.count = Math.max(1, Math.min(64, count));
        }

        @Override
        public @Nullable String said() {
            return JelloText.t("ai.agent.killed", "Killed {0}", this.kills);
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            ClientLevel level = mc.level;
            if (player == null || level == null) {
                return Tick.RUNNING;
            }
            if (++this.ticks > GIVE_UP_TICKS) {
                return this.kills > 0 ? Tick.DONE : Tick.failed(JelloText.t("ai.agent.noKill", "Couldn't get to one"));
            }
            if (this.loot >= 0) {
                // Picks up what dropped.
                if (++this.loot > LOOT_TICKS) {
                    this.loot = -1;
                    this.trip = null;
                    return this.kills >= this.count ? Tick.DONE : Tick.RUNNING;
                }
                ItemEntity drop = this.dropNear(level, player);
                if (drop == null) {
                    this.loot = -1;
                    this.trip = null;
                    return this.kills >= this.count ? Tick.DONE : Tick.RUNNING;
                }
                this.walkTo(drop.blockPosition(), 0);
                Tick walk = this.walk();
                return walk == null || walk.kind() == Kind.STUCK ? Tick.RUNNING : walk;
            }
            Mob prey = this.prey;
            if (prey != null && !prey.isAlive()) {
                this.kills++;
                this.lootAt = prey.blockPosition();
                this.prey = null;
                this.loot = 0;
                this.trip = null;
                return Tick.RUNNING;
            }
            if (prey == null) {
                prey = this.pick(level, player);
                this.prey = prey;
                if (prey == null) {
                    return this.kills > 0 ? Tick.DONE : Tick.failed(JelloText.t("ai.agent.noneToFight", "None of those nearby"));
                }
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
            this.walkTo(prey.blockPosition(), 1);
            Tick walk = this.walk();
            if (walk == null) {
                return Tick.RUNNING;
            }
            if (walk.kind() == Kind.STUCK) {
                this.prey = null;
                this.trip = null;
                return Tick.RUNNING;
            }
            return walk;
        }

        private void walkTo(BlockPos at, int near) {
            if (this.trip == null || --this.nextPlan <= 0) {
                if (this.trip != null) {
                    this.trip.stop();
                }
                this.nextPlan = 20;
                this.trip = new Trip(this.ai, (radius, column) -> Goals.near(at.getX(), at.getY(), at.getZ(), near + radius),
                        false, false, false, false).quiet();
            }
        }

        private @Nullable Mob pick(ClientLevel level, LocalPlayer player) {
            if (this.kills == 0 && this.first > 0 && level.getEntity(this.first) instanceof Mob mob && mob.isAlive()) {
                if (this.type == null) {
                    this.type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
                }
                return mob;
            }
            if (this.type == null) {
                return null;
            }
            Mob best = null;
            double bestD = 48 * 48;
            for (Entity e : level.entitiesForRendering()) {
                if (!(e instanceof Mob mob) || e instanceof Player || !mob.isAlive() || mob.hasCustomName()
                        || !BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString().equals(this.type)) {
                    continue;
                }
                double d = mob.distanceToSqr(player);
                if (d < bestD) {
                    bestD = d;
                    best = mob;
                }
            }
            return best;
        }

        private @Nullable ItemEntity dropNear(ClientLevel level, LocalPlayer player) {
            BlockPos at = this.lootAt != null ? this.lootAt : player.blockPosition();
            ItemEntity best = null;
            double bestD = Double.MAX_VALUE;
            for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(6))) {
                double d = item.distanceToSqr(player);
                if (d < bestD) {
                    bestD = d;
                    best = item;
                }
            }
            return best;
        }

        @Override
        void resume() {
            this.nextPlan = 0;
        }
    }

    // ---- the held item, and waiting ----

    /** Uses the held item on the air and keeps it in use (eating, drinking, a bow) until it is done. */
    static final class UseItemStep extends Job implements Says {
        static final int MOST = 80;
        private final @Nullable String item;
        private int ticks;
        private boolean started;
        private @Nullable String said;

        @Override
        com.mentalfrostbyte.jello.ai.api.RouteView route() {
            return com.mentalfrostbyte.jello.ai.api.RouteView.NONE;
        }

        UseItemStep(JelloAiEngine ai, JobSpec spec, @Nullable String item) {
            super(ai, spec);
            this.item = item;
        }

        @Override
        public @Nullable String said() {
            return this.said;
        }

        @Override
        Tick tick() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.gameMode == null) {
                return Tick.RUNNING;
            }
            if (!this.started) {
                String held = hold(player, this.item);
                if (held != null) {
                    return Tick.failed(held);
                }
                this.ai.executor().stop();
                ItemStack before = player.getMainHandItem().copy();
                mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                this.started = true;
                this.said = JelloText.t("ai.agent.used", "Used {0}", GoalSight.stack(before));
                return Tick.RUNNING;
            }
            ++this.ticks;
            if (player.isUsingItem() && this.ticks < MOST) {
                mc.options.keyUse.setDown(true);
                return Tick.RUNNING;
            }
            mc.options.keyUse.setDown(false);
            return Tick.DONE;
        }

        @Override
        void end() {
            super.end();
            Minecraft.getInstance().options.keyUse.setDown(false);
        }
    }

    static final class WaitStep extends Job {
        private int left;

        @Override
        com.mentalfrostbyte.jello.ai.api.RouteView route() {
            return com.mentalfrostbyte.jello.ai.api.RouteView.NONE;
        }

        WaitStep(JelloAiEngine ai, JobSpec spec, int seconds) {
            super(ai, spec);
            this.left = Math.max(1, Math.min(120, seconds)) * 20;
        }

        @Override
        Tick tick() {
            this.ai.executor().stop();
            return --this.left <= 0 ? Tick.DONE : Tick.RUNNING;
        }
    }

    // ---- a chest trip for chosen items ----

    static final class ChestStep extends Job implements Says {
        private final ChestTrip chest;
        private final boolean taking;

        @Override
        com.mentalfrostbyte.jello.ai.api.RouteView route() {
            return com.mentalfrostbyte.jello.ai.api.RouteView.NONE;
        }

        ChestStep(JelloAiEngine ai, JobSpec spec, JobSpec.Place place, boolean taking, List<String> items) {
            super(ai, spec);
            this.taking = taking;
            Set<String> ids = new java.util.HashSet<>();
            for (String id : items) {
                ids.add(id.contains(":") ? id : "minecraft:" + id);
            }
            Predicate<ItemStack> named = s -> ids.isEmpty() || ids.contains(Bag.id(s));
            if (taking) {
                this.chest = ChestTrip.take(ai, place, named);
            } else {
                this.chest = new ChestTrip(ai, place, ids.isEmpty() ? Bag::keeps : s -> !ids.contains(Bag.id(s)));
            }
        }

        @Override
        public @Nullable String said() {
            return this.taking ? JelloText.t("ai.agent.took", "Took {0} stacks", this.chest.moved())
                    : JelloText.t("ai.agent.put", "Put {0} stacks in", this.chest.moved());
        }

        @Override
        Tick tick() {
            return switch (this.chest.tick()) {
                case DONE -> Tick.DONE;
                case FAILED -> Tick.failed(this.chest.failure() != null ? this.chest.failure()
                        : JelloText.t("ai.stash.failed", "Stash failed"));
                default -> Tick.RUNNING;
            };
        }

        @Override
        @Nullable Trip trip() {
            return this.chest.trip();
        }

        @Override
        void resume() {
            this.chest.trip().replan();
        }

        @Override
        void end() {
            super.end();
            this.chest.stop();
        }
    }
}
