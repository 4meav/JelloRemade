package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiPlaces;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.preview.ContainerMemory;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * What every screen says about a Farm job (boards f01 to f08): which crops, where, how long, what it does now, and the
 * chest and seeds it uses.
 */
public final class AiFarmWords {
    /** A waypoint this near a chest is the chest's name. */
    private static final double NAMED = 3.0;

    private AiFarmWords() {
    }

    // ------------------------------------------------------------------------------------------------ crops

    /** "all crops", "wheat", "wheat and carrots", "wheat, carrots and 2 more". */
    public static String crops(List<JobSpec.Crop> crops) {
        int n = crops.size();
        if (n == 0 || n == JobSpec.Crop.values().length) {
            return t("ai.farming.all", "all crops");
        }

        String first = AiGrammar.cropWord(crops.getFirst());
        if (n == 1) {
            return first;
        }

        String second = AiGrammar.cropWord(crops.get(1));
        return switch (n) {
            case 2 -> t("ai.farming.two", "{0} and {1}", first, second);
            case 3 -> t("ai.farming.three", "{0}, {1} and {2}", first, second, AiGrammar.cropWord(crops.get(2)));
            default -> t("ai.farming.more", "{0}, {1} and {2} more", first, second, n - 2);
        };
    }

    /** "Wheat", "Nether wart": a crop's name on a tile. */
    public static String name(JobSpec.Crop crop) {
        String word = AiGrammar.cropWord(crop);
        return word.isEmpty() ? word : word.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + word.substring(1);
    }

    /** The item a crop shows as. */
    public static String item(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT -> "minecraft:wheat";
            case CARROTS -> "minecraft:carrot";
            case POTATOES -> "minecraft:potato";
            case BEETROOT -> "minecraft:beetroot";
            case NETHER_WART -> "minecraft:nether_wart";
            case SUGAR_CANE -> "minecraft:sugar_cane";
            case MELON -> "minecraft:melon";
            case PUMPKIN -> "minecraft:pumpkin";
            case COCOA -> "minecraft:cocoa_beans";
            case SWEET_BERRIES -> "minecraft:sweet_berries";
        };
    }

    /** "28 ripe", "12 to cut" for sugar cane. */
    public static String ripe(JobSpec.Crop crop, int n) {
        return crop == JobSpec.Crop.SUGAR_CANE ? t("ai.farming.to_cut", "{0} to cut", AiWords.num(n))
                : t("ai.farming.ripe", "{0} ripe", AiWords.num(n));
    }

    /** "52 carrots · 28 wheat · 28 potatoes · 62 more": the biggest {@code shown} kinds, then the rest together. */
    public static String byCrop(Map<JobSpec.Crop, Integer> counts, int shown) {
        return String.join(" · ", kinds(counts, shown));
    }

    /** {@link #byCrop} as a sentence's list: "52 carrots, 28 wheat, 28 potatoes and 62 more". */
    public static String byCropList(Map<JobSpec.Crop, Integer> counts, int shown) {
        List<String> parts = kinds(counts, shown);
        if (parts.size() < 2) {
            return String.join("", parts);
        }

        return t("ai.farming.two", "{0} and {1}", String.join(", ", parts.subList(0, parts.size() - 1)), parts.getLast());
    }

    /** Crops by how many of each, most first, without the ones there are none of. */
    public static List<Map.Entry<JobSpec.Crop, Integer>> most(Map<JobSpec.Crop, Integer> counts) {
        List<Map.Entry<JobSpec.Crop, Integer>> most = new ArrayList<>(counts.entrySet());
        most.removeIf(e -> e.getValue() <= 0);
        most.sort(Map.Entry.<JobSpec.Crop, Integer>comparingByValue().reversed().thenComparing(Map.Entry::getKey));
        return most;
    }

    private static List<String> kinds(Map<JobSpec.Crop, Integer> counts, int shown) {
        List<Map.Entry<JobSpec.Crop, Integer>> most = most(counts);
        List<String> parts = new ArrayList<>();
        int rest = 0;
        for (Map.Entry<JobSpec.Crop, Integer> e : most) {
            if (parts.size() < shown) {
                parts.add(t("ai.farming.n_crop", "{0} {1}", AiWords.num(e.getValue()), AiGrammar.cropWord(e.getKey())));
            } else {
                rest += e.getValue();
            }
        }

        if (rest > 0) {
            parts.add(t("ai.farming.n_more", "{0} more", AiWords.num(rest)));
        }

        return parts;
    }

    // ------------------------------------------------------------------------------------------------ where and how

    /** The radius of a job made by {@link JobSpec.Farm#around}, or -1 for a box of two corners. */
    public static int radius(JobSpec.Farm farm) {
        int r = farm.sizeX() / 2;
        return farm.sizeX() == farm.sizeZ() && farm.sizeX() == r * 2 + 1 && r >= 1
                && farm.sizeY() == Math.min(r, JobSpec.Farm.AROUND_HEIGHT) * 2 + 1 ? r : -1;
    }

    /** "Around you · 20 blocks", or the box: "28 × 17". */
    public static String where(JobSpec.Farm farm) {
        int r = radius(farm);
        return r > 0 ? t("ai.farming.around", "Around you · {0} blocks", r) : farm.sizeX() + " × " + farm.sizeZ();
    }

    /** "once" or "keeps farming". */
    public static String how(JobSpec.Farm farm) {
        return farm.keep() ? t("ai.detail.farm_keep", "keeps farming") : t("ai.farming.once", "once");
    }

    /** The running job's word: "Harvesting", "Replanting", "Storing", "Waiting". */
    public static String stage(AiStatus.Farming.Stage stage) {
        return switch (stage) {
            case HARVESTING -> t("ai.farming.harvesting", "Harvesting");
            case REPLANTING -> t("ai.farming.replanting", "Replanting");
            case STORING -> t("ai.farming.storing", "Storing");
            case WAITING -> t("ai.farming.waiting", "Waiting");
        };
    }

    /** The stages that take turns every second or so: Jello plants each crop back right after cutting it. */
    private static final long HOLD_MS = 1_200L;
    private static long followed = Long.MIN_VALUE;
    private static AiStatus.Farming.@Nullable Stage held;
    private static long changingSince;
    private static int waitRound;
    private static double longestWait;
    private static @Nullable BlockPos storedIn;

    /**
     * Once a tick, for what the engine's numbers leave out: where the round's count starts, how long the wait for the
     * next crop was at first, the chest the harvest went into, and a stage word that doesn't flicker.
     */
    public static void follow(AiStatus status) {
        follow(status, System.currentTimeMillis());
    }

    static void follow(AiStatus status, long now) {
        AiStatus.Farming f = status.farming();
        if (f == null) {
            return;
        }

        if (status.jobId() != followed) {
            followed = status.jobId();
            held = null;
            changingSince = 0L;
            waitRound = -1;
            storedIn = null;
        }

        inRound(status);
        AiStatus.Farming.Stage stage = f.stage();
        if (held == null || stage == held || !takesTurns(stage) || !takesTurns(held)) {
            held = stage;
            changingSince = 0L;
        } else if (changingSince == 0L) {
            changingSince = now;
        } else if (now - changingSince >= HOLD_MS) {
            held = stage;
            changingSince = 0L;
        }

        if (stage == AiStatus.Farming.Stage.STORING && f.chest() != null) {
            storedIn = f.chest();
        }

        if (stage == AiStatus.Farming.Stage.WAITING) {
            longestWait = Math.max(waitRound == f.round() ? longestWait : 0.0, f.waitTicks());
            waitRound = f.round();
        }
    }

    private static boolean takesTurns(AiStatus.Farming.Stage stage) {
        return stage == AiStatus.Farming.Stage.HARVESTING || stage == AiStatus.Farming.Stage.REPLANTING;
    }

    /** The stage to show: the engine's, but harvesting and replanting change only once one of them lasts. */
    public static AiStatus.Farming.@Nullable Stage stage(AiStatus status) {
        AiStatus.Farming f = status.farming();
        if (f == null) {
            return null;
        }

        return status.jobId() == followed && held != null && takesTurns(f.stage()) && takesTurns(held) ? held : f.stage();
    }

    /** Keep farming's wait for regrowth: the engine's phase is PLANNING then, as it has nothing to do yet, or GUIDING. */
    public static boolean waiting(AiStatus status) {
        return status.farming() != null && status.farming().stage() == AiStatus.Farming.Stage.WAITING
                && (status.phase() == AiStatus.Phase.PLANNING || status.phase() == AiStatus.Phase.RUNNING || status.phase() == AiStatus.Phase.GUIDING);
    }

    /** How much of the wait for the next crop is over, 0 to 1, or -1 when that isn't known. */
    public static float waited(AiStatus status) {
        AiStatus.Farming f = status.farming();
        if (f == null || f.waitTicks() < 0 || status.jobId() != followed || waitRound != f.round() || longestWait <= 0.0) {
            return -1.0F;
        }

        return (float) Math.max(0.0, Math.min(1.0, 1.0 - f.waitTicks() / longestWait));
    }

    /** The chest this job put some of its harvest in, or null when it stored nothing. */
    public static @Nullable BlockPos storedIn(long jobId) {
        return jobId == followed ? storedIn : null;
    }

    /** "1 round", "3 rounds". */
    public static String rounds(int n) {
        return n == 1 ? t("ai.farming.round_1", "1 round") : t("ai.farming.rounds_n", "{0} rounds", AiWords.num(n));
    }

    /** Why a farm ended before its time ("The chest is full"), or what it left ("No seeds left for some crops"); else null. */
    public static @Nullable String shortReason(@Nullable String reason, AiStatus.Farming f) {
        if (reason == null || reason.isBlank()) {
            return null;
        }

        // the engine ends every farm with its own count line, and puts the rest before or after it
        String summary = com.mentalfrostbyte.jello.i18n.JelloText.t("ai.farm.summary", "Harvested {0}, replanted {1}", f.harvested(), f.replanted());
        StringBuilder out = new StringBuilder();
        for (String part : reason.split(" · ")) {
            if (!part.equals(summary)) {
                out.append(out.isEmpty() ? "" : " · ").append(part);
            }
        }

        return out.isEmpty() ? null : out.toString();
    }

    /** "Harvested 170 crops". */
    public static String harvested(int n) {
        return n == 0 ? t("ai.farming.harvested_none", "Nothing was ripe") : n == 1 ? t("ai.farming.harvested_one", "Harvested 1 crop") : t("ai.farming.harvested", "Harvested {0} crops", AiWords.num(n));
    }

    /** "wheat seeds": what plants a crop back. */
    private static String seeds(JobSpec.@Nullable Crop crop) {
        Item seed = crop == null ? null : FarmCrops.seed(crop);
        return seed == null ? t("ai.farming.seeds", "seeds")
                : AiWords.lowerName(AiKit.itemName(BuiltInRegistries.ITEM.getKey(seed).toString()));
    }

    /** The farm's chest and the seeds it has: "Farm chest has 128 wheat seeds.", or "" when that isn't known. */
    public static String chestSeeds(JobSpec.Farm farm, AiStatus.Farming f) {
        BlockPos chest = f.chest() != null ? f.chest() : farm.chest() != null ? farm.chest() : storedIn;
        Item seed = f.seedsOut() == null ? null : FarmCrops.seed(f.seedsOut());
        int n = chest == null || seed == null ? 0 : inChest(chest, seed);
        if (n == 0) {
            return "";
        }

        String name = chestName(chest);
        return name != null ? t("ai.farming.chest_has", "{0} has {1} {2}.", name, AiWords.num(n), seeds(f.seedsOut()))
                : t("ai.farming.the_chest_has", "The chest has {0} {1}.", AiWords.num(n), seeds(f.seedsOut()));
    }

    /** "Out of wheat seeds: 12 spots are left bare." */
    public static String noSeeds(AiStatus.Farming f) {
        String what = seeds(f.seedsOut());
        return f.replantsLeft() == 1 ? t("ai.farming.no_seeds_one", "Out of {0}: 1 spot is left bare.", what)
                : t("ai.farming.no_seeds_n", "Out of {0}: {1} spots are left bare.", what, AiWords.num(f.replantsLeft()));
    }

    private static long roundJob = Long.MIN_VALUE;
    private static int round;
    private static int roundBase;
    private static int harvestedSeen;

    /**
     * Crops harvested in the round it is on. The engine counts the whole job and finds ripe crops round by round, so the
     * count at each round's start is kept here as the rounds go by.
     */
    public static int inRound(AiStatus status) {
        AiStatus.Farming f = status.farming();
        if (f == null) {
            return 0;
        }

        if (status.jobId() != roundJob) {
            roundJob = status.jobId();
            round = f.round();
            // first seen in a later round: at most what this round found can be from it
            roundBase = f.round() <= 1 ? 0 : Math.max(0, f.harvested() - f.ripeFound());
        } else if (f.round() != round) {
            round = f.round();
            roundBase = harvestedSeen;
        }

        harvestedSeen = f.harvested();
        return Math.max(0, f.harvested() - roundBase);
    }

    /** "386 farmland", "170 ripe crops", "1 chest" for a scan's sentence. */
    public static String[] found(FarmScan scan) {
        int ripe = scan.ripe();
        int chests = scan.chests().size();
        return new String[]{t("ai.farming.n_farmland", "{0} farmland", AiWords.num(scan.farmland())),
                ripe == 1 ? t("ai.farming.ripe_one", "1 ripe crop") : t("ai.farming.ripe_n", "{0} ripe crops", AiWords.num(ripe)),
                chests == 0 ? t("ai.farming.chest_none", "no chest") : chests == 1 ? t("ai.farming.chest_one", "1 chest")
                        : t("ai.farming.chest_n", "{0} chests", AiWords.num(chests))};
    }

    // ------------------------------------------------------------------------------------------------ the chest

    /** The waypoint on or beside a chest gives it its name ("Farm chest"), or null. */
    public static @Nullable String chestName(@Nullable BlockPos chest) {
        if (chest == null || Minecraft.getInstance() == null || !W2Services.inWorld()) {
            return null;
        }

        String name = null;
        double best = NAMED * NAMED + 0.01;
        for (AiPlaces.Place p : AiPlaces.all()) {
            double d = p.pos().distSqr(chest);
            if (p.yKnown() && d < best && p.kind() != AiPlaces.DEATH && p.kind() != AiPlaces.PORTAL) {
                best = d;
                name = p.name();
            }
        }

        return name;
    }

    /** Its name, or "Chest". */
    public static String chestTitle(@Nullable BlockPos chest) {
        String name = chestName(chest);
        return name != null ? name : t("ai.farming.chest", "Chest");
    }

    /** Its name, or "the chest", inside a sentence. */
    public static String theChest(@Nullable BlockPos chest) {
        String name = chestName(chest);
        return name != null ? name : t("ai.farming.the_chest", "the chest");
    }

    /** "13 m · 19 slots free": the free slots only of a chest opened since joining. */
    public static String chestFacts(BlockPos chest) {
        String away = AiWords.distance(W2Services.distanceTo(chest, W2Services.playerDimension(), true));
        int free = freeSlots(chest);
        return free < 0 ? away : away + " · " + (free == 1 ? t("ai.farming.slot_free", "1 slot free")
                : t("ai.farming.slots_free", "{0} slots free", free));
    }

    /** {@link #theChest} where there is little room: a long name is "the chest". */
    public static String shortChest(@Nullable BlockPos chest) {
        String name = theChest(chest);
        return name.length() <= 14 ? name : t("ai.farming.the_chest", "the chest");
    }

    /** How many of an item are in a chest the player opened since joining; 0 when that isn't known. */
    public static int inChest(BlockPos chest, Item item) {
        ContainerMemory.Entry entry = W2Services.inWorld() ? ContainerMemory.get(GlobalPos.of(W2Services.playerDimension(), chest)) : null;
        return entry == null ? 0 : entry.slots().stream().filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    /** Empty slots of a chest the player opened since joining, or -1. */
    public static int freeSlots(BlockPos chest) {
        ContainerMemory.Entry entry = ContainerMemory.get(GlobalPos.of(W2Services.playerDimension(), chest));
        return entry == null ? -1 : (int) entry.slots().stream().filter(ItemStack::isEmpty).count();
    }

    // ------------------------------------------------------------------------------------------------ supplies

    /** The seed to count for a farm: the crop in hand's, else its first crop's that is planted back; null for none. */
    public static @Nullable Item seed(JobSpec.Farm farm, JobSpec.@Nullable Crop now) {
        if (now != null && replants(now)) {
            return FarmCrops.seed(now);
        }

        for (JobSpec.Crop crop : JobSpec.Crop.values()) {
            if (farm.farms(crop) && replants(crop)) {
                return FarmCrops.seed(crop);
            }
        }

        return null;
    }

    /** The crop whose seeds to count: the one in hand, else (between two crops) the one cut most that is planted back. */
    public static JobSpec.@Nullable Crop seedCrop(AiStatus.@Nullable Farming f) {
        if (f == null || f.crop() != null) {
            return f == null ? null : f.crop();
        }

        return most(f.byCrop()).stream().map(Map.Entry::getKey).filter(AiFarmWords::replants).findFirst().orElse(null);
    }

    /** Crops Jello plants back from what it picks; the others grow back by themselves. */
    public static boolean replants(JobSpec.Crop crop) {
        return switch (crop) {
            case WHEAT, CARROTS, POTATOES, BEETROOT, NETHER_WART, COCOA -> true;
            case SUGAR_CANE, MELON, PUMPKIN, SWEET_BERRIES -> false;
        };
    }

    /** How many of an item the player carries. */
    public static int carried(@Nullable Item item) {
        Minecraft mc = Minecraft.getInstance();
        if (item == null || mc.player == null) {
            return 0;
        }

        Inventory inventory = mc.player.getInventory();
        int n = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                n += stack.getCount();
            }
        }

        return n;
    }

    public static int boneMeal() {
        return carried(Items.BONE_MEAL);
    }
}
