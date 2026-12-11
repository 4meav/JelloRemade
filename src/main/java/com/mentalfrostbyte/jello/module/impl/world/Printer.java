package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.dev.SchemDevHarness;
import com.mentalfrostbyte.jello.schematic.print.PlacementSolver;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Places the active schematic placement's blocks within reach (Litematica's "easy place"/printer idea). For each
 * missing block it searches a click (neighbour face, point on it, look direction) that the game turns into exactly
 * the wanted state ({@link PlacementSolver}), sends that look direction with the tick's movement packet and clicks
 * right after it, so facing, axis, half, slab type and the like come out right on the server. Items come from the
 * hotbar or offhand, optionally from the inventory (swapped into the hotbar), or from the creative inventory.
 * <p>Blocks that could not stand yet (a torch with nothing to hang on, sand over air) and blocks with no face to
 * click are skipped until a neighbour is built, unless "Air place" is on. "Break wrong blocks" mines blocks that are
 * not what the schematic wants, one at a time, when nothing is left to place.
 */
public class Printer extends Module {
    private static final int RETRY_TICKS = 10;
    private static final int UNSOLVED_TICKS = 20;
    private static final int MAX_SOLVES_PER_TICK = 24;

    private enum Source { HAND, OFFHAND, HOTBAR, INVENTORY, CREATIVE }

    private record Pick(Source source, int slot) {
    }

    private record Job(PlacementSolver.Plan plan, Item item) {
    }

    private final NumberSetting<Float> range;
    private final NumberSetting<Float> blocksPerTick;
    private final NumberSetting<Float> delay;
    private final BooleanSetting rotate;
    private final BooleanSetting swing;
    private final BooleanSetting airPlace;
    private final BooleanSetting breakWrong;
    private final BooleanSetting useInventory;

    private final Map<BlockPos, Integer> cooldowns = new HashMap<>();
    private int ticks;
    private int wait;
    private @Nullable BlockPos mining;
    private int placed;
    private @Nullable Item missingItem;

    public Printer() {
        super(ModuleCategory.WORLD, "Printer", "Places the active schematic around you");
        this.registerSetting(this.range = new NumberSetting<>("Range", "How far away blocks are placed", 4.5F, 1.0F, 6.0F, 0.5F));
        this.registerSetting(this.blocksPerTick = new NumberSetting<>("Blocks per tick", "Blocks placed each tick", 2.0F, 1.0F, 8.0F, 1.0F));
        this.registerSetting(this.delay = new NumberSetting<>("Placement delay", "Ticks to wait after placing", 1.0F, 0.0F, 10.0F, 1.0F));
        this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Look the way each block must face (server side only)", true));
        this.registerSetting(this.swing = new BooleanSetting("Swing", "Swing your arm when placing", true));
        this.registerSetting(this.airPlace = new BooleanSetting("Air place", "Place blocks with nothing next to them", false));
        this.registerSetting(this.breakWrong = new BooleanSetting("Break wrong blocks", "Mine blocks the schematic does not want", false));
        this.registerSetting(this.useInventory = new BooleanSetting("Use inventory", "Move blocks from the inventory into the hotbar", true));
        if (Minecraft.getInstance() != null) {
            // Not in unit tests (ModuleRegistryTest builds every module without a client).
            SchematicManager.get();
            SchemDevHarness.installIfRequested();
        }
    }

    /** Blocks placed since enabled (for the Schematics screen). */
    public int placedCount() {
        return this.placed;
    }

    /** The last block item the printer needed but could not find, or null. */
    public @Nullable Item missingItem() {
        return this.missingItem;
    }

    @Override
    public void onEnable() {
        this.cooldowns.clear();
        this.wait = 0;
        this.placed = 0;
        this.missingItem = null;
    }

    @Override
    public void onDisable() {
        this.stopMining();
        this.cooldowns.clear();
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (!event.isPre() || player == null || level == null || mc.gameMode == null) {
            return;
        }
        this.ticks++;
        this.cooldowns.values().removeIf(until -> until <= this.ticks);
        GameType mode = mc.gameMode.getPlayerMode();
        PlacementView view = SchematicManager.get().activeView();
        if (view == null || mode == GameType.SPECTATOR || mode == GameType.ADVENTURE || player.containerMenu != player.inventoryMenu) {
            this.stopMining();
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        if (this.mining != null && this.continueMining(event, player, level, view)) {
            return;
        }

        List<BlockPos> place = new ArrayList<>();
        List<BlockPos> wrong = new ArrayList<>();
        this.collect(player, level, view, place, wrong);

        List<Job> jobs = this.plan(event, player, level, view, place);
        if (!jobs.isEmpty()) {
            PlacementSolver.Plan first = jobs.getFirst().plan();
            this.look(event, first.yaw(), first.pitch());
            event.attackPost(() -> this.execute(jobs));
            this.wait = Math.round(this.delay.getCurrentValue());
            return;
        }
        if (this.breakWrong.getCurrentValue() && !wrong.isEmpty()) {
            Vec3 eye = player.getEyePosition();
            wrong.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed().thenComparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(eye)));
            this.mining = wrong.getFirst();
            this.continueMining(event, player, level, view);
        }
    }

    /** Fills {@code place} with cells to place (missing, or growable) and {@code wrong} with cells holding the wrong block. */
    private void collect(LocalPlayer player, ClientLevel level, PlacementView view, List<BlockPos> place, List<BlockPos> wrong) {
        double reach = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
        Vec3 eye = player.getEyePosition();
        int r = (int) Math.ceil(reach) + 1;
        BlockPos center = BlockPos.containing(eye);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = center.getY() - r; y <= center.getY() + r; y++) {
            for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                for (int x = center.getX() - r; x <= center.getX() + r; x++) {
                    BlockState desired = view.desiredAt(x, y, z);
                    if (desired == null || desired.isAir() || Materials.itemCount(desired) == 0) {
                        continue;
                    }
                    pos.set(x, y, z);
                    if (Vec3.atCenterOf(pos).distanceToSqr(eye) > reach * reach) {
                        continue;
                    }
                    BlockState world = level.getBlockState(pos);
                    if (BlockMatch.matches(world, desired)) {
                        continue;
                    }
                    BlockPos immutable = pos.immutable();
                    if (world.isAir() || world.canBeReplaced() || BlockMatch.grows(world, desired)) {
                        if (!this.cooldowns.containsKey(immutable)) {
                            place.add(immutable);
                        }
                    } else {
                        wrong.add(immutable);
                    }
                }
            }
        }
        place.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(eye)));
    }

    /** Solves up to "Blocks per tick" placements that all work with one look direction (one movement packet per tick). */
    private List<Job> plan(EventMotion event, LocalPlayer player, ClientLevel level, PlacementView view, List<BlockPos> place) {
        int budget = Math.max(1, Math.round(this.blocksPerTick.getCurrentValue()));
        List<Job> jobs = new ArrayList<>();
        float[] current = {event.getYaw(), event.getPitch()};
        float[] chosen = null;
        int solves = 0;
        for (BlockPos pos : place) {
            if (jobs.size() >= budget || solves >= MAX_SOLVES_PER_TICK) {
                break;
            }
            BlockState desired = view.desiredAt(pos);
            if (desired == null) {
                continue;
            }
            BlockState world = level.getBlockState(pos);
            boolean grow = world.getBlock() == desired.getBlock();
            if (!grow && !this.canStand(level, pos, desired)) {
                this.cooldowns.put(pos, this.ticks + UNSOLVED_TICKS);
                continue;
            }
            Item item = Materials.itemFor(desired);
            if (!(item instanceof BlockItem)) {
                this.cooldowns.put(pos, this.ticks + UNSOLVED_TICKS);
                continue;
            }
            if (this.find(player, item) == null) {
                this.missingItem = item;
                this.cooldowns.put(pos, this.ticks + UNSOLVED_TICKS);
                continue;
            }
            List<float[]> rotations = chosen != null ? List.of(chosen)
                    : this.rotate.getCurrentValue() ? PlacementSolver.searchRotations(current, desired) : List.of(current);
            solves++;
            PlacementSolver.Plan plan = PlacementSolver.solve(player, level, pos, desired, new ItemStack(item), InteractionHand.MAIN_HAND,
                    rotations, this.airPlace.getCurrentValue());
            if (plan == null) {
                this.cooldowns.put(pos, this.ticks + UNSOLVED_TICKS);
                continue;
            }
            chosen = new float[]{plan.yaw(), plan.pitch()};
            jobs.add(new Job(plan, item));
            this.cooldowns.put(pos, this.ticks + RETRY_TICKS);
        }
        return jobs;
    }

    /** False for blocks that would pop off or fall: nothing to stand on or hang from yet. */
    private boolean canStand(ClientLevel level, BlockPos pos, BlockState desired) {
        if (!desired.canSurvive(level, pos)) {
            return false;
        }
        return !(desired.getBlock() instanceof FallingBlock) || !FallingBlock.isFree(level.getBlockState(pos.below()));
    }

    private void look(EventMotion event, float yaw, float pitch) {
        if (yaw != event.getYaw() || pitch != event.getPitch()) {
            event.setYaw(yaw);
            event.setPitch(pitch);
            RotationService.setRotation(yaw, pitch);
        }
    }

    /** After the movement packet: take each item in hand and click, with the client predicting the same rotation. */
    private void execute(List<Job> jobs) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        for (Job job : jobs) {
            InteractionHand hand = this.takeInHand(player, job.item());
            if (hand == null) {
                continue;
            }
            ItemStack stack = player.getItemInHand(hand);
            SwingAnimation animation = stack.getInteractAnimation();
            PlacementSolver.Plan plan = job.plan();
            float yRot = player.getYRot();
            float xRot = player.getXRot();
            boolean sneak = plan.sneak() && !player.isShiftKeyDown();
            Input input = player.getLastSentInput();
            InteractionResult result;
            try {
                if (sneak) {
                    // The clicked block opens or toggles unless sneaking: sneak for this click only (server and prediction).
                    player.connection.send(new ServerboundPlayerInputPacket(new Input(input.forward(), input.backward(), input.left(),
                            input.right(), input.jump(), true, input.sprint())));
                    player.setShiftKeyDown(true);
                }
                player.setYRot(plan.yaw());
                player.setXRot(plan.pitch());
                result = mc.gameMode.useItemOn(player, hand, plan.hit());
            } finally {
                player.setYRot(yRot);
                player.setXRot(xRot);
                if (sneak) {
                    player.setShiftKeyDown(false);
                    player.connection.send(new ServerboundPlayerInputPacket(input));
                }
            }
            if (result instanceof InteractionResult.Success success) {
                this.placed++;
                if (this.swing.getCurrentValue() && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                    player.swing(hand, animation, false);
                }
            }
        }
    }

    private @Nullable Pick find(LocalPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        if (player.getMainHandItem().is(item)) {
            return new Pick(Source.HAND, inventory.getSelectedSlot());
        }
        if (player.getOffhandItem().is(item)) {
            return new Pick(Source.OFFHAND, -1);
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                return new Pick(Source.HOTBAR, slot);
            }
        }
        if (this.useInventory.getCurrentValue()) {
            int slot = InvManagerUtil.findItemSlot(item);
            if (slot >= 9 && slot <= 35) {
                return new Pick(Source.INVENTORY, slot);
            }
        }
        if (player.hasInfiniteMaterials()) {
            return new Pick(Source.CREATIVE, -1);
        }
        return null;
    }

    /** Gets {@code item} into a hand (selecting, swapping or creative-adding it); null when it is gone. */
    private @Nullable InteractionHand takeInHand(LocalPlayer player, Item item) {
        Pick pick = this.find(player, item);
        if (pick == null) {
            this.missingItem = item;
            return null;
        }
        Inventory inventory = player.getInventory();
        switch (pick.source()) {
            case OFFHAND -> {
                return InteractionHand.OFF_HAND;
            }
            case HOTBAR -> inventory.setSelectedSlot(pick.slot());
            case INVENTORY -> inventory.setSelectedSlot(InvManagerUtil.swapToolToHotbar(pick.slot()));
            case CREATIVE -> {
                int slot = inventory.getSelectedSlot();
                for (int i = 0; i < Inventory.getSelectionSize(); i++) {
                    if (inventory.getItem(i).isEmpty()) {
                        slot = i;
                        break;
                    }
                }
                ItemStack stack = new ItemStack(item, item.getDefaultMaxStackSize());
                inventory.setItem(slot, stack);
                mc.gameMode.handleCreativeModeItemAdd(stack, 36 + slot);
                inventory.setSelectedSlot(slot);
            }
            default -> {
            }
        }
        return player.getMainHandItem().is(item) ? InteractionHand.MAIN_HAND : null;
    }

    /** Mines {@link #mining}; false (and forgets it) once it is gone, right or out of reach. */
    private boolean continueMining(EventMotion event, LocalPlayer player, ClientLevel level, PlacementView view) {
        BlockPos pos = this.mining;
        if (pos == null) {
            return false;
        }
        BlockState world = level.getBlockState(pos);
        BlockState desired = view.desiredAt(pos);
        double reach = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
        if (!this.breakWrong.getCurrentValue() || desired == null || world.isAir() || world.canBeReplaced() || BlockMatch.matches(world, desired)
                || Vec3.atCenterOf(pos).distanceToSqr(player.getEyePosition()) > reach * reach) {
            this.stopMining();
            return false;
        }
        Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
        if (this.rotate.getCurrentValue()) {
            float[] aim = aim(player.getEyePosition(), Vec3.atCenterOf(pos));
            this.look(event, aim[0], aim[1]);
        }
        int tool = InvManagerUtil.findBestToolFromHotbarSlotForBlock(world);
        event.attackPost(() -> {
            if (mc.gameMode == null || mc.player == null) {
                return;
            }
            if (tool >= 36 && tool <= 44) {
                mc.player.getInventory().setSelectedSlot(tool - 36);
            }
            boolean started = mc.gameMode.isDestroying() ? mc.gameMode.continueDestroyBlock(pos, face) : mc.gameMode.startDestroyBlock(pos, face);
            if (started && this.swing.getCurrentValue()) {
                mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
                mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
            }
        });
        return true;
    }

    private void stopMining() {
        if (this.mining != null && mc.gameMode != null && mc.gameMode.isDestroying()) {
            mc.gameMode.stopDestroyBlock();
        }
        this.mining = null;
    }

    private static float[] aim(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0F;
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, horizontal));
        return new float[]{yaw, pitch};
    }
}
