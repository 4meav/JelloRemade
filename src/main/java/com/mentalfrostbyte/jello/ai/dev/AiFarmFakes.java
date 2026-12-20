package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The farm states of boards f03 to f05 for captures ({@code ai fake farm…}): the board's counts, with the work marked on
 * the real crops around the player.
 */
final class AiFarmFakes {
    private AiFarmFakes() {
    }

    static void set(Minecraft mc, AiFakeEngine f, String state, long now) {
        boolean rounds = state.equals("farm-round") || state.equals("farm-wait"); // keep farming with a chest picked
        BlockPos me = f.origin;
        BlockPos chest = FarmScan.around(me, 20).nearestChest();
        JobSpec.Farm farm = JobSpec.Farm.around(me, 20, List.of(), true, rounds ? chest : null, false, rounds || state.equals("farm-stuck"),
                "all crops");
        Map<JobSpec.Crop, Integer> cut = new EnumMap<>(JobSpec.Crop.class);
        cut.put(JobSpec.Crop.WHEAT, 28);
        cut.put(JobSpec.Crop.CARROTS, 34);
        AiStatus.Phase phase = AiStatus.Phase.RUNNING;
        AiStatus.SafetyStop stop = null;
        AiStatus.Stuck stuck = null;
        JobRecord done = null;
        List<AiChoice> choices = List.of();
        String message = null;
        AiStatus.Farming farming;
        int used = 27;
        switch (state) {
            case "farm" -> farming = new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, 62, 44, 170, 4, JobSpec.Crop.CARROTS, 1,
                    4800, JobSpec.Crop.WHEAT, null, -1, cut, null, 0);
            case "farm-replant" -> {
                cut.put(JobSpec.Crop.CARROTS, 52);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.REPLANTING, 80, 74, 170, 6, JobSpec.Crop.CARROTS, 1, 4800,
                        JobSpec.Crop.WHEAT, null, -1, cut, null, 0);
            }
            case "farm-store", "farm-round" -> { // farm-round: keep farming's trip after a round, with room left
                boolean full = state.equals("farm-store");
                used = full ? 35 : 27;
                message = full ? "Inventory full: putting the harvest away" : "Round done: putting the harvest away";
                cut.put(JobSpec.Crop.CARROTS, 52);
                cut.put(JobSpec.Crop.POTATOES, 24);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.STORING, 104, 98, 170, 0, null, 1, 4800, JobSpec.Crop.WHEAT,
                        chest, chest == null ? -1 : 13, cut, null, 0);
            }
            case "farm-wait" -> {
                phase = AiStatus.Phase.PLANNING; // as the engine has it while nothing is ripe
                message = "Waiting for crops to grow";
                all(cut);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.WAITING, 170, 138, 0, 0, null, 1, 4800, JobSpec.Crop.WHEAT, null, -1,
                        cut, null, 0);
            }
            case "farm-seeds" -> {
                phase = AiStatus.Phase.SAFETY_STOP;
                stop = new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.NO_SEEDS, null, null);
                choices = chest != null ? List.of(AiChoice.TAKE_FROM_CHEST, AiChoice.LEAVE_BARE, AiChoice.STOP)
                        : List.of(AiChoice.LEAVE_BARE, AiChoice.STOP);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.REPLANTING, 152, 108, 170, 12, null, 1, 4800, JobSpec.Crop.WHEAT,
                        null, -1, cut, JobSpec.Crop.WHEAT, 0);
            }
            case "farm-stuck" -> {
                phase = AiStatus.Phase.STUCK;
                stuck = new AiStatus.Stuck("A fence closes off the last row.", false,
                        List.of(new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.AGAIN, 2),
                                new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.WIDER, 4)), me.offset(6, 0, 12), 8);
                choices = List.of(AiChoice.SKIP_THEM, AiChoice.RETRY, AiChoice.STOP);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, 142, 110, 170, 0, JobSpec.Crop.SWEET_BERRIES, 1, 4800,
                        JobSpec.Crop.WHEAT, null, -1, cut, null, 3);
            }
            default -> {
                phase = AiStatus.Phase.DONE;
                all(cut);
                farming = new AiStatus.Farming(AiStatus.Farming.Stage.HARVESTING, 170, 138, 170, 0, null, 1, 4800, JobSpec.Crop.WHEAT,
                        null, -1, cut, null, 0);
                Map<String, Integer> loot = new LinkedHashMap<>();
                loot.put("minecraft:wheat", 28);
                loot.put("minecraft:carrot", 148);
                loot.put("minecraft:potato", 81);
                loot.put("minecraft:beetroot", 20);
                loot.put("minecraft:nether_wart", 31);
                loot.put("minecraft:sugar_cane", 24);
                loot.put("minecraft:melon_slice", 19);
                loot.put("minecraft:pumpkin", 4);
                loot.put("minecraft:cocoa_beans", 6);
                loot.put("minecraft:sweet_berries", 25);
                done = f.record(farm, JobRecord.Outcome.DONE, null, now - 372_000L, now, 410, loot, null);
                f.history.addFirst(done);
            }
        }

        boolean over = phase == AiStatus.Phase.DONE;
        AiStatus.Supplies supplies = new AiStatus.Supplies(used, 36, null, -1, -1, null, 0, "minecraft:bread", 9, null, 0);
        f.route = over ? RouteView.NONE : route(mc, f, me, farming.stage());
        f.status = new AiStatus(phase, over ? done.id() : 41, farm, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1,
                f.route.toBreak().size(), f.route.toPlace().size(), now - 128_000L, message, null, over ? null : supplies, stop, stuck, done,
                false, choices, farming);
        if (!over) {
            f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
        }
    }

    private static void all(Map<JobSpec.Crop, Integer> cut) {
        cut.put(JobSpec.Crop.CARROTS, 52);
        cut.put(JobSpec.Crop.POTATOES, 28);
        cut.put(JobSpec.Crop.BEETROOT, 20);
        cut.put(JobSpec.Crop.NETHER_WART, 10);
        cut.put(JobSpec.Crop.SUGAR_CANE, 12);
        cut.put(JobSpec.Crop.MELON, 4);
        cut.put(JobSpec.Crop.PUMPKIN, 4);
        cut.put(JobSpec.Crop.COCOA, 2);
        cut.put(JobSpec.Crop.SWEET_BERRIES, 10);
    }

    /** The nearest ripe crops to cut and the nearest bare farmland to plant, as a Farm job's route gives them. */
    private static RouteView route(Minecraft mc, AiFakeEngine f, BlockPos me, AiStatus.Farming.@Nullable Stage stage) {
        List<BlockPos> cut = new ArrayList<>();
        List<BlockPos> plant = new ArrayList<>();
        if (mc.level != null && stage != AiStatus.Farming.Stage.WAITING) {
            EnumSet<JobSpec.Crop> every = EnumSet.allOf(JobSpec.Crop.class);
            for (BlockPos p : BlockPos.betweenClosed(me.offset(-20, -3, -20), me.offset(20, 3, 20))) {
                if (FarmCrops.harvest(mc.level::getBlockState, p, every) != null) {
                    cut.add(p.immutable());
                } else if (FarmCrops.soft(mc.level.getBlockState(p)) && mc.level.getBlockState(p.above()).isAir()) {
                    plant.add(p.above());
                }
            }

            Comparator<BlockPos> near = Comparator.comparingDouble(p -> p.distSqr(me));
            cut.sort(near);
            plant.sort(near);
        }

        List<BlockPos> path = cut.isEmpty() ? List.of() : AiDevHarness.ground(mc, AiFakeEngine.line(me, cut.getFirst(), 0.0F, 1));
        return new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, path, List.of(), 0,
                List.copyOf(cut.subList(0, Math.min(32, cut.size()))), List.copyOf(plant.subList(0, Math.min(4, plant.size()))),
                cut.isEmpty() ? null : cut.getFirst(), List.of(), List.of(), null, List.of(), path.size(), -1, 0, 0, false, false, 3, null, null);
    }
}
