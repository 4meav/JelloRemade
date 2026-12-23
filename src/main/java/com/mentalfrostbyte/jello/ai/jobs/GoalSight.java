package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.world.item.Item;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

/**
 * What the goal agent is shown (CR-B5-AI-AGENT): the game as text, built on the client thread. {@link #sight} goes with
 * every question; the rest answer the look tools ({@code look_around}, {@code find_blocks}, {@code read_screen},
 * {@code modules}).
 */
final class GoalSight {
    private GoalSight() {
    }

    /** Blocks look_around names: stations, portals and beds (containers come from their block entities). */
    private static final Set<String> USEFUL = Set.of("minecraft:crafting_table", "minecraft:nether_portal",
            "minecraft:end_portal", "minecraft:anvil", "minecraft:smithing_table", "minecraft:enchanting_table",
            "minecraft:grindstone", "minecraft:stonecutter", "minecraft:loom", "minecraft:cartography_table",
            "minecraft:fletching_table", "minecraft:brewing_stand", "minecraft:respawn_anchor", "minecraft:lodestone");

    /** The placed schematic, how far it is built and what it still takes past the bag; null when none is loaded. */
    private static @Nullable String schematic(LocalPlayer player) {
        SchematicManager manager = SchematicManager.get();
        PlacementView view = manager.activeView();
        if (view == null) {
            return null;
        }
        BuildProgress progress = manager.progress();
        List<String> need = new ArrayList<>();
        Map<Item, KnownStock.Held> chests = KnownStock.near(player);
        for (Materials.Entry e : manager.materials()) {
            long more = e.need() - e.have();
            if (more > 0 && need.size() < 30) {
                KnownStock.Held held = chests.get(e.item());
                need.add(more + " " + BuiltInRegistries.ITEM.getKey(e.item())
                        + (held != null ? " (known chests hold " + held.count() + ")" : ""));
            }
        }
        return "\"" + view.schematic().name() + "\" placed at " + xyz(view.min()) + ", " + progress.correct() + " of "
                + progress.total() + " blocks built; still missing from the bag: " + (need.isEmpty() ? "nothing" : String.join(", ", need));
    }

    /** The loaded schematic: its name, and the plan's step that builds it. */
    record Loaded(String name, GoalAgent.PlanStep step) {
    }

    /** The loaded schematic, or null. Client thread. */
    static @Nullable Loaded loaded() {
        PlacementView view = SchematicManager.get().activeView();
        return view == null ? null : new Loaded(view.schematic().name(), new GoalAgent.PlanStep(JelloText.t("ai.goal.build", "Build “{0}”", view.schematic().name()),
                JelloText.t("ai.goal.build_detail", "The loaded schematic at {0} · {1} blocks", xyz(view.min()), view.schematic().blockCount()),
                "minecraft:writable_book"));
    }

    /** The question's text: the goal, the state of the game, the plan and what happened. */
    static String sight(JobSpec.Goal goal, int have, List<GoalAgent.PlanStep> plan, int current, List<String> history,
                        int calls, @Nullable String portalBack) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        StringBuilder b = new StringBuilder();
        b.append("GOAL: ").append(goal.task() != null ? goal.task() : goal.label()).append('\n');
        if (!goal.item().isEmpty()) {
            b.append("Progress: ").append(have).append(" of ").append(goal.count()).append(' ').append(goal.item())
                    .append(" (counting the bag").append(goal.chest() != null ? " and what went into the chest" : "").append(")\n");
        }
        if (goal.chest() != null) {
            BlockPos c = goal.chest().pos();
            b.append("Their chest: \"").append(goal.chest().name()).append("\" at ").append(xyz(c)).append(" in ")
                    .append(dim(goal.chest().dimension().identifier().getPath())).append('\n');
        }
        b.append("When done: ").append(goal.away().whenDone().name().toLowerCase(Locale.ROOT).replace('_', ' '))
                .append(" (Jello does this itself after finish)");
        if (goal.away().whenDone() == JobSpec.Away.WhenDone.GO_HOME) {
            Waypoint home = JelloAiEngine.homeAnywhere(level != null ? level.dimension() : null);
            if (home == null) {
                b.append("; no home is saved, so it stays where it is");
            } else {
                b.append("; home is \"").append(home.name()).append("\" in the ").append(dim(home.dim().identifier().getPath()))
                        .append(" at ").append(xyz(home.pos()));
                if (level != null && !home.dim().equals(level.dimension())) {
                    b.append(": go back through a portal before finish (else Jello goes back through the last one itself)");
                }
            }
        }
        b.append('\n');
        b.append("Questions asked so far: ").append(calls).append(" of ").append(GoalAgent.MAX_CALLS).append('\n');
        if (player == null || level == null) {
            return b.append("Not in a world.\n").toString();
        }
        b.append("\nNOW\n");
        long day = level.getOverworldClockTime();
        b.append("Clock: ").append(java.time.LocalTime.now().withNano(0).withSecond(0)).append(" real; game time ")
                .append(day % 24000).append(" of 24000 (").append(day % 24000 < 12500 ? "day" : "night").append(")\n");
        b.append("Where: ").append(dim(level.dimension().identifier().getPath())).append(" at ").append(xyz(player.blockPosition()))
                .append(", standing on ").append(id(level.getBlockState(player.blockPosition().below()).getBlock()))
                .append(", in ").append(level.getBiome(player.blockPosition()).unwrapKey().map(k -> k.identifier().getPath()).orElse("?"))
                .append('\n');
        if (portalBack != null) {
            b.append("Way back: ").append(portalBack).append('\n');
        }
        b.append("Health ").append(Math.round(player.getHealth())).append("/").append(Math.round(player.getMaxHealth()))
                .append(", food ").append(player.getFoodData().getFoodLevel()).append("/20, armour ")
                .append(player.getArmorValue()).append(player.isOnFire() ? ", ON FIRE" : "")
                .append(player.isUnderWater() ? ", under water" : "").append('\n');
        b.append("Wearing: ");
        List<String> worn = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
            ItemStack s = player.getItemBySlot(slot);
            if (!s.isEmpty()) {
                worn.add(slot.getName() + " " + stack(s));
            }
        }
        b.append(worn.isEmpty() ? "nothing" : String.join(", ", worn)).append('\n');
        b.append("Hand: ").append(player.getMainHandItem().isEmpty() ? "empty" : stack(player.getMainHandItem()))
                .append(" (hotbar slot ").append(player.getInventory().getSelectedSlot()).append(")\n");
        b.append("Bag: ").append(bag(player.getInventory())).append('\n');
        AbstractContainerMenu menu = player.containerMenu;
        if (menu != player.inventoryMenu) {
            b.append("Screen open: ").append(screenTitle(mc)).append(" (use read_screen)\n");
        }
        b.append("Near (16 blocks): ").append(brief(level, player)).append('\n');
        List<String> places = new ArrayList<>();
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.type() == Waypoint.Type.DEATH) {
                continue;
            }
            places.add("\"" + w.name() + "\" " + dim(w.dim().identifier().getPath()) + " " + xyz(w.pos())
                    + (w.type() == Waypoint.Type.PORTAL ? " (portal)" : ""));
            if (places.size() >= 20) {
                break;
            }
        }
        b.append("Saved places: ").append(places.isEmpty() ? "none" : String.join("; ", places)).append('\n');
        String schematic = schematic(player);
        if (schematic != null) {
            b.append("Schematic: ").append(schematic).append('\n');
        }
        List<String> on = new ArrayList<>();
        if (Client.getInstance().moduleManager != null) {
            for (Module m : Client.getInstance().moduleManager.getModules()) {
                if (m.isEnabled()) {
                    on.add(m.getName());
                }
            }
        }
        b.append("Modules on: ").append(on.isEmpty() ? "none" : String.join(", ", on)).append('\n');
        b.append("Server: ").append(mc.isLocalServer() ? "singleplayer" : "multiplayer")
                .append(ServerLocks.active() ? " (it has rules: some modules are locked)" : "").append('\n');

        b.append("\nPLAN\n");
        if (plan.isEmpty()) {
            b.append("None yet: write one with plan.\n");
        }
        for (int i = 0; i < plan.size(); i++) {
            b.append(i).append(i < current ? " done " : i == current ? " NOW  " : " next ").append(plan.get(i).label()).append('\n');
        }
        b.append("\nWHAT HAPPENED (oldest first)\n");
        if (history.isEmpty()) {
            b.append("Nothing yet: this is the first turn.\n");
        }
        for (String h : history) {
            b.append(h).append('\n');
        }
        b.append("\nCall plan if it changed, and one action.");
        return b.toString();
    }

    // ---- the look tools ----

    /** Entities and useful blocks within {@code radius}, nearest first; numbers are entity ids. */
    static String lookAround(int radius) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return "not in a world";
        }
        int r = Math.max(8, Math.min(64, radius <= 0 ? 32 : radius));
        List<Entity> near = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e != player && e.distanceTo(player) <= r) {
                near.add(e);
            }
        }
        near.sort(Comparator.comparingDouble(e -> e.distanceTo(player)));
        StringBuilder b = new StringBuilder("Entities:");
        int n = 0;
        for (Entity e : near) {
            if (++n > 30) {
                b.append("\n  (").append(near.size() - 30).append(" more)");
                break;
            }
            b.append("\n  #").append(e.getId()).append(' ').append(entity(e)).append(" at ").append(xyz(e.blockPosition()))
                    .append(", ").append(Math.round(e.distanceTo(player))).append(" m");
        }
        if (near.isEmpty()) {
            b.append(" none");
        }
        b.append("\nBlocks:");
        List<String> blocks = new ArrayList<>();
        BlockPos me = player.blockPosition();
        int cr = Math.min(r, 24);
        for (int cx = (me.getX() - cr) >> 4; cx <= (me.getX() + cr) >> 4; cx++) {
            for (int cz = (me.getZ() - cr) >> 4; cz <= (me.getZ() + cr) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos p = be.getBlockPos();
                    if (p.distManhattan(me) <= cr * 2 && p.closerThan(me, cr)) {
                        blocks.add(id(be.getBlockState().getBlock()) + " at " + xyz(p));
                    }
                }
            }
        }
        for (String found : find(level, me, USEFUL, cr, 2)) {
            blocks.add(found);
        }
        b.append(blocks.isEmpty() ? " none of note" : "\n  " + String.join("\n  ", blocks.subList(0, Math.min(40, blocks.size()))));
        return b.toString();
    }

    /** The nearest loaded blocks of {@code ids}. */
    static String findBlocks(List<String> ids, int radius) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return "not in a world";
        }
        Set<String> want = new HashSet<>();
        for (String id : ids) {
            want.add(id.contains(":") ? id : "minecraft:" + id);
        }
        List<String> found = find(level, player.blockPosition(), want, Math.max(8, Math.min(128, radius <= 0 ? 64 : radius)), 12);
        return found.isEmpty() ? "none loaded within " + radius + " blocks" : String.join("; ", found);
    }

    /** Up to {@code most} of each... nearest blocks of {@code ids} within {@code radius}, as "id at x y z (n m)". */
    static List<String> find(ClientLevel level, BlockPos from, Set<String> ids, int radius, int most) {
        Set<Block> blocks = new HashSet<>();
        for (String id : ids) {
            Identifier key = Identifier.tryParse(id);
            if (key != null && BuiltInRegistries.BLOCK.containsKey(key)) {
                blocks.add(BuiltInRegistries.BLOCK.getValue(key));
            }
        }
        if (blocks.isEmpty()) {
            return List.of();
        }
        List<BlockPos> hits = new ArrayList<>();
        int minY = level.getMinY();
        for (int cx = (from.getX() - radius) >> 4; cx <= (from.getX() + radius) >> 4; cx++) {
            for (int cz = (from.getZ() - radius) >> 4; cz <= (from.getZ() + radius) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    LevelChunkSection section = sections[si];
                    if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> blocks.contains(s.getBlock()))) {
                        continue;
                    }
                    int baseY = minY + si * 16;
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                BlockState s = section.getBlockState(x, y, z);
                                if (blocks.contains(s.getBlock())) {
                                    BlockPos p = new BlockPos((cx << 4) + x, baseY + y, (cz << 4) + z);
                                    if (p.closerThan(from, radius)) {
                                        hits.add(p);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        hits.sort(Comparator.comparingDouble(p -> p.distSqr(from)));
        List<String> out = new ArrayList<>();
        java.util.Map<Block, Integer> per = new java.util.HashMap<>();
        for (BlockPos p : hits) {
            Block block = level.getBlockState(p).getBlock();
            if (per.merge(block, 1, Integer::sum) > most) {
                continue;
            }
            out.add(id(block) + " at " + xyz(p) + " (" + Math.round(Math.sqrt(p.distSqr(from))) + " m)");
        }
        return out;
    }

    /** The open screen: its title and slots (and a villager's offers). */
    static String readScreen() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return "not in a world";
        }
        AbstractContainerMenu menu = player.containerMenu;
        StringBuilder b = new StringBuilder();
        b.append(menu == player.inventoryMenu ? "No screen open; the player's own inventory:" : "Screen: " + screenTitle(mc)
                + " (" + menu.getClass().getSimpleName() + ")");
        if (!menu.getCarried().isEmpty()) {
            b.append("\nOn the cursor: ").append(stack(menu.getCarried()));
        }
        b.append("\nSlots (number: item; bag = the player's own):");
        for (Slot slot : menu.slots) {
            boolean own = slot.container == player.getInventory();
            if (own && !slot.hasItem()) {
                continue;
            }
            b.append("\n  ").append(slot.index).append(": ").append(slot.hasItem() ? stack(slot.getItem()) : "empty")
                    .append(own ? " (bag)" : "");
        }
        if (menu instanceof MerchantMenu merchant) {
            b.append("\nOffers (trade number: price -> result):");
            int i = 0;
            for (MerchantOffer offer : merchant.getOffers()) {
                b.append("\n  ").append(i++).append(": ").append(stack(offer.getCostA()));
                if (!offer.getCostB().isEmpty()) {
                    b.append(" + ").append(stack(offer.getCostB()));
                }
                b.append(" -> ").append(stack(offer.getResult())).append(offer.isOutOfStock() ? " (sold out)" : "");
            }
        }
        return b.toString();
    }

    /** Jello's modules, with which are on and which the server's rules lock. */
    static String modules(@Nullable String category) {
        if (Client.getInstance().moduleManager == null) {
            return "no modules";
        }
        StringBuilder b = new StringBuilder();
        for (Module m : Client.getInstance().moduleManager.getModules()) {
            String cat = m.getCategory().name();
            if (category != null && !category.isBlank() && !cat.equalsIgnoreCase(category.trim())) {
                continue;
            }
            b.append(m.getName()).append(" [").append(cat.toLowerCase(Locale.ROOT)).append("] ")
                    .append(m.isEnabled() ? "ON" : "off").append(ServerLocks.locked(m) ? " (locked here)" : "")
                    .append(": ").append(GoalAgent.clip(m.getDescription(), 70)).append('\n');
        }
        return b.length() == 0 ? "no modules in that category" : b.toString();
    }

    // ---- words ----

    private static String brief(ClientLevel level, LocalPlayer player) {
        int hostile = 0;
        int animals = 0;
        int items = 0;
        List<String> players = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e == player || e.distanceTo(player) > 16) {
                continue;
            }
            if (e instanceof Player p) {
                players.add(p.getGameProfile().name());
            } else if (e instanceof Enemy) {
                hostile++;
            } else if (e instanceof ItemEntity) {
                items++;
            } else if (e instanceof LivingEntity) {
                animals++;
            }
        }
        return hostile + " hostile, " + animals + " other mobs, " + items + " dropped items"
                + (players.isEmpty() ? "" : ", players " + String.join(", ", players)) + " (look_around for more)";
    }

    static String bag(Inventory inventory) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Bag.SLOTS; i++) {
            ItemStack s = inventory.getItem(i);
            if (!s.isEmpty()) {
                out.add(i + ":" + stack(s));
            }
        }
        int free = 0;
        for (int i = 0; i < Bag.SLOTS; i++) {
            if (inventory.getItem(i).isEmpty()) {
                free++;
            }
        }
        return (out.isEmpty() ? "empty" : String.join(", ", out)) + " (" + free + " free slots; 0-8 hotbar)";
    }

    static String stack(ItemStack s) {
        String id = Bag.id(s).replace("minecraft:", "");
        StringBuilder b = new StringBuilder(id);
        if (s.getCount() > 1) {
            b.append(" x").append(s.getCount());
        }
        if (s.isDamageableItem()) {
            b.append(" (").append(s.getMaxDamage() - s.getDamageValue()).append("/").append(s.getMaxDamage()).append(")");
        }
        if (s.isEnchanted()) {
            b.append(" enchanted");
        }
        return b.toString();
    }

    private static String entity(Entity e) {
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        StringBuilder b = new StringBuilder();
        if (e instanceof Player p) {
            b.append("player ").append(p.getGameProfile().name());
        } else if (e instanceof ItemEntity item) {
            b.append("item ").append(stack(item.getItem()));
        } else {
            b.append(type);
            if (e.hasCustomName() && e.getCustomName() != null) {
                b.append(" \"").append(e.getCustomName().getString()).append('"');
            }
        }
        if (e instanceof LivingEntity living && !(e instanceof Player)) {
            b.append(" (").append(Math.round(living.getHealth())).append(" hp").append(e instanceof Enemy ? ", hostile" : "")
                    .append(living.isBaby() ? ", baby" : "").append(")");
        }
        return b.toString();
    }

    static String screenTitle(Minecraft mc) {
        net.minecraft.client.gui.screens.Screen screen = mc.gui.screen();
        return screen != null ? screen.getTitle().getString() : "a screen";
    }

    static String xyz(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString().replace("minecraft:", "");
    }

    static String dim(String path) {
        return switch (path) {
            case "overworld" -> "Overworld";
            case "the_nether" -> "Nether";
            case "the_end" -> "End";
            default -> path;
        };
    }
}
