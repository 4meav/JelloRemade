package com.mentalfrostbyte.jello.ai.storage;

import com.mentalfrostbyte.jello.ai.jobs.AiItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TrappedChestBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Finds a room's containers and what the frames and signs on them name. Client thread. */
public final class StorageScan {
    /**
     * A container as a block: a double chest is one, named by its lower half.
     *
     * @param labels item ids and groups its frames and signs name, of those the player lets it follow
     * @param framed the ones of them an item frame names
     * @param shut   a block on top keeps the chest from opening
     */
    public record Found(BlockPos pos, @Nullable BlockPos otherHalf, String block, boolean shulker, int size, Set<String> labels, Set<String> framed,
                        boolean leftOut, boolean shut) {
        public boolean covers(BlockPos p) {
            return this.pos.equals(p) || p.equals(this.otherHalf);
        }

        /** In use: neither left out nor shut. */
        public boolean usable() {
            return !this.leftOut && !this.shut;
        }
    }

    private StorageScan() {
    }

    /** Chests, barrels and shulker boxes; not trapped chests, ender chests, hoppers or furnaces. */
    public static boolean storage(BlockState state) {
        return state.getBlock() instanceof ChestBlock && !(state.getBlock() instanceof TrappedChestBlock)
                || state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof ShulkerBoxBlock;
    }

    /** The one container {@code pos} belongs to: the lower half of a double chest. */
    public static BlockPos main(Level level, BlockPos pos) {
        BlockPos other = otherHalf(level, pos);
        return other != null && other.compareTo(pos) < 0 ? other : pos.immutable();
    }

    private static @Nullable BlockPos otherHalf(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? ChestBlock.getConnectedBlockPos(pos, state) : null;
    }

    /** False while a part of the room isn't loaded: what can't be seen can't be counted. */
    public static boolean loaded(Level level, StorageRoom room) {
        for (int cx = room.min().getX() >> 4; cx <= room.max().getX() >> 4; cx++) {
            for (int cz = room.min().getZ() >> 4; cz <= room.max().getZ() >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The room's containers in the loaded chunks, in a fixed order. */
    public static List<Found> find(Level level, StorageRoom room) {
        List<Found> out = new ArrayList<>();
        Set<BlockPos> done = new HashSet<>();
        for (int cx = room.min().getX() >> 4; cx <= room.max().getX() >> 4; cx++) {
            for (int cz = room.min().getZ() >> 4; cz <= room.max().getZ() >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockPos p : List.copyOf(level.getChunk(cx, cz).getBlockEntities().keySet())) {
                    if (room.contains(p) && storage(level.getBlockState(p)) && done.add(main(level, p))) {
                        out.add(found(level, room, main(level, p)));
                    }
                }
            }
        }
        out.sort(Comparator.comparing(Found::pos));
        return out;
    }

    private static Found found(Level level, StorageRoom room, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos other = otherHalf(level, pos);
        boolean chest = state.getBlock() instanceof ChestBlock;
        StorageStore store = StorageStore.current();
        Set<String> framed = new LinkedHashSet<>();
        Set<String> labels = new LinkedHashSet<>();
        for (BlockPos half : other == null ? List.of(pos) : List.of(pos, other)) {
            if (store == null || store.is(StorageSwitch.FRAMES)) {
                framed.addAll(frames(level, half));
            }
            if (store == null || store.is(StorageSwitch.SIGNS)) {
                labels.addAll(signs(level, half));
            }
        }
        labels.addAll(framed);
        boolean out = room.leftOut().stream().anyMatch(p -> p.equals(pos) || p.equals(other));
        boolean shut = chest && (ChestBlock.isChestBlockedAt(level, pos) || other != null && ChestBlock.isChestBlockedAt(level, other));
        return new Found(pos, other, state.getBlock().getName().getString(), state.getBlock() instanceof ShulkerBoxBlock,
                other != null ? 54 : 27, labels, framed, out, shut);
    }

    private static Set<String> frames(Level level, BlockPos pos) {
        Set<String> out = new LinkedHashSet<>();
        for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, new AABB(pos).inflate(1))) {
            if (!frame.getItem().isEmpty() && frame.getPos().relative(frame.getDirection().getOpposite()).equals(pos)) {
                out.add(KindBook.id(frame.getItem()));
            }
        }
        return out;
    }

    private static Set<String> signs(Level level, BlockPos pos) {
        Set<String> out = new LinkedHashSet<>();
        for (Direction side : Direction.values()) {
            BlockPos at = pos.relative(side);
            BlockState state = level.getBlockState(at);
            boolean on = side == Direction.UP ? state.getBlock() instanceof StandingSignBlock
                    : state.getBlock() instanceof WallSignBlock && state.getValue(WallSignBlock.FACING) == side;
            if (on && level.getBlockEntity(at) instanceof SignBlockEntity sign) {
                for (var slot : net.minecraft.world.level.block.entity.SignTextSlot.values()) {
                    out.addAll(words(sign.getText(slot).getMessages(false).stream().map(Component::getString).toList()));
                }
            }
        }
        return out;
    }

    /** What a sign's lines name: all of it as one name, else each line or part of one that is an item or a group. */
    static Set<String> words(List<String> lines) {
        Set<String> out = new LinkedHashSet<>();
        String whole = String.join(" ", lines).strip().replaceAll("\\s+", " ");
        if (!name(whole, out)) {
            for (String line : lines) {
                if (!name(line, out)) {
                    for (String part : line.split("(?i)[,/&+]|\\band\\b")) {
                        name(part, out);
                    }
                }
            }
        }
        return out;
    }

    private static boolean name(String said, Set<String> out) {
        String w = said.strip();
        if (w.isEmpty()) {
            return false;
        }
        String group = StorageGroups.word(w);
        if (group != null) {
            out.add(group);
            return true;
        }
        List<String> ids = AiItems.ids(w);
        out.addAll(ids);
        return !ids.isEmpty();
    }
}
