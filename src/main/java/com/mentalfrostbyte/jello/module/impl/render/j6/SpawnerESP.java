package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.BlockEntityTracker;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * SpawnerESP (render wave, no upstream code): mob spawners, coloured by whether they are active. A spawner is active
 * while a player is within its activation range (16 blocks unless the server set another): only then does it spawn,
 * and only then does the client turn the mob inside it, which is what this reads.
 * <p>Look follows ChestESP Box: an α .14 box and a .6 wire, drawn through walls. "Show range" adds the activation
 * radius as a ring at the spawner's height. Scanned on the client thread every {@link #SCAN_INTERVAL} ticks.
 */
public class SpawnerESP extends Module {
    private static final int SCAN_INTERVAL = 10;
    private static final double ACTIVATION_RANGE = 16.0;

    private final NumberSetting<Float> range;
    private final ColorSetting activeColor;
    private final ColorSetting inactiveColor;
    private final BooleanSetting showRange;
    private final List<Spawner> spawners = new ArrayList<>();
    private int ticks = 0;

    private record Spawner(BlockPos pos, boolean active) {
    }

    public SpawnerESP() {
        super(ModuleCategory.RENDER, "SpawnerESP", "Shows mob spawners, active and inactive");
        this.registerSetting(this.range = new NumberSetting<>("Range", "How far away spawners are shown", 64.0F, 16.0F, 256.0F, 8.0F));
        this.registerSetting(this.activeColor = new ColorSetting("Active color", "Spawners with a player in range", 0xFF3BFF6E));
        this.registerSetting(this.inactiveColor = new ColorSetting("Inactive color", "Spawners no one is near", 0xFFFF3B3B));
        this.registerSetting(this.showRange = new BooleanSetting("Show range", "A ring as far as a spawner wakes up", false));
    }

    @Override
    public void onEnable() {
        this.spawners.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.spawners.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.spawners.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }

        this.spawners.clear();
        double max = this.range.getCurrentValue();
        double maxSq = max * max;
        for (BlockEntity blockEntity : BlockEntityTracker.loaded()) {
            if (blockEntity instanceof SpawnerBlockEntity spawner && blockEntity.getBlockPos().distToCenterSqr(mc.player.position()) <= maxSq) {
                BaseSpawner logic = spawner.getSpawner();
                // The client turns the mob only while a player is in range; otherwise the two angles match.
                this.spawners.add(new Spawner(blockEntity.getBlockPos(), logic.getSpin() != logic.getOSpin()));
            }
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.spawners.isEmpty()) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        int active = this.activeColor.getCurrentValue();
        int inactive = this.inactiveColor.getCurrentValue();
        boolean rings = this.showRange.getCurrentValue();
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.0F);
            for (Spawner spawner : this.spawners) {
                int color = spawner.active() ? active : inactive;
                double x = spawner.pos().getX() - cam.x;
                double y = spawner.pos().getY() - cam.y;
                double z = spawner.pos().getZ() - cam.z;
                AABB box = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0);
                world.box(box, RenderUtil.applyAlpha(color, 0.14F));
                world.wireBox(box, RenderUtil.applyAlpha(color, 0.6F));
                if (rings) {
                    world.circle(x + 0.5, y + 0.5, z + 0.5, ACTIVATION_RANGE, RenderUtil.applyAlpha(color, 0.4F));
                }
            }
        }
    }
}
