package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.farm.FarmGuide;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

import java.util.Arrays;
import java.util.List;

/**
 * Farm where Jello Legit only guides (board f07, CR-B5-AI-FARM-GUIDE): marks the ripe crops, the row to take and the spots
 * to plant back, and the player does the work. It never moves or turns the player, presses no key, clicks nothing and
 * swaps nothing: it only looks at blocks.
 */
final class FarmGuideJob extends Job {
    private final JobSpec.Farm farm;
    private final FarmGuide guide;

    FarmGuideJob(JelloAiEngine ai, JobSpec.Farm farm) {
        super(ai, farm);
        this.farm = farm;
        this.guide = new FarmGuide(farm);
    }

    @Override
    Tick tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return Tick.RUNNING;
        }
        SeenMap seen = this.ai.seenOrNull();
        this.guide.tick(level::getBlockState, p -> level.hasChunk(p.getX() >> 4, p.getZ() >> 4), seen != null ? seen::seen : null);
        if (this.guide.settled() && this.guide.bare().isEmpty() && !this.farm.keep()) {
            return Tick.done(JelloText.t("ai.farm.summary", "Harvested {0}, replanted {1}", this.guide.harvested(), this.guide.replanted()));
        }
        return Tick.RUNNING;
    }

    /** Nothing is being driven: there is nothing to let go of. */
    @Override
    void pause() {
    }

    @Override
    void end() {
    }

    /**
     * The marks: {@code toBreak} the ripe crops, the row to take first, {@code toPlace} the spots to plant back. The path
     * runs along the row, from the end nearer to the player.
     */
    @Override
    RouteView route() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return RouteView.NONE;
        }
        BlockPos from = player.blockPosition();
        List<BlockPos> cut = this.guide.ripe(from, FarmJob.MARKS);
        List<BlockPos> plant = this.guide.bare().stream().limit(FarmJob.MARKS).map(FarmCrops.Replant::pos).toList();
        if (cut.isEmpty() && plant.isEmpty()) {
            return RouteView.NONE;
        }
        List<BlockPos> row = this.guide.row(from);
        List<BlockPos> path = row.size() > 1 ? row : List.of();
        RouteDetail.Move[] moves = new RouteDetail.Move[path.size()];
        Arrays.fill(moves, RouteDetail.Move.WALK);
        RouteDetail detail = path.isEmpty() ? RouteDetail.NONE : RouteDetail.of(moves, new float[path.size()], List.of(), List.of());
        return new RouteView(RouteView.State.READY, this.ai.dimension(), path, List.of(), 0, cut, plant, null, List.of(), List.of(),
                null, List.of(), -1, -1, 0, 0, false, false, 0, null, null, detail);
    }

    @Override
    AiStatus.Farming farming() {
        LocalPlayer player = Minecraft.getInstance().player;
        List<BlockPos> next = player == null ? List.of() : this.guide.ripe(player.blockPosition(), 1);
        List<FarmCrops.Replant> bare = this.guide.bare();
        JobSpec.Crop crop = !next.isEmpty() ? this.guide.cropAt(next.getFirst()) : !bare.isEmpty() ? bare.getFirst().crop() : null;
        AiStatus.Farming.Stage stage = !next.isEmpty() || bare.isEmpty() && !this.guide.settled() ? AiStatus.Farming.Stage.HARVESTING
                : !bare.isEmpty() ? AiStatus.Farming.Stage.REPLANTING : AiStatus.Farming.Stage.WAITING;
        return new AiStatus.Farming(stage, this.guide.harvested(), this.guide.replanted(), this.guide.found(), bare.size(), crop,
                this.guide.round(), this.guide.waitTicks(), this.guide.waitCrop(), null, -1, this.guide.byCrop(), null, 0);
    }
}
