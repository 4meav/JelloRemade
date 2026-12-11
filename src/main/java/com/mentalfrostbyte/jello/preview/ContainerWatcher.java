package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.module.impl.gui.InventoryPreview;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.Container;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ties an opened container screen to the block the player just used and copies its contents while it is open: the
 * ender chest into {@link EnderChestCache} (written to disk when the screen closes), any other block container into
 * {@link ContainerMemory}. Fed by Fabric's {@code UseBlockCallback}, {@code ScreenEvents.AFTER_INIT} and the client
 * tick (see {@link PreviewHooks}).
 */
public final class ContainerWatcher {
    /** A container screen must open this soon after the block was used to be tied to it. */
    private static final long LINK_MILLIS = 3000L;

    private record Watched(AbstractContainerScreen<?> screen, @Nullable ResourceKey<Level> dimension, @Nullable BlockPos pos,
                           @Nullable BlockPos otherHalf, boolean ender) {
    }

    private static @Nullable BlockPos lastUsedPos;
    private static @Nullable ResourceKey<Level> lastUsedDimension;
    private static long lastUsedAt;
    private static @Nullable Watched watched;
    private static boolean dirty;

    private ContainerWatcher() {
    }

    public static void onUseBlock(Level level, BlockPos pos) {
        lastUsedPos = pos.immutable();
        lastUsedDimension = level.dimension();
        lastUsedAt = System.currentTimeMillis();
    }

    public static void onScreenInit(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof InventoryScreen
                || screen instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (watched != null && watched.screen() == screen) {
            return; // re-init after a resize or after a peek
        }

        Minecraft minecraft = Minecraft.getInstance();
        boolean recent = lastUsedPos != null && minecraft.level != null && minecraft.level.dimension() == lastUsedDimension
                && System.currentTimeMillis() - lastUsedAt <= LINK_MILLIS;
        BlockState state = recent ? minecraft.level.getBlockState(lastUsedPos) : null;
        boolean ender = isEnderChestTitle(screen) || state != null && state.is(Blocks.ENDER_CHEST);
        BlockEntity blockEntity = recent ? minecraft.level.getBlockEntity(lastUsedPos) : null;
        if (!ender && !(blockEntity instanceof Container)) {
            return; // not a block container we can place (entity inventory, command-opened menu, ...)
        }

        BlockPos otherHalf = null;
        if (!ender && state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            otherHalf = ChestBlock.getConnectedBlockPos(lastUsedPos, state);
        }
        watched = new Watched(container, lastUsedDimension, recent ? lastUsedPos : null, otherHalf, ender);
        lastUsedPos = null;
    }

    private static boolean isEnderChestTitle(Screen screen) {
        return screen.getTitle().getContents() instanceof TranslatableContents translatable && "container.enderchest".equals(translatable.getKey());
    }

    /** Client tick: copies the watched screen's contents; finishes it once another screen (not a peek) took over. */
    public static void tick(Minecraft minecraft) {
        Watched current = watched;
        if (current == null) {
            return;
        }

        if (minecraft.gui.screen() == current.screen()) {
            snapshot(current, false);
        } else if (!(minecraft.gui.screen() instanceof PeekScreen)) {
            snapshot(current, true);
            watched = null;
        }
    }

    public static void reset() {
        watched = null;
        lastUsedPos = null;
    }

    private static void snapshot(Watched current, boolean closing) {
        InventoryPreview module = InventoryPreview.active();
        if (module == null) {
            return;
        }

        List<ItemStack> slots = containerSlots(current.screen().getMenu());
        if (current.ender()) {
            if (module.on(InventoryPreview.ENDER_CHEST) && !slots.isEmpty()) {
                // In memory every tick (the tooltip of the open screen stays current); on disk once, at close.
                EnderChestCache.store(slots, closing);
            }
            return;
        }

        if (!module.on(InventoryPreview.MEMORY) || current.pos() == null || current.dimension() == null || slots.isEmpty()) {
            return;
        }

        int columns = columns(current.screen().getMenu(), slots.size());
        ContainerMemory.Entry entry = new ContainerMemory.Entry(current.screen().getTitle().getString(), slots, columns, System.currentTimeMillis());
        ContainerMemory.put(GlobalPos.of(current.dimension(), current.pos()), entry);
        if (current.otherHalf() != null) {
            ContainerMemory.put(GlobalPos.of(current.dimension(), current.otherHalf()), entry);
        }
    }

    /** Copies of the menu's slots that are not the player's inventory, in menu order. */
    public static List<ItemStack> containerSlots(AbstractContainerMenu menu) {
        List<ItemStack> slots = new ArrayList<>();
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory)) {
                slots.add(slot.getItem().copy());
            }
        }
        return slots;
    }

    private static int columns(AbstractContainerMenu menu, int count) {
        if (menu instanceof DispenserMenu) {
            return 3;
        } else if (menu instanceof HopperMenu) {
            return 5;
        }
        return count % 9 == 0 ? 9 : Math.min(count, 9);
    }
}
