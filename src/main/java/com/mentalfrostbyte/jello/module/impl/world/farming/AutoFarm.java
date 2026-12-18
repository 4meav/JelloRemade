package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.farming.dev.FarmDevCheck;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Harvests mature crops around the player, replants them from the inventory and optionally bonemeals, tills and picks
 * up the drops (new Meteor-parity module; Sigma had none). {@link Crops} has the harvest rules.
 * <ul>
 *   <li>Instant breaks and every use go through {@code MultiPlayerGameMode} ({@code startDestroyBlock},
 *   {@code useItemOn}), which owns the 26.x block-prediction sequence numbers. Everything is aimed with
 *   {@code RotationService} in the Motion pre event and done after the movement packet ({@link EventMotion#attackPost}),
 *   so the server sees the rotation first.</li>
 *   <li>Crops that need several ticks to break (melons and pumpkins without a fast axe, cactus, cocoa by hand, bamboo
 *   without a sword) are mined with the same START/STOP player-action packets vanilla sends, counting the progress
 *   here. The game mode is not used for them because {@code Minecraft.continueAttack} aborts its block every tick the
 *   attack key is up; its {@code stopDestroyBlock} does nothing while the game mode itself is not destroying, so no
 *   mixin is needed.</li>
 *   <li>Replanting remembers what was harvested where (and the side of the log for cocoa) and plants the same seed;
 *   empty farmland nobody remembers gets the first seed the player has. Nether wart is replanted only where it grew
 *   or next to other wart, so soul sand outside farms is left alone.</li>
 *   <li>Mode "Baritone" hands everything to Baritone's farm process ({@code PathingService.farm}).</li>
 * </ul>
 */
public class AutoFarm extends Module {
    private static final int REMEMBER_TICKS = 1200;
    private static final int IGNORE_TICKS = 200;
    private static final int WALK_TIMEOUT_TICKS = 100;
    private static final int GOTO_INTERVAL_TICKS = 20;

    private final ModeSetting mode;
    private final NumberSetting<Float> range;
    private final NumberSetting<Float> actionsPerTick;
    private final BooleanSetting rotate;
    private final BlockListSetting crops;
    private final BooleanSetting harvest;
    private final BooleanSetting replant;
    private final BooleanSetting bonemeal;
    private final BooleanSetting till;
    private final BooleanSetting autoTool;
    private final BooleanSetting useInventory;
    private final ModeSetting collect;
    private final NumberSetting<Float> baritoneRange;

    private final FarmUtil.SlotKeeper slots = new FarmUtil.SlotKeeper();
    /** Crop position → what grew there, for replanting. */
    private final Map<BlockPos, Planted> planted = new HashMap<>();
    /** Positions given up on (a multi-tick break that never finished), until the stored game time. */
    private final Map<BlockPos, Long> ignored = new HashMap<>();

    private @Nullable BlockPos breaking;
    private Direction breakingFace = Direction.UP;
    private float breakingProgress;
    private int breakingTicks;
    private int breakingLimit;

    private @Nullable ItemEntity walkTarget;
    private int walkTicks;
    private @Nullable GotoHandle collectHandle;
    private long lastGotoTick;
    private boolean baritoneFarming;

    private enum Kind {
        HARVEST,
        TILL,
        PLANT,
        BONEMEAL
    }

    /** {@code item} null = whatever is in hand. {@code planted} is recorded when the action is a harvest. */
    private record Action(Kind kind, BlockPos pos, BlockHitResult hit, double distance, @Nullable Predicate<ItemStack> item,
                          Crops.@Nullable Harvest harvest, @Nullable Planted planted) {
    }

    private record Planted(Block crop, @Nullable Direction cocoaLog, long until) {
    }

    public AutoFarm() {
        super(ModuleCategory.WORLD, "AutoFarm", "Harvests and replants crops around you");
        this.registerSetting(this.mode = new ModeSetting("Mode", "Jello farms within reach; Baritone walks the whole farm", 0, "Jello", "Baritone"));
        this.registerSetting(this.range = new NumberSetting<>("Range", "Reach for harvesting and planting", 4.5F, 1.0F, 6.0F, 0.5F));
        this.registerSetting(this.actionsPerTick = new NumberSetting<>("Actions per tick", "Blocks handled each tick", 2.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Faces each block server-side before using it", true));
        this.registerSetting(this.crops = new BlockListSetting("Crops", "Crops to farm", Crops.defaults()));
        this.registerSetting(this.harvest = new BooleanSetting("Harvest", "Breaks or picks mature crops", true));
        this.registerSetting(this.replant = new BooleanSetting("Replant", "Plants seeds on empty farmland and harvested spots", true));
        this.registerSetting(this.bonemeal = new BooleanSetting("Bonemeal", "Uses bone meal on growing crops", false));
        this.registerSetting(this.till = new BooleanSetting("Till", "Hoes dirt and grass near water into farmland", false));
        this.registerSetting(this.autoTool = new BooleanSetting("Auto tool", "Picks an axe for melons, a sword for bamboo...", true));
        this.registerSetting(this.useInventory = new BooleanSetting("Use inventory", "Takes seeds and tools from the inventory, not just the hotbar", true));
        this.registerSetting(this.collect = new ModeSetting("Collect items", "Walks to dropped crops when idle", 0, "Off", "Walk", "Baritone"));
        this.registerSetting(this.baritoneRange = new NumberSetting<>("Baritone range", "Farm radius for Baritone mode (0 = unlimited)", 32.0F, 0.0F, 256.0F, 8.0F));
        this.baritoneRange.setHidden(() -> !this.isBaritoneMode());
        for (var setting : List.of(this.range, this.actionsPerTick, this.rotate, this.crops, this.harvest, this.replant, this.bonemeal,
                this.till, this.autoTool, this.useInventory, this.collect)) {
            setting.setHidden(this::isBaritoneMode);
        }

        FarmDevCheck.register(); // TODO(release-remove): dev harness, inert unless SIGMA_FARM_TEST is set in a dev launch.
    }

    private boolean isBaritoneMode() {
        return "Baritone".equals(this.mode.getCurrentValue());
    }

    @Override
    public void onEnable() {
        if (this.isBaritoneMode()) {
            this.startBaritoneFarm();
        }
    }

    @Override
    public void onDisable() {
        this.stopBreaking();
        this.stopBaritoneFarm();
        this.stopCollecting();
        this.slots.restore();
        this.planted.clear();
        this.ignored.clear();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!event.isPre() || player == null || level == null || mc.gameMode == null) {
            return;
        }

        if (this.isBaritoneMode()) {
            this.stopBreaking();
            this.stopCollecting();
            if (!this.baritoneFarming) {
                this.startBaritoneFarm();
            }
            return;
        } else if (this.baritoneFarming) {
            this.stopBaritoneFarm();
        }

        if (mc.gameMode.getPlayerMode() == GameType.SPECTATOR || player.isSleeping()) {
            this.stopBreaking();
            return;
        }

        long now = level.getGameTime();
        this.planted.values().removeIf(entry -> entry.until() < now);
        this.ignored.values().removeIf(until -> until < now);

        if (this.breaking != null && this.continueBreaking(event, player, level, now)) {
            this.stopCollecting();
            return;
        }

        List<Action> actions = this.plan(player, level, now);
        if (actions.isEmpty()) {
            this.slots.idle();
            this.collect(player, level, now);
            return;
        }

        this.stopCollecting();
        int budget = Math.max(1, Math.round(this.actionsPerTick.getCurrentValue()));
        List<Action> batch = actions.subList(0, Math.min(budget, actions.size()));
        if (this.rotate.getCurrentValue()) {
            FarmUtil.aim(event, batch.getFirst().hit().getLocation());
        }
        List<Action> run = List.copyOf(batch);
        event.attackPost(() -> this.perform(run, level, now));
    }

    /** Steers toward the drop chosen by "Collect items" (Walk). */
    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        LocalPlayer player = mc.player;
        ItemEntity target = this.walkTarget;
        if (player == null || target == null) {
            return;
        }
        if (!target.isAlive() || ++this.walkTicks > WALK_TIMEOUT_TICKS || horizontalDistance(player.position(), target.position()) < 0.35) {
            this.walkTarget = null;
            return;
        }

        double dx = target.getX() - player.getX();
        double dz = target.getZ() - player.getZ();
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float delta = Mth.wrapDegrees(targetYaw - player.getYRot()) * Mth.DEG_TO_RAD;
        event.forward = Mth.cos(delta);
        event.strafe = -Mth.sin(delta);
        event.jumping = event.jumping || player.horizontalCollision && player.onGround();
    }

    // -------------------------------------------------------------------------------------------------------------
    // Planning

    private List<Action> plan(LocalPlayer player, ClientLevel level, long now) {
        boolean useInventory = this.useInventory.getCurrentValue();
        boolean doHarvest = this.harvest.getCurrentValue();
        boolean doReplant = this.replant.getCurrentValue();
        boolean doBonemeal = this.bonemeal.getCurrentValue() && FarmUtil.has(stack -> stack.is(Items.BONE_MEAL), useInventory);
        Map<Block, Boolean> seedStock = new HashMap<>();
        Predicate<Block> hasSeed = crop -> seedStock.computeIfAbsent(crop, key -> {
            Item seed = Crops.SEEDS.get(key);
            return seed != null && this.isListed(key) && FarmUtil.has(stack -> stack.is(seed), useInventory);
        });
        boolean doTill = this.till.getCurrentValue() && FarmUtil.has(stack -> stack.is(ItemTags.HOES), useInventory)
                && Crops.SEEDS.keySet().stream().anyMatch(crop -> crop != Blocks.NETHER_WART && crop != Blocks.COCOA && hasSeed.test(crop));

        Vec3 eye = player.getEyePosition();
        double reach = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
        int radius = (int) Math.ceil(reach);
        BlockPos center = BlockPos.containing(eye);
        List<Action> actions = new ArrayList<>();

        for (BlockPos cursor : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            double distance = Vec3.atCenterOf(cursor).distanceToSqr(eye);
            if (distance > reach * reach || !player.isWithinBlockInteractionRange(cursor, 0.0) || this.ignored.containsKey(cursor)) {
                continue;
            }

            BlockState state = level.getBlockState(cursor);
            if (state.isAir()) {
                Planted remembered = doReplant && !this.planted.isEmpty() ? this.planted.get(cursor) : null;
                if (remembered != null && remembered.cocoaLog() != null) {
                    this.planCocoa(level, cursor.immutable(), remembered.cocoaLog(), distance, hasSeed, actions);
                }
                continue;
            }

            if (doHarvest) {
                Crops.Harvest harvest = Crops.harvest(level, cursor, state);
                if (harvest != null && this.isListed(state.getBlock())) {
                    BlockPos pos = cursor.immutable();
                    Direction face = FarmUtil.faceToward(pos);
                    BlockHitResult hit = new BlockHitResult(FarmUtil.faceCenter(pos, face), face, pos, false);
                    actions.add(new Action(Kind.HARVEST, pos, hit, distance, null, harvest, this.replantInfo(level, pos, state, now)));
                    continue;
                }
            }

            if (doReplant && level.getBlockState(cursor.above()).isAir()) {
                Block crop = this.seedFor(level, cursor, state, hasSeed);
                if (crop != null) {
                    BlockPos pos = cursor.immutable();
                    Item seed = Crops.SEEDS.get(crop);
                    BlockHitResult hit = new BlockHitResult(FarmUtil.faceCenter(pos, Direction.UP), Direction.UP, pos, false);
                    actions.add(new Action(Kind.PLANT, pos, hit, distance, stack -> stack.is(seed), null, null));
                    continue;
                }
            }

            if (doTill && this.isTillable(level, cursor, state)) {
                BlockPos pos = cursor.immutable();
                BlockHitResult hit = new BlockHitResult(FarmUtil.faceCenter(pos, Direction.UP), Direction.UP, pos, false);
                actions.add(new Action(Kind.TILL, pos, hit, distance, stack -> stack.is(ItemTags.HOES), null, null));
                continue;
            }

            if (doBonemeal && this.isListed(state.getBlock()) && Crops.bonemealTarget(level, cursor, state)) {
                BlockPos pos = cursor.immutable();
                Direction face = FarmUtil.faceToward(pos);
                BlockHitResult hit = new BlockHitResult(FarmUtil.faceCenter(pos, face), face, pos, false);
                actions.add(new Action(Kind.BONEMEAL, pos, hit, distance, stack -> stack.is(Items.BONE_MEAL), null, null));
            }
        }

        actions.sort(Comparator.comparingInt((Action action) -> action.kind().ordinal()).thenComparingDouble(Action::distance));
        return actions;
    }

    private boolean isListed(Block block) {
        for (Block alias : Crops.aliases(block)) {
            if (this.crops.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    /** What to remember for replanting after harvesting {@code state} at {@code pos}; null if it needs no replant. */
    private @Nullable Planted replantInfo(ClientLevel level, BlockPos pos, BlockState state, long now) {
        Block crop = Crops.cropOf(state.getBlock());
        if (!Crops.SEEDS.containsKey(crop)) {
            return null;
        }
        Direction log = crop == Blocks.COCOA ? state.getValue(CocoaBlock.FACING) : null;
        return new Planted(crop, log, now + REMEMBER_TICKS);
    }

    /** Crop to sow on the support block {@code ground} (farmland or soul sand) with air above, or null. */
    private @Nullable Block seedFor(ClientLevel level, BlockPos ground, BlockState state, Predicate<Block> hasSeed) {
        BlockPos above = ground.above();
        Planted remembered = this.planted.get(above);
        if (state.getBlock() instanceof FarmlandBlock) {
            if (remembered != null && remembered.crop() != Blocks.NETHER_WART && remembered.crop() != Blocks.COCOA && hasSeed.test(remembered.crop())) {
                return remembered.crop();
            }
            for (Block crop : Crops.SEEDS.keySet()) {
                if (crop != Blocks.NETHER_WART && crop != Blocks.COCOA && hasSeed.test(crop)) {
                    return crop;
                }
            }
        } else if (state.is(BlockTags.SUPPORTS_NETHER_WART) && hasSeed.test(Blocks.NETHER_WART)) {
            boolean wartFarm = remembered != null && remembered.crop() == Blocks.NETHER_WART;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                wartFarm |= level.getBlockState(above.relative(side)).is(Blocks.NETHER_WART);
            }
            return wartFarm ? Blocks.NETHER_WART : null;
        }
        return null;
    }

    /** Cocoa is replanted only where it was harvested: on the same side of the same log. */
    private void planCocoa(ClientLevel level, BlockPos pos, Direction toLog, double distance, Predicate<Block> hasSeed, List<Action> actions) {
        if (!hasSeed.test(Blocks.COCOA)) {
            return;
        }
        BlockPos log = pos.relative(toLog);
        if (level.getBlockState(log).is(BlockTags.SUPPORTS_COCOA)) {
            Direction face = toLog.getOpposite();
            BlockHitResult hit = new BlockHitResult(FarmUtil.faceCenter(log, face), face, log, false);
            actions.add(new Action(Kind.PLANT, pos, hit, distance, stack -> stack.is(Items.COCOA_BEANS), null, null));
        }
    }

    /** Dirt, grass or path with air above and water within farmland's hydration range (4 blocks, same level or one up). */
    private boolean isTillable(ClientLevel level, BlockPos pos, BlockState state) {
        if (!state.is(Blocks.GRASS_BLOCK) && !state.is(Blocks.DIRT) && !state.is(Blocks.DIRT_PATH) || !level.getBlockState(pos.above()).isAir()) {
            return false;
        }
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-4, 0, -4), pos.offset(4, 1, 4))) {
            if (level.getFluidState(near).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Doing

    private void perform(List<Action> actions, ClientLevel level, long now) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.level != level) {
            return;
        }

        boolean useInventory = this.useInventory.getCurrentValue();
        for (Action action : actions) {
            if (action.item() != null && !FarmUtil.hold(action.item(), useInventory, this.slots)) {
                return; // e.g. the seed has to come from the inventory while a container is open
            }

            switch (action.kind()) {
                case HARVEST -> {
                    if (action.harvest() == Crops.Harvest.USE) {
                        FarmUtil.useOn(action.hit());
                    } else if (!this.breakBlock(player, level, action, now)) {
                        return; // a multi-tick break started; it gets the next ticks to itself
                    }
                }
                case PLANT, TILL, BONEMEAL -> FarmUtil.useOn(action.hit());
            }
        }
    }

    /** Breaks a harvest target; true when it broke at once, false when a multi-tick break started (or nothing happened). */
    private boolean breakBlock(LocalPlayer player, ClientLevel level, Action action, long now) {
        BlockPos pos = action.pos();
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return true;
        }
        if (this.autoTool.getCurrentValue() && !player.getAbilities().instabuild && state.getDestroyProgress(player, level, pos) < 1.0F) {
            FarmUtil.holdBestTool(state, this.useInventory.getCurrentValue(), this.slots);
        }

        if (action.planted() != null) {
            this.planted.put(pos, action.planted());
        }
        Direction face = action.hit().getDirection();
        float progress = state.getDestroyProgress(player, level, pos);
        if (player.getAbilities().instabuild || progress >= 1.0F) {
            mc.gameMode.startDestroyBlock(pos, face);
            FarmUtil.swingAttack();
            return true;
        }

        // Multi-tick: vanilla's packets, progress counted here (see the class comment).
        player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face));
        FarmUtil.swingAttack();
        this.breaking = pos;
        this.breakingFace = face;
        this.breakingProgress = 0.0F;
        this.breakingTicks = 0;
        this.breakingLimit = (int) Math.ceil(1.0F / Math.max(progress, 0.001F)) * 2 + 20;
        return false;
    }

    /** Keeps mining {@link #breaking}; false once it is gone, out of reach or given up (then the tick plans anew). */
    private boolean continueBreaking(EventMotion event, LocalPlayer player, ClientLevel level, long now) {
        BlockPos pos = this.breaking;
        BlockState state = level.getBlockState(pos);
        boolean target = !state.isAir() && Crops.harvest(level, pos, state) == Crops.Harvest.BREAK
                && player.isWithinBlockInteractionRange(pos, 0.0)
                && Vec3.atCenterOf(pos).distanceToSqr(player.getEyePosition()) <= Mth.square(this.range.getCurrentValue());
        if (!target) {
            this.stopBreaking();
            return false;
        }

        if (++this.breakingTicks > this.breakingLimit) {
            this.ignored.put(pos, now + IGNORE_TICKS);
            this.stopBreaking();
            return false;
        }

        // Same accounting as MultiPlayerGameMode.continueDestroyBlock: progress with the held item, STOP at 1.
        this.breakingProgress += state.getDestroyProgress(player, level, pos);
        boolean done = this.breakingProgress >= 1.0F;
        level.destroyBlockProgress(player.getId(), pos, done ? -1 : (int) (this.breakingProgress * 10.0F));

        Direction face = this.breakingFace;
        if (this.rotate.getCurrentValue()) {
            FarmUtil.aim(event, FarmUtil.faceCenter(pos, face));
        }
        if (done) {
            this.breaking = null;
        }
        event.attackPost(() -> {
            LocalPlayer self = mc.player;
            if (self == null || mc.gameMode == null) {
                return;
            }
            FarmUtil.swingAttack();
            if (done) {
                self.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, pos, face));
                mc.gameMode.destroyBlock(pos); // client-side prediction, as vanilla does
            }
        });
        return true;
    }

    /** Drops an unfinished multi-tick break: tells the server, like vanilla's {@code stopDestroyBlock}, and clears the cracks. */
    private void stopBreaking() {
        BlockPos pos = this.breaking;
        this.breaking = null;
        LocalPlayer player = mc.player;
        if (pos != null && player != null && mc.level != null) {
            player.connection.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, pos, this.breakingFace));
            mc.level.destroyBlockProgress(player.getId(), pos, -1);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Collecting

    private void collect(LocalPlayer player, ClientLevel level, long now) {
        String collectMode = this.collect.getCurrentValue();
        if ("Off".equals(collectMode)) {
            this.stopCollecting();
            return;
        }

        if (this.walkTarget != null && this.walkTarget.isAlive()) {
            return;
        }

        double radius = this.range.getCurrentValue() + 3.0;
        ItemEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(radius, 2.0, radius))) {
            double distance = horizontalDistance(player.position(), item.position());
            if (item.isAlive() && Crops.DROPS.contains(item.getItem().getItem()) && Math.abs(item.getY() - player.getY()) <= 1.5
                    && distance <= radius && distance < nearestDistance) {
                nearest = item;
                nearestDistance = distance;
            }
        }
        if (nearest == null) {
            this.walkTarget = null;
            return;
        }

        if ("Walk".equals(collectMode)) {
            this.walkTarget = nearest;
            this.walkTicks = 0;
        } else if (now - this.lastGotoTick >= GOTO_INTERVAL_TICKS && !isPathing(PathingService.get().status())) {
            this.lastGotoTick = now;
            this.collectHandle = PathingService.get().goTo(nearest.blockPosition(), level.dimension(),
                    new GotoOptions(GotoOptions.Precision.EXACT, 0, true, false, "Farm drops"));
        }
    }

    private void stopCollecting() {
        this.walkTarget = null;
        if (this.collectHandle != null) {
            this.collectHandle.cancel();
            this.collectHandle = null;
        }
    }

    private static boolean isPathing(PathStatus status) {
        return status.state() == PathStatus.State.PLANNING || status.state() == PathStatus.State.PATHING;
    }

    private static double horizontalDistance(Vec3 a, Vec3 b) {
        return Math.sqrt(Mth.square(a.x - b.x) + Mth.square(a.z - b.z));
    }

    // -------------------------------------------------------------------------------------------------------------
    // Baritone mode

    private void startBaritoneFarm() {
        if (mc.player == null) {
            return;
        }
        int radius = Math.round(this.baritoneRange.getCurrentValue());
        PathingService pathing = PathingService.get();
        this.baritoneFarming = pathing.farm(radius) || pathing.executeCommand("farm " + radius);
        if (!this.baritoneFarming) {
            String reason = pathing.unavailableReason();
            Client.getInstance().notificationManager.send("AutoFarm", reason != null ? reason : JelloText.t("modtext.autofarm.baritoneFailed", "Baritone could not start farming"));
            this.mode.setCurrentValue("Jello");
        }
    }

    private void stopBaritoneFarm() {
        if (this.baritoneFarming) {
            this.baritoneFarming = false;
            PathingService.get().stop();
        }
    }
}
