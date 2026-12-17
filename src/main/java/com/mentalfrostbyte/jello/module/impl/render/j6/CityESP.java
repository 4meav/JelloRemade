package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * CityESP (render wave, no upstream code): for the nearest enemy player, the blocks of their surround you can break
 * ("city"). A surround block is one of the four beside their feet that resists explosions (obsidian, ender chests,
 * anchors, ...); bedrock and other unbreakable blocks are left out. Blocks on obsidian or bedrock get the Crystal color:
 * once broken, a crystal fits in the gap, right next to the target.
 * <p>Look follows HoleESP: an α .14 box and a .6 wire, drawn through walls. Friends and bots are never targets.
 * Scanned on the client thread every {@link #SCAN_INTERVAL} ticks.
 */
public class CityESP extends Module {
    private static final int SCAN_INTERVAL = 2;
    /** Blast resistance of obsidian: a block this tough survives a crystal. */
    private static final float BLAST_PROOF = 600.0F;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private final NumberSetting<Float> range;
    private final ColorSetting color;
    private final ColorSetting crystalColor;
    private final List<City> cities = new ArrayList<>();
    private int ticks = 0;

    /** A breakable surround block; {@code crystal} when a crystal can stand in its place. */
    private record City(BlockPos pos, boolean crystal) {
    }

    public CityESP() {
        super(ModuleCategory.RENDER, "CityESP", "Shows which surround blocks of your target can be broken");
        this.registerSetting(this.range = new NumberSetting<>("Range", "How far away a target can be", 8.0F, 3.0F, 16.0F, 0.5F));
        this.registerSetting(this.color = new ColorSetting("Color", "Surround blocks you can break", 0xFFFF8A3B));
        this.registerSetting(this.crystalColor = new ColorSetting("Crystal color", "Breakable blocks a crystal can replace", 0xFFFF3B6E));
    }

    @Override
    public void onEnable() {
        this.cities.clear();
        this.ticks = 0;
    }

    @Override
    public void onDisable() {
        this.cities.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.cities.clear();
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null || this.ticks++ % SCAN_INTERVAL != 0) {
            return;
        }

        this.cities.clear();
        Player target = this.target();
        if (target == null) {
            return;
        }

        BlockPos feet = BlockPos.containing(target.getX(), target.getY() + 0.2, target.getZ());
        for (Direction side : SIDES) {
            BlockPos pos = feet.relative(side);
            if (breakableSurround(mc.level, pos)) {
                BlockState floor = mc.level.getBlockState(pos.below());
                this.cities.add(new City(pos, floor.is(Blocks.OBSIDIAN) || floor.is(Blocks.BEDROCK)));
            }
        }
    }

    /** The nearest living enemy player in range, or null. */
    private Player target() {
        FriendManager friends = Client.getInstance().friendManager;
        double max = this.range.getCurrentValue();
        double best = max * max;
        Player target = null;
        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isSpectator() || EspTargets.isBot(player)
                    || friends != null && friends.isFriend(player)) {
                continue;
            }

            double distance = player.distanceToSqr(mc.player);
            if (distance <= best) {
                best = distance;
                target = player;
            }
        }

        return target;
    }

    /** True for a blast-proof block that can still be mined. */
    static boolean breakableSurround(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return false;
        }

        BlockState state = level.getBlockState(pos);
        return !state.isAir() && state.getBlock().getExplosionResistance() >= BLAST_PROOF && state.getDestroySpeed(level, pos) >= 0.0F;
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.cities.isEmpty()) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        int plain = this.color.getCurrentValue();
        int crystal = this.crystalColor.getCurrentValue();
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.0F);
            for (City city : this.cities) {
                int color = city.crystal() ? crystal : plain;
                double x = city.pos().getX() - cam.x;
                double y = city.pos().getY() - cam.y;
                double z = city.pos().getZ() - cam.z;
                AABB box = new AABB(x, y, z, x + 1.0, y + 1.0, z + 1.0);
                world.box(box, RenderUtil.applyAlpha(color, 0.14F));
                world.wireBox(box, RenderUtil.applyAlpha(color, 0.6F));
            }
        }
    }
}
