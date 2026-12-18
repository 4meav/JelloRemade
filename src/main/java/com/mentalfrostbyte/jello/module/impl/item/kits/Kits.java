package com.mentalfrostbyte.jello.module.impl.item.kits;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatHelper;
import com.mentalfrostbyte.jello.module.impl.combat.util.CombatTargets;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockBreaker;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Kits (board 11; other clients call it ReGear): save your inventory as a kit, then one key puts it back. A regear moves
 * every locked item to its saved slot, then fetches what is missing from your ender chest, chests in reach or a shulker
 * you carry (placed, emptied of what you need, broken and picked up again), one click every "Click delay" ticks. Jello
 * only: it clicks for you.
 */
public class Kits extends Module {
    /** A regear that has not finished after this long stops. */
    private static final int MAX_TICKS = 20 * 45;
    private static final int OPEN_TIMEOUT = 30;
    private static final int PICKUP_TIMEOUT = 40;
    private static final int MAX_SHULKERS = 3;

    final KeybindSetting regearKey;
    final BooleanSetting shulkers;
    final BooleanSetting enderChest;
    final BooleanSetting chests;
    final BooleanSetting onlySafe;
    final NumberSetting<Float> clickDelay;

    /** Opened on first use (the game folder is not known while modules are built). */
    private @Nullable KitStore store;

    private enum Step {
        IDLE,
        ARRANGE,
        OPEN,
        TAKE,
        PLACE_SHULKER,
        BREAK_SHULKER,
        PICKUP
    }

    private Step step = Step.IDLE;
    private @Nullable Kit running;
    private final Deque<Runnable> clicks = new ArrayDeque<>();
    private final Set<BlockPos> tried = new HashSet<>();
    private final BlockBreaker breaker = new BlockBreaker();
    private @Nullable BlockPos container;
    private boolean fromShulker;
    private int shulkersUsed;
    private int wait;
    private int timeout;
    private int ticks;
    private int pickupBefore;
    private BlockPlacer.@Nullable Target shulkerTarget;
    private int shulkerHotbar = CombatHelper.NONE;

    public Kits() {
        super(ModuleCategory.ITEM, "Kits", "Save your inventory as a kit; one key puts it back and refills it");
        this.addLegacyName("ReGear");
        ButtonSetting open = new ButtonSetting("Kits", "Your kits, their slot locks and where to refill from", "Open",
                () -> KitsScreen.open(this));
        // a button holds no value; setting it to true (scripts, the capture runner) presses it
        open.addObserver(setting -> {
            if (Boolean.TRUE.equals(setting.getCurrentValue())) {
                open.updateCurrentValue(false, false);
                KitsScreen.open(this);
            }
        });
        this.registerSetting(open);
        this.registerSetting(this.regearKey = new KeybindSetting("Regear key", "Puts the selected kit back", "key.keyboard.r"));
        this.registerSetting(this.shulkers = new BooleanSetting("Shulkers you carry", "Refill from a shulker box in your inventory", true));
        this.registerSetting(this.enderChest = new BooleanSetting("Your ender chest", "Refill from an ender chest in reach", true));
        this.registerSetting(this.chests = new BooleanSetting("Chests in reach", "Refill from chests and barrels in reach", false));
        this.registerSetting(this.onlySafe = new BooleanSetting("Only when safe", "Waits while an enemy is near or you are being hit", true));
        this.registerSetting(this.clickDelay = new NumberSetting<>("Click delay", "Ticks between clicks", 2.0F, 0.0F, 10.0F, 1.0F));
    }

    KitStore store() {
        if (this.store == null) {
            this.store = new KitStore(KitStore.defaultFile());
            this.store.load();
        }
        return this.store;
    }

    boolean isRegearing() {
        return this.step != Step.IDLE;
    }

    @Override
    public void onDisable() {
        this.stop(null);
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.stop(null);
    }

    @EventTarget
    public void onKey(EventKeyPress event) {
        if (event.isPressed() || !this.regearKey.isBound() || this.regearKey.getKey().getValue() != event.getKey()
                || mc.player == null || mc.gui.screen() != null) {
            return;
        }
        if (this.isRegearing()) {
            this.stop(JelloText.t("kits.stopped", "Regear stopped"));
        } else {
            this.regear();
        }
    }

    /** Starts putting the selected kit back. */
    void regear() {
        Kit kit = this.store().selected();
        if (mc.player == null || kit == null || kit.isEmpty()) {
            notify(JelloText.t("kits.none", "No kit saved yet: open Kits and save your inventory"));
            return;
        }
        if (mc.player.isCreative() || mc.player.isSpectator()) {
            notify(JelloText.t("kits.creative", "Regear works in survival only"));
            return;
        }
        if (this.onlySafe.getCurrentValue() && !this.safe()) {
            notify(JelloText.t("kits.unsafe", "Not now: an enemy is near or you are being hit"));
            return;
        }
        this.running = kit;
        this.step = Step.ARRANGE;
        this.clicks.clear();
        this.tried.clear();
        this.shulkersUsed = 0;
        this.ticks = 0;
        this.wait = 0;
    }

    private void stop(@Nullable String message) {
        if (this.step == Step.IDLE) {
            return;
        }
        if (mc.player != null && this.breaker.isActive()) {
            this.breaker.abort(mc, mc.player, mc.level);
        }
        this.step = Step.IDLE;
        this.running = null;
        this.clicks.clear();
        this.shulkerTarget = null;
        if (message != null) {
            notify(message);
        }
    }

    private static void notify(String message) {
        Client.getInstance().notificationManager.send("Kits", message);
    }

    /** No enemy player within 8 blocks, and nothing hit you just now. */
    private boolean safe() {
        LocalPlayer player = mc.player;
        return player != null && player.hurtTime == 0 && CombatTargets.enemies(8.0, false).isEmpty();
    }

    private int delay() {
        return Math.round(this.clickDelay.getCurrentValue());
    }

    @EventTarget
    public void onUpdate(EventUpdate event) {
        LocalPlayer player = mc.player;
        if (this.step == Step.IDLE || player == null || mc.level == null) {
            return;
        }
        if (++this.ticks > MAX_TICKS || player.isDeadOrDying()) {
            this.stop(JelloText.t("kits.timeout", "Regear stopped: it took too long"));
            return;
        }
        if (this.onlySafe.getCurrentValue() && !this.safe()) {
            return;
        }
        if (this.wait > 0) {
            this.wait--;
            return;
        }
        Runnable click = this.clicks.poll();
        if (click != null) {
            click.run();
            this.wait = this.delay();
            return;
        }
        switch (this.step) {
            case ARRANGE -> this.arrange(player);
            case OPEN -> this.waitOpen(player);
            case TAKE -> this.take(player);
            case BREAK_SHULKER -> this.breakShulker(player);
            case PICKUP -> this.pickup(player);
            default -> {
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ steps

    private void arrange(LocalPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
            return;
        }
        if (mc.gui.screen() != null) {
            // the player opened something: wait for it to close
            return;
        }
        Kit kit = this.running;
        KitPlanner.Plan plan = KitPlanner.plan(kit.slots(), KitItems.snapshot(player.getInventory()));
        if (!plan.moves().isEmpty()) {
            this.queueMove(player, plan.moves().get(0));
            return;
        }
        if (plan.missing().isEmpty()) {
            this.stop(JelloText.t("kits.done", "Regeared {0}", kit.name()));
            return;
        }
        if (player.getInventory().getFreeSlot() == -1) {
            this.stop(JelloText.t("kits.full", "Regear stopped: no room for {0}", missingText(plan.missing())));
            return;
        }
        BlockPos source = this.enderChest.getCurrentValue() ? this.nearestContainer(player, true) : null;
        if (source == null && this.chests.getCurrentValue()) {
            source = this.nearestContainer(player, false);
        }
        if (source != null) {
            this.open(player, source, false);
            return;
        }
        if (this.shulkers.getCurrentValue() && this.shulkersUsed < MAX_SHULKERS && this.prepareShulker(player, plan.missing())) {
            return;
        }
        this.stop(JelloText.t("kits.missing", "Regeared {0}, still missing {1}", kit.name(), missingText(plan.missing())));
    }

    /** Queues the clicks of one move in the player's inventory. */
    private void queueMove(LocalPlayer player, KitPlanner.Move move) {
        AbstractContainerMenu menu = player.inventoryMenu;
        int from = move.from();
        int to = move.to();
        if (to < 9 || to == KitPlanner.OFFHAND) {
            this.clicks.add(() -> ItemModuleUtil.swap(menu, ItemModuleUtil.inventoryIndexToMenuSlot(from), to));
        } else if (from < 9 || from == KitPlanner.OFFHAND) {
            this.clicks.add(() -> ItemModuleUtil.swap(menu, ItemModuleUtil.inventoryIndexToMenuSlot(to), from));
        } else {
            boolean occupied = !player.getInventory().getItem(to).isEmpty();
            this.clicks.add(() -> ItemModuleUtil.clickInventory(ItemModuleUtil.inventoryIndexToMenuSlot(from), 0, ContainerInput.PICKUP));
            this.clicks.add(() -> ItemModuleUtil.clickInventory(ItemModuleUtil.inventoryIndexToMenuSlot(to), 0, ContainerInput.PICKUP));
            if (occupied) {
                this.clicks.add(() -> ItemModuleUtil.clickInventory(ItemModuleUtil.inventoryIndexToMenuSlot(from), 0, ContainerInput.PICKUP));
            }
        }
    }

    /** The nearest ender chest (or chest or barrel) in reach not tried in this regear. */
    private @Nullable BlockPos nearestContainer(LocalPlayer player, boolean ender) {
        double reach = player.blockInteractionRange();
        int r = (int) Math.ceil(reach);
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(eye.offset(-r, -r, -r), eye.offset(r, r, r))) {
            BlockState state = mc.level.getBlockState(pos);
            boolean wanted = ender ? state.is(Blocks.ENDER_CHEST)
                    : state.getBlock() instanceof ChestBlock || state.getBlock() instanceof BarrelBlock;
            if (!wanted || this.tried.contains(pos)) {
                continue;
            }
            double distance = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
            if (distance <= reach * reach && distance < bestDistance) {
                bestDistance = distance;
                best = pos.immutable();
            }
        }
        return best;
    }

    private void open(LocalPlayer player, BlockPos pos, boolean shulker) {
        Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
        BlockHitResult hit = new BlockHitResult(BlockPlacer.faceCentre(pos, face), face, pos, false);
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        this.container = pos;
        this.fromShulker = shulker;
        this.timeout = OPEN_TIMEOUT;
        this.step = Step.OPEN;
    }

    private void waitOpen(LocalPlayer player) {
        if (player.containerMenu != player.inventoryMenu) {
            this.step = Step.TAKE;
            return;
        }
        if (--this.timeout <= 0) {
            this.tried.add(this.container);
            this.step = this.fromShulker ? Step.BREAK_SHULKER : Step.ARRANGE;
        }
    }

    private void take(LocalPlayer player) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == player.inventoryMenu) {
            this.afterContainer();
            return;
        }
        Inventory inventory = player.getInventory();
        List<Slot> slots = new ArrayList<>();
        List<KitPlanner.Stack> stacks = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (slot.container != inventory) {
                slots.add(slot);
                stacks.add(KitItems.stackOf(slot.getItem()));
            }
        }
        Map<String, Integer> missing = KitPlanner.missing(this.running.slots(), KitItems.snapshot(inventory));
        List<Integer> take = KitPlanner.take(stacks, missing);
        if (!take.isEmpty() && inventory.getFreeSlot() != -1) {
            Slot slot = slots.get(take.get(0));
            ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE);
            this.wait = this.delay();
            return;
        }
        player.closeContainer();
        this.afterContainer();
    }

    private void afterContainer() {
        if (this.container != null) {
            this.tried.add(this.container);
        }
        this.step = this.fromShulker ? Step.BREAK_SHULKER : Step.ARRANGE;
    }

    // ------------------------------------------------------------------------------------------------ shulkers

    /** Picks the shulker that covers most of what is missing and gets it into the hotbar; false when none helps. */
    private boolean prepareShulker(LocalPlayer player, Map<String, Integer> missing) {
        Inventory inventory = player.getInventory();
        int best = -1;
        int bestCover = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            List<KitPlanner.Stack> contents = KitItems.shulkerContents(inventory.getItem(i));
            if (contents != null) {
                int cover = KitPlanner.covers(contents, missing);
                if (cover > bestCover) {
                    bestCover = cover;
                    best = i;
                }
            }
        }
        if (best < 0) {
            return false;
        }
        BlockPlacer.Target target = this.shulkerSpot(player);
        if (target == null) {
            return false;
        }
        if (best >= 9) {
            int hotbar = ItemModuleUtil.leastValuableHotbarSlot();
            int from = best;
            this.clicks.add(() -> ItemModuleUtil.swap(player.inventoryMenu, ItemModuleUtil.inventoryIndexToMenuSlot(from), hotbar));
            this.shulkerHotbar = hotbar;
        } else {
            this.shulkerHotbar = best;
        }
        this.shulkersUsed++;
        this.shulkerTarget = target;
        this.step = Step.PLACE_SHULKER;
        return true;
    }

    /** A free spot next to the player, at feet height, to put a shulker on (it opens upwards: the block above is free). */
    private BlockPlacer.@Nullable Target shulkerSpot(LocalPlayer player) {
        BlockPos feet = player.blockPosition();
        Vec3 eye = player.getEyePosition();
        double reach = player.blockInteractionRange();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            for (int distance = 1; distance <= 2; distance++) {
                BlockPos pos = feet.relative(direction, distance);
                if (!mc.level.getBlockState(pos).canBeReplaced() || !mc.level.getBlockState(pos.above()).isAir()) {
                    continue;
                }
                BlockPlacer.Target target = BlockPlacer.find(mc.level, eye, pos, reach, false);
                if (target != null) {
                    return target;
                }
            }
        }
        return null;
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        LocalPlayer player = mc.player;
        if (this.step != Step.PLACE_SHULKER || player == null || this.shulkerTarget == null || !this.clicks.isEmpty() || this.wait > 0) {
            return;
        }
        if (this.onlySafe.getCurrentValue() && !this.safe()) {
            return;
        }
        BlockPlacer.Target target = this.shulkerTarget;
        if (event.isPre()) {
            CombatHelper.rotate(event, CombatHelper.aim(target.hit()));
            return;
        }
        if (!player.getInventory().getItem(this.shulkerHotbar).is(ItemTags.SHULKER_BOXES)) {
            this.shulkerTarget = null;
            this.step = Step.ARRANGE;
            return;
        }
        CombatHelper.withSlot(this.shulkerHotbar, true, () -> BlockPlacer.place(mc, player, target));
        this.shulkerTarget = null;
        this.wait = this.delay() + 2;
        BlockPos placed = target.pos();
        this.clicks.add(() -> {
            if (mc.level.getBlockState(placed).getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
                this.open(player, placed, true);
            } else {
                this.step = Step.ARRANGE;
            }
        });
    }

    private void breakShulker(LocalPlayer player) {
        BlockPos pos = this.container;
        if (pos == null || !(mc.level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) {
            this.breaker.abort(mc, player, mc.level);
            this.startPickup(player);
            return;
        }
        if (!this.breaker.isActive()) {
            int pickaxe = CombatHelper.findHotbar(stack -> stack.is(ItemTags.PICKAXES));
            if (pickaxe != CombatHelper.NONE) {
                player.getInventory().setSelectedSlot(pickaxe);
            }
            Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(Vec3.atCenterOf(pos)));
            if (this.breaker.start(mc, player, mc.level, pos, face)) {
                this.startPickup(player);
            }
            return;
        }
        if (this.breaker.tick(mc, player, mc.level)) {
            this.startPickup(player);
        }
    }

    private void startPickup(LocalPlayer player) {
        this.pickupBefore = shulkerCount(player);
        this.timeout = PICKUP_TIMEOUT;
        this.step = Step.PICKUP;
    }

    private void pickup(LocalPlayer player) {
        if (shulkerCount(player) > this.pickupBefore || --this.timeout <= 0) {
            this.container = null;
            this.step = Step.ARRANGE;
        }
    }

    private static int shulkerCount(LocalPlayer player) {
        int count = 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(ItemTags.SHULKER_BOXES)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** "3 Totem of Undying · 12 Obsidian". */
    static String missingText(Map<String, Integer> missing) {
        StringJoiner joiner = new StringJoiner(" · ");
        missing.forEach((key, count) -> joiner.add(count + " " + KitItems.name(key)));
        return joiner.toString();
    }
}
