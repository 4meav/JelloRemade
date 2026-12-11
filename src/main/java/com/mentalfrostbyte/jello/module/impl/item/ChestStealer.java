package com.mentalfrostbyte.jello.module.impl.item;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.system.math.counter.TimerUtil;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Takes the items out of an opened chest; "Aura" opens nearby chests.
 * <p>Port notes:
 * <ul>
 *   <li>The steal loop ran per frame on Render2DOffset; it runs per tick now (the delays were tick-based anyway).
 *       Clicks are QUICK_MOVE through {@code handleContainerInput}. "Fix ViaVersion" is kept for configs but hidden:
 *       there is no hand-built click packet left to fix.</li>
 *   <li>"Real chest" test (skips server menus that use chest GUIs): a chest, barrel or ender chest block entity within
 *       8 blocks, computed once per opened menu (upstream scanned 17³ block states every frame).</li>
 *   <li>Inventory full: an item is skipped when it cannot fit; when nothing left fits, the chest counts as done.</li>
 *   <li>Junk rules ported to tags/components. InventoryTweaks' "Archery" means "clean bows and arrows": upstream made
 *       bows junk with it on but arrows junk always; now both follow it. Seeds are matched by item id, not the
 *       localized name.</li>
 *   <li>Aura: chests come from the block entities of the chunks in reach (upstream deleted every non-chest block
 *       entity from the world list with {@code removeIf}); the nearest unlooted one wins (upstream compared a distance
 *       with itself); it opens through {@code gameMode.useItemOn} after the rotation was sent in Motion pre.</li>
 * </ul>
 */
@InDevelopment // clicks need lane D's InvManagerUtil.clickSlot body (still TODO(D))
public class ChestStealer extends Module {
    private static final double REAL_CHEST_RANGE = 8.0;

    /**
     * Upstream's junk items. A holder class so {@code Items} is first touched on use, not when the module is built:
     * the registry test builds every module without bootstrapping Minecraft.
     */
    private static final class Junk {
        static final List<Item> ITEMS = List.of(
                Items.COMPASS, Items.FEATHER, Items.FLINT, Items.EGG, Items.STRING, Items.STICK, Items.TNT, Items.BUCKET,
                Items.LAVA_BUCKET, Items.WATER_BUCKET, Items.SNOW, Items.ENCHANTED_BOOK, Items.EXPERIENCE_BOTTLE, Items.SHEARS,
                Items.ANVIL, Items.TORCH, Items.BEETROOT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS, Items.WHEAT_SEEDS,
                Items.LEATHER, Items.GLASS_BOTTLE, Items.PISTON, Items.SNOWBALL, Items.FISHING_ROD
        );
    }

    /** Chests already emptied (or opened by Aura) since the last world load. */
    private final Set<BlockPos> looted = new HashSet<>();
    private final TimerUtil firstItemTimer = new TimerUtil();
    private final TimerUtil auraTimer = new TimerUtil();
    private BlockPos auraTarget;
    private boolean auraOpening;
    private int openContainerId = -1;
    private boolean realChest;
    private boolean firstItemTaken;

    public ChestStealer() {
        super(ModuleCategory.ITEM, "ChestStealer", "Steals items from chest");
        this.registerSetting(new BooleanSetting("Aura", "Automatically open chests near you.", false));
        this.registerSetting(new BooleanSetting("Ignore Junk", "Ignores useless items.", true));
        this.registerSetting(new BooleanSetting("Fix ViaVersion", "Fixes ViaVersion delay.", true).setHidden(() -> true));
        this.registerSetting(new BooleanSetting("Close", "Automatically closes the chest when done", true));
        this.registerSetting(new NumberSetting<>("Delay", "Click delay", 0.2F, 0.0F, 1.0F, 0.01F));
        this.registerSetting(new NumberSetting<>("First Item", "Tick delay before grabbing first item", 0.2F, 0.0F, 1.0F, 0.01F));
    }

    @Override
    public void onEnable() {
        this.looted.clear();
        this.auraTarget = null;
        this.auraOpening = false;
        this.openContainerId = -1;
        this.firstItemTaken = false;
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.looted.clear();
        this.auraTarget = null;
        this.auraOpening = false;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Steal loop

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            return;
        }

        if (!(mc.gui.screen() instanceof ContainerScreen screen)) {
            this.openContainerId = -1;
            this.firstItemTaken = false;
            this.firstItemTimer.stop();
            this.firstItemTimer.reset();
            if (this.auraTarget != null && !this.auraOpening) {
                this.looted.add(this.auraTarget);
                this.auraTarget = null;
            }
            return;
        }

        ChestMenu menu = screen.getMenu();
        if (menu.containerId != this.openContainerId) {
            this.openContainerId = menu.containerId;
            this.realChest = this.isNearStorageBlock();
            this.firstItemTaken = false;
            this.firstItemTimer.reset();
            this.firstItemTimer.start();
            this.auraOpening = false;
        }

        if (!this.realChest || mc.gameMode == null) {
            return;
        }

        if (ItemModuleUtil.ticksSinceClick() < this.getNumberValueBySettingName("Delay") * 20.0F) {
            return;
        }

        boolean oneAtATime = this.getNumberValueBySettingName("Delay") > 0.0F;
        boolean anythingLeft = false;
        int chestSlots = menu.getRowCount() * 9;
        for (Slot slot : new ArrayList<>(menu.slots)) {
            if (slot.index >= chestSlots || !slot.hasItem()) {
                continue;
            }

            ItemStack stack = slot.getItem();
            if (this.isJunk(stack) || !ItemModuleUtil.canFit(stack)) {
                continue;
            }

            anythingLeft = true;
            if (!this.firstItemTaken) {
                if (this.firstItemTimer.getElapsedTime() < this.getNumberValueBySettingName("First Item") * 1000.0F) {
                    return;
                }
                this.firstItemTaken = true;
            }

            ItemModuleUtil.click(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE);
            if (oneAtATime) {
                return;
            }
        }

        if (!anythingLeft) {
            this.finishChest();
        }
    }

    private void finishChest() {
        if (this.auraTarget != null) {
            this.looted.add(this.auraTarget);
            this.auraTarget = null;
        }
        this.auraOpening = false;
        if (this.getBooleanValueFromSettingName("Close")) {
            mc.player.closeContainer();
        }
    }

    /** True for real storage near the player, false for server menus that only look like chests. */
    private boolean isNearStorageBlock() {
        for (BlockEntity blockEntity : this.blockEntitiesInRange(REAL_CHEST_RANGE)) {
            if (blockEntity instanceof ChestBlockEntity || blockEntity instanceof BarrelBlockEntity || blockEntity instanceof EnderChestBlockEntity) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Junk rules (upstream method16369)

    private boolean isJunk(ItemStack stack) {
        if (!this.getBooleanValueFromSettingName("Ignore Junk")) {
            return false;
        }

        // InventoryTweaks (was InvManager) owns the "Sword"/"Archery" preferences, as upstream.
        Module inventoryTweaks = findModule("InventoryTweaks"); // also finds it by its legacy name "InvManager"
        if (stack.is(ItemTags.SWORDS)) {
            return !ItemModuleUtil.isBestWeapon(stack, inventoryTweaks == null || inventoryTweaks.getBooleanValueFromSettingName("Sword"));
        } else if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.HOES)) {
            return !ItemModuleUtil.isBestToolOfKind(stack);
        } else if (stack.has(DataComponents.POTION_CONTENTS) && !stack.is(ItemTags.ARROWS)) {
            return hasNegativeEffects(stack);
        } else if (stack.getItem() instanceof BlockItem) {
            return !ItemModuleUtil.isPlaceableBlock(stack);
        } else if (stack.is(ItemTags.ARROWS) || stack.is(Items.BOW) || stack.is(Items.CROSSBOW)) {
            return inventoryTweaks == null || inventoryTweaks.getBooleanValueFromSettingName("Archery"); // default: clean
        } else if (stack.is(Items.WATER_BUCKET)) {
            // AutoMLG (lane M2; may have become a NoFall mode) needs one. Looked up by name on purpose.
            Module autoMlg = findModule("AutoMLG");
            if (autoMlg != null && autoMlg.isEnabled()) {
                return false;
            }
        }
        return Junk.ITEMS.contains(stack.getItem()) || ItemModuleUtil.itemPath(stack).contains("seed");
    }

    /** The first registered module with one of {@code names}, or null. By name so renames and lane moves do not break the build. */
    private static Module findModule(String... names) {
        ModuleManager manager = Client.getInstance().moduleManager;
        if (manager == null) {
            return null;
        }
        for (String name : names) {
            Module module = manager.getModuleByName(name);
            if (module != null) {
                return module;
            }
        }
        return null;
    }

    /** Upstream {@code hasNegativePotionEffects}: poison, instant damage, slowness or weakness. */
    private static boolean hasNegativeEffects(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return false;
        }
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().is(MobEffects.POISON) || effect.getEffect().is(MobEffects.INSTANT_DAMAGE)
                    || effect.getEffect().is(MobEffects.SLOWNESS) || effect.getEffect().is(MobEffects.WEAKNESS)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Aura (P1)

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!this.isEnabled() || !event.isPre() || mc.player == null || mc.level == null || mc.gameMode == null
                || !this.getBooleanValueFromSettingName("Aura")) {
            return;
        }

        if (!this.auraTimer.isEnabled()) {
            this.auraTimer.start();
        }

        // A chest that never opened (blocked, or the server refused) is given up after 2 s.
        if (this.auraOpening && this.auraTimer.getElapsedTime() > 2000L) {
            this.auraOpening = false;
            if (this.auraTarget != null) {
                this.looted.add(this.auraTarget);
                this.auraTarget = null;
            }
        }

        if (this.auraOpening || mc.gui.screen() != null || mc.player.isShiftKeyDown() || this.auraTimer.getElapsedTime() <= 1000L) {
            return;
        }

        if (mc.player.getInventory().getFreeSlot() == -1) {
            return; // Nowhere to put loot (upstream reset the timer while the inventory was full).
        }

        double reach = mc.player.blockInteractionRange();
        BlockHitResult target = null;
        double targetDistance = Double.MAX_VALUE;
        for (BlockEntity blockEntity : this.blockEntitiesInRange(reach)) {
            if (!(blockEntity instanceof ChestBlockEntity) && !(blockEntity instanceof BarrelBlockEntity)) {
                continue;
            }

            BlockPos pos = blockEntity.getBlockPos();
            double distance = mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
            if (this.looted.contains(pos) || distance >= targetDistance) {
                continue;
            }

            BlockHitResult hit = this.visibleHit(pos);
            if (hit != null) {
                target = hit;
                targetDistance = distance;
            }
        }

        if (target == null) {
            return;
        }

        BlockHitResult hit = target;
        float[] rotation = ItemModuleUtil.rotationTo(hit.getLocation());
        event.setYaw(rotation[0]);
        event.setPitch(rotation[1]);
        this.auraTarget = hit.getBlockPos();
        this.auraOpening = true;
        this.auraTimer.reset();
        event.attackPost(() -> {
            if (mc.player != null && mc.gameMode != null) {
                // Swing like vanilla Minecraft#startUseItem: only when the client predicted it.
                if (mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success success
                        && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                    mc.player.swing(InteractionHand.MAIN_HAND,
                            mc.player.getMainHandItem().getInteractAnimation(), false);
                }
            }
        });
    }

    /** The eye ray to {@code pos}'s centre, if it hits {@code pos} first. */
    private BlockHitResult visibleHit(BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 aim = new Vec3(pos.getX() + 0.5, pos.getY() + 0.35, pos.getZ() + 0.5);
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, aim, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
    }

    /** Block entities of the loaded chunks within {@code range} blocks of the player. */
    private List<BlockEntity> blockEntitiesInRange(double range) {
        List<BlockEntity> result = new ArrayList<>();
        Vec3 eye = mc.player.getEyePosition();
        int minX = SectionPos.blockToSectionCoord(eye.x - range);
        int maxX = SectionPos.blockToSectionCoord(eye.x + range);
        int minZ = SectionPos.blockToSectionCoord(eye.z - range);
        int maxZ = SectionPos.blockToSectionCoord(eye.z + range);
        double rangeSq = range * range;
        for (int chunkX = minX; chunkX <= maxX; chunkX++) {
            for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                for (BlockEntity blockEntity : mc.level.getChunk(chunkX, chunkZ).getBlockEntities().values()) {
                    if (eye.distanceToSqr(Vec3.atCenterOf(blockEntity.getBlockPos())) <= rangeSq) {
                        result.add(blockEntity);
                    }
                }
            }
        }
        return result;
    }
}
