package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** {@link TellWorld} read from Minecraft, the waypoint store and Jello AI's history. Client thread only. */
public final class GameTellWorld implements TellWorld {
    /** Mobs Minecraft files under "misc" that a player would still call mobs. */
    private static final Set<String> MISC_MOBS = Set.of("minecraft:villager", "minecraft:wandering_trader",
            "minecraft:iron_golem", "minecraft:snow_golem", "minecraft:copper_golem");
    /** Pickaxes, best first. */
    private static final List<String> PICKAXES = List.of("netherite", "diamond", "iron", "copper", "stone", "golden", "wooden");
    private static final int MAIN_SLOTS = 36;

    private final Minecraft mc = Minecraft.getInstance();

    @Override
    public ResourceKey<Level> dimension() {
        return this.mc.level != null ? this.mc.level.dimension() : Level.OVERWORLD;
    }

    @Override
    public List<Place> places() {
        List<Place> places = new ArrayList<>();
        for (Waypoint waypoint : W2Services.waypoints().all()) {
            places.add(new Place(waypoint.name(), waypoint.pos(), waypoint.yKnown(), waypoint.dim(),
                    WaypointIcons.HOME.equals(waypoint.icon())));
        }
        return places;
    }

    @Override
    public List<String> recentPlaces() {
        List<String> names = new ArrayList<>();
        for (JobRecord record : JelloAi.get().history()) {
            JobSpec spec = record.spec();
            if (spec instanceof JobSpec.GoTo || spec instanceof JobSpec.Stash) {
                names.add(spec.label());
            }
        }
        return names;
    }

    private static Optional<Block> block(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? Optional.empty() : BuiltInRegistries.BLOCK.getOptional(key);
    }

    @Override
    public BlockKind blockKind(String blockId) {
        Optional<Block> found = block(blockId);
        if (found.isEmpty()) {
            return BlockKind.MISSING;
        }
        Block block = found.get();
        if (block.defaultBlockState().isAir()) {
            return BlockKind.AIR;
        } else if (block instanceof LiquidBlock) {
            return BlockKind.LIQUID;
        } else if (block.defaultDestroyTime() < 0) {
            return BlockKind.UNBREAKABLE;
        }
        return BlockKind.OK;
    }

    @Override
    public String blockName(String blockId) {
        return block(blockId).map(block -> block.getName().getString()).orElse(blockId);
    }

    private static Optional<EntityType<?>> entity(String id) {
        Identifier key = Identifier.tryParse(id);
        return key == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(key);
    }

    @Override
    public EntityKind entityKind(String entityId) {
        Optional<EntityType<?>> found = entity(entityId);
        if (found.isEmpty()) {
            return EntityKind.MISSING;
        }
        // Players are "misc", so they are not mobs here.
        return found.get().getCategory() != MobCategory.MISC || MISC_MOBS.contains(entityId) ? EntityKind.MOB : EntityKind.NOT_MOB;
    }

    @Override
    public String entityName(String entityId) {
        return entity(entityId).map(type -> type.getDescription().getString()).orElse(entityId);
    }

    @Override
    public List<String> onlinePlayers() {
        ClientPacketListener connection = this.mc.getConnection();
        List<String> names = new ArrayList<>();
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                names.add(info.getProfile().name());
            }
        }
        return names;
    }

    @Override
    public String selfName() {
        return this.mc.player != null ? this.mc.player.getGameProfile().name() : "";
    }

    @Override
    public @Nullable Place chest(boolean take, List<String> items) {
        JobSpec.Place chest = com.mentalfrostbyte.jello.ai.jobs.KnownChests.pick(take, items);
        return chest == null ? null : new Place(chest.name(), chest.pos(), true, chest.dimension(), false);
    }

    @Override
    public String storage() {
        return com.mentalfrostbyte.jello.ai.storage.Storage.label();
    }

    @Override
    public @Nullable String schematic() {
        com.mentalfrostbyte.jello.schematic.PlacementView view = com.mentalfrostbyte.jello.schematic.SchematicManager.get().activeView();
        return view == null ? null : view.schematic().name();
    }

    @Override
    public int minY() {
        return this.mc.level != null ? this.mc.level.getMinY() : -64;
    }

    @Override
    public int maxY() {
        return this.mc.level != null ? this.mc.level.getMinY() + this.mc.level.getHeight() : 320;
    }

    @Override
    public BlockPos feet() {
        return this.mc.player != null ? this.mc.player.blockPosition() : BlockPos.ZERO;
    }

    @Override
    public Direction facing() {
        return this.mc.player != null ? this.mc.player.getDirection() : Direction.NORTH;
    }

    @Override
    public @Nullable String design() {
        return com.mentalfrostbyte.jello.ai.design.Designer.get().currentName();
    }

    @Override
    public @Nullable String inventorySummary() {
        if (this.mc.player == null) {
            return null;
        }
        Inventory inventory = this.mc.player.getInventory();
        int free = 0;
        int best = PICKAXES.size();
        boolean torches = false;
        boolean food = false;
        for (int i = 0; i < MAIN_SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                free++;
                continue;
            }
            String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (path.endsWith("_pickaxe")) {
                int rank = PICKAXES.indexOf(path.substring(0, path.length() - "_pickaxe".length()));
                if (rank >= 0 && rank < best) {
                    best = rank;
                }
            }
            torches |= stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH);
            food |= stack.has(DataComponents.FOOD);
        }
        String pickaxe = best < PICKAXES.size() ? PICKAXES.get(best).replace("golden", "gold").replace("wooden", "wood") : "none";
        String slots = free == 0 ? "0" : free < 5 ? "1-4" : free < 10 ? "5-9" : free < 20 ? "10-19" : "20+";
        return String.format(Locale.ROOT, "pickaxe: %s, free slots: %s, torches: %s, food: %s",
                pickaxe, slots, torches ? "yes" : "no", food ? "yes" : "no");
    }
}
