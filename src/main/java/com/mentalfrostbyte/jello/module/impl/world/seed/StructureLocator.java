package com.mentalfrostbyte.jello.module.impl.world.seed;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.util.client.render.theme.WaypointColors;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

/**
 * {@code .locate}: the nearest structures of a kind, computed from the seed. Candidates come from each structure set's
 * placement (random spread grids, stronghold rings), and a candidate counts when 26.3's {@code createStructures} would
 * start the structure there: the placement's frequency and exclusion zone, the weighted pick among the set's structures
 * (fortress or bastion), and the structure's own generation point and biome check, run against the seed's noise.
 * The search walks spread grids ring by ring as vanilla {@code /locate} does.
 */
public final class StructureLocator {
    /** {@code sigma:waypoint} chat button: adds the structure as a waypoint (handled on the client, never sent). */
    public static final Identifier WAYPOINT_CLICK = Identifier.fromNamespaceAndPath("sigma", "waypoint");
    private static final int MAX_RADIUS = 100;

    /** Short names for structure tags and structures. */
    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    static {
        ALIASES.put("village", "#minecraft:village");
        ALIASES.put("stronghold", "minecraft:stronghold");
        ALIASES.put("fortress", "minecraft:fortress");
        ALIASES.put("bastion", "minecraft:bastion_remnant");
        ALIASES.put("end_city", "minecraft:end_city");
        ALIASES.put("endcity", "minecraft:end_city");
        ALIASES.put("monument", "minecraft:monument");
        ALIASES.put("mansion", "minecraft:mansion");
        ALIASES.put("outpost", "minecraft:pillager_outpost");
        ALIASES.put("ancient_city", "minecraft:ancient_city");
        ALIASES.put("trial_chambers", "minecraft:trial_chambers");
        ALIASES.put("desert_pyramid", "minecraft:desert_pyramid");
        ALIASES.put("jungle_pyramid", "minecraft:jungle_pyramid");
        ALIASES.put("witch_hut", "minecraft:swamp_hut");
        ALIASES.put("igloo", "minecraft:igloo");
        ALIASES.put("shipwreck", "#minecraft:shipwreck");
        ALIASES.put("ruined_portal", "#minecraft:ruined_portal");
        ALIASES.put("ocean_ruin", "#minecraft:ocean_ruin");
        ALIASES.put("mineshaft", "#minecraft:mineshaft");
        ALIASES.put("buried_treasure", "minecraft:buried_treasure");
        ALIASES.put("trail_ruins", "minecraft:trail_ruins");
    }

    /** A structure start: where {@code /locate} reports it (chunk corner plus the placement's offset, Y 0). */
    public record Found(ResourceKey<Structure> structure, ChunkPos chunk, BlockPos pos, double distance) {
        public String name() {
            return this.structure.identifier().getPath();
        }
    }

    private StructureLocator() {
    }

    /** The short names {@code .locate} accepts besides structure ids and {@code #tags}. */
    public static Set<String> aliases() {
        return ALIASES.keySet();
    }

    /** The structures {@code query} names in the loaded registries (an alias, a structure id or a {@code #tag}). */
    public static List<Holder<Structure>> resolve(SeedWorld.Dimension dimension, String query) {
        String text = ALIASES.getOrDefault(query.toLowerCase(Locale.ROOT), query.toLowerCase(Locale.ROOT));
        Registry<Structure> structures = dimension.registries().lookupOrThrow(Registries.STRUCTURE);
        if (text.startsWith("#")) {
            Identifier id = Identifier.tryParse(text.substring(1));
            if (id == null) {
                return List.of();
            }
            return structures.get(TagKey.create(Registries.STRUCTURE, id)).map(set -> set.stream().toList()).orElse(List.of());
        }
        Identifier id = Identifier.tryParse(text);
        return id == null ? List.of() : structures.get(ResourceKey.create(Registries.STRUCTURE, id)).<List<Holder<Structure>>>map(List::of).orElse(List.of());
    }

    /**
     * Up to {@code count} nearest starts of {@code wanted} to {@code from}, computed on the seed worldgen thread.
     * Empty when none is within vanilla {@code /locate}'s search radius.
     */
    public static CompletableFuture<List<Found>> locate(SeedWorld.Dimension dimension, List<Holder<Structure>> wanted, BlockPos from, int count) {
        return CompletableFuture.supplyAsync(() -> new Search(dimension, wanted, from).run(count), SeedWorld.EXECUTOR);
    }

    /**
     * Every start of {@code wanted} in the chunks {@code fromX..toX}, {@code fromZ..toZ} (inclusive), in no order. Computes on
     * the calling thread: not the game's.
     */
    public static List<Found> inArea(SeedWorld.Dimension dimension, List<Holder<Structure>> wanted, int fromX, int fromZ, int toX, int toZ) {
        return new Search(dimension, wanted, BlockPos.ZERO).area(fromX, fromZ, toX, toZ);
    }

    private static final class Search {
        private final SeedWorld.Dimension dimension;
        private final Set<Holder<Structure>> wanted;
        private final BlockPos from;
        private final Climate.Sampler sampler;
        private final @Nullable StructureTemplateManager templates;
        private final Map<StructurePlacement, List<StructureSet>> placements = new LinkedHashMap<>();

        Search(SeedWorld.Dimension dimension, List<Holder<Structure>> wanted, BlockPos from) {
            this.dimension = dimension;
            this.wanted = new LinkedHashSet<>(wanted);
            this.from = from;
            this.sampler = dimension.randomState().createClimateSampler(SamplerContext.builder().enableCaches().build());
            this.templates = SeedWorld.templates();
            for (Holder<StructureSet> set : dimension.structureState().possibleStructureSets()) {
                if (set.value().structures().stream().anyMatch(entry -> this.wanted.contains(entry.structure()))) {
                    this.placements.computeIfAbsent(set.value().placement(), placement -> new ArrayList<>()).add(set.value());
                }
            }
        }

        List<Found> run(int count) {
            TreeSet<Found> found = new TreeSet<>(Comparator.comparingDouble(Found::distance).thenComparing(found1 -> found1.chunk().pack()));
            List<Map.Entry<StructurePlacement, List<StructureSet>>> spread = new ArrayList<>();
            for (Map.Entry<StructurePlacement, List<StructureSet>> entry : this.placements.entrySet()) {
                if (entry.getKey() instanceof ConcentricRingsStructurePlacement rings) {
                    this.searchRings(rings, entry.getValue(), count, found);
                } else if (entry.getKey() instanceof RandomSpreadStructurePlacement) {
                    spread.add(entry);
                }
            }
            if (!spread.isEmpty()) {
                this.searchSpread(spread, count, found);
            }
            return found.stream().limit(count).toList();
        }

        List<Found> area(int fromX, int fromZ, int toX, int toZ) {
            List<Found> found = new ArrayList<>();
            for (Map.Entry<StructurePlacement, List<StructureSet>> entry : this.placements.entrySet()) {
                if (entry.getKey() instanceof ConcentricRingsStructurePlacement rings) {
                    List<ChunkPos> positions = this.dimension.structureState().getRingPositionsFor(rings);
                    for (ChunkPos chunk : positions == null ? List.<ChunkPos>of() : positions) {
                        if (chunk.x() >= fromX && chunk.x() <= toX && chunk.z() >= fromZ && chunk.z() <= toZ) {
                            this.check(rings, entry.getValue(), chunk, found);
                        }
                    }
                } else if (entry.getKey() instanceof RandomSpreadStructurePlacement spread) {
                    int spacing = spread.spacing();
                    for (int x = Math.floorDiv(fromX, spacing) * spacing; x <= toX; x += spacing) {
                        for (int z = Math.floorDiv(fromZ, spacing) * spacing; z <= toZ; z += spacing) {
                            ChunkPos chunk = spread.getPotentialStructureChunk(this.dimension.seed(), x, z);
                            if (chunk.x() >= fromX && chunk.x() <= toX && chunk.z() >= fromZ && chunk.z() <= toZ) {
                                this.check(spread, entry.getValue(), chunk, found);
                            }
                        }
                    }
                }
            }
            return found;
        }

        private void searchRings(ConcentricRingsStructurePlacement rings, List<StructureSet> sets, int count, TreeSet<Found> found) {
            List<ChunkPos> positions = this.dimension.structureState().getRingPositionsFor(rings);
            if (positions == null) {
                return;
            }
            List<ChunkPos> sorted = new ArrayList<>(positions);
            sorted.sort(Comparator.comparingDouble(chunk -> this.distance(rings.getLocatePos(chunk))));
            int added = 0;
            for (ChunkPos chunk : sorted) {
                if (added >= count) {
                    return;
                }
                if (this.check(rings, sets, chunk, found)) {
                    added++;
                }
            }
        }

        /** Vanilla's ring walk over each grid, one more ring after enough were found, since rings are not distance order. */
        private void searchSpread(List<Map.Entry<StructurePlacement, List<StructureSet>>> spread, int count, TreeSet<Found> found) {
            int chunkX = this.from.getX() >> 4;
            int chunkZ = this.from.getZ() >> 4;
            int extraRings = -1;
            for (int radius = 0; radius <= MAX_RADIUS; radius++) {
                for (Map.Entry<StructurePlacement, List<StructureSet>> entry : spread) {
                    RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) entry.getKey();
                    int spacing = placement.spacing();
                    for (int x = -radius; x <= radius; x++) {
                        boolean xEdge = x == -radius || x == radius;
                        for (int z = -radius; z <= radius; z++) {
                            if (!xEdge && z != -radius && z != radius) {
                                continue;
                            }
                            ChunkPos chunk = placement.getPotentialStructureChunk(this.dimension.seed(), chunkX + spacing * x, chunkZ + spacing * z);
                            this.check(placement, entry.getValue(), chunk, found);
                        }
                    }
                }
                if (extraRings < 0 && found.size() >= count) {
                    extraRings = 1;
                } else if (extraRings > 0 && --extraRings == 0) {
                    return;
                }
            }
        }

        /** Whether one of the wanted structures starts at {@code chunk}; adds it to {@code found}. */
        private boolean check(StructurePlacement placement, List<StructureSet> sets, ChunkPos chunk, Collection<Found> found) {
            if (!placement.isStructureChunk(this.dimension.structureState(), chunk.x(), chunk.z())) {
                return false;
            }
            for (StructureSet set : sets) {
                Holder<Structure> started = this.startedStructure(set, chunk);
                if (started != null && this.wanted.contains(started)) {
                    BlockPos pos = placement.getLocatePos(chunk);
                    found.add(new Found(started.unwrapKey().orElseThrow(), chunk, pos, this.distance(pos)));
                    return true;
                }
            }
            return false;
        }

        /** {@code ChunkGenerator.createStructures} for one set and chunk: which structure, if any, starts there. */
        private @Nullable Holder<Structure> startedStructure(StructureSet set, ChunkPos chunk) {
            List<StructureSet.StructureSelectionEntry> entries = set.structures();
            if (entries.size() == 1) {
                Holder<Structure> structure = entries.getFirst().structure();
                return this.canStart(structure, chunk) ? structure : null;
            }
            List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(entries);
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            random.setLargeFeatureSeed(this.dimension.seed(), chunk.x(), chunk.z());
            int total = 0;
            for (StructureSet.StructureSelectionEntry option : options) {
                total += option.weight();
            }
            while (!options.isEmpty()) {
                int choice = random.nextInt(total);
                int index = 0;
                for (StructureSet.StructureSelectionEntry option : options) {
                    choice -= option.weight();
                    if (choice < 0) {
                        break;
                    }
                    index++;
                }
                StructureSet.StructureSelectionEntry selected = options.get(index);
                if (this.canStart(selected.structure(), chunk)) {
                    return selected.structure();
                }
                options.remove(index);
                total -= selected.weight();
            }
            return null;
        }

        private boolean canStart(Holder<Structure> structure, ChunkPos chunk) {
            HolderSet<net.minecraft.world.level.biome.Biome> biomes = structure.value().biomes();
            Structure.GenerationContext context = new Structure.GenerationContext(this.dimension.registries(), this.dimension.generator(),
                    this.dimension.generator().getBiomeSource(), this.sampler, this.dimension.randomState(), this.templates,
                    this.dimension.seed(), chunk, this.dimension.height(), biomes::contains);
            try {
                return structure.value().findValidGenerationPoint(context).isPresent();
            } catch (RuntimeException e) {
                // a jigsaw structure without templates (no singleplayer server and no template access)
                return false;
            }
        }

        private double distance(BlockPos pos) {
            double dx = pos.getX() - this.from.getX();
            double dz = pos.getZ() - this.from.getZ();
            return Math.sqrt(dx * dx + dz * dz);
        }
    }

    /** The chat line for a result, with a button that adds it as a waypoint. */
    public static Component describe(Found found, ResourceKey<Level> level) {
        CompoundTag payload = new CompoundTag();
        payload.putString("name", prettyName(found.name()));
        payload.putInt("x", found.pos().getX());
        payload.putInt("z", found.pos().getZ());
        payload.putString("dim", level.identifier().toString());
        MutableComponent button = Component.literal(JelloText.t("modtext.locate.waypointButton", "[+ Waypoint]")).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent.Custom(WAYPOINT_CLICK, Optional.of(payload)))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(JelloText.t("modtext.locate.waypointHover", "Add a waypoint at {0} ~ {1}", found.pos().getX(), found.pos().getZ())))));
        return Component.literal(found.name() + "§8 " + found.pos().getX() + " ~ " + found.pos().getZ() + " §7(" + JelloText.t("modtext.locate.distance", "{0} blocks", Math.round(found.distance())) + ") ")
                .append(button);
    }

    /** Handles a click on a {@code .locate} waypoint button. Returns false for any other click. */
    public static boolean handleClick(ClickEvent event) {
        if (!(event instanceof ClickEvent.Custom custom) || !custom.id().equals(WAYPOINT_CLICK) || custom.payload().isEmpty()) {
            return false;
        }
        if (!(custom.payload().get() instanceof CompoundTag tag)) {
            return true;
        }
        Identifier dimId = Identifier.tryParse(tag.getStringOr("dim", "minecraft:overworld"));
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, dimId != null ? dimId : Level.OVERWORLD.identifier());
        String name = tag.getStringOr("name", "Structure");
        BlockPos pos = new BlockPos(tag.getIntOr("x", 0), WaypointStore.LEGACY_Y, tag.getIntOr("z", 0));
        Waypoint waypoint = Waypoint.create(name, pos, dim, WaypointColors.GRAY.color, WaypointIcons.PIN, Waypoint.Type.MANUAL).withPos(pos, false);
        WaypointStore.current().add(waypoint);
        MinecraftUtil.addChatMessage("§f[§6Jello§f]§7 " + JelloText.t("modtext.locate.added", "Added waypoint \"{0}\" at {1} ~ {2}", name, pos.getX(), pos.getZ()));
        return true;
    }

    private static String prettyName(String path) {
        StringBuilder name = new StringBuilder();
        for (String word : path.split("_")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.toString();
    }
}
