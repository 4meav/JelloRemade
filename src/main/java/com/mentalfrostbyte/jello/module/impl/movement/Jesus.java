package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.impl.movement.util.MoveEvents;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventBlockCollision;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventStep;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.AutoMLG;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import com.mentalfrostbyte.mixin.movement.LocalPlayerAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * Port of upstream {@code movement/Jesus}. Fluids below the feet get a collision shape through
 * {@link EventBlockCollision}; the move handler swims up and snaps onto the surface.
 * <ul>
 *   <li>26.x: {@code Material.WATER/LAVA/SEA_GRASS} became fluid-state checks; {@code isMaterialInBB} became
 *       {@code containsAnyLiquid}; {@code jumpTicks} is {@code noJumpDelay}; {@code lastReportedPosY} is
 *       {@code LocalPlayer.yLast}.</li>
 *   <li>Basic is P1, Dolphin is P2 (old NCP bounce), both kept.</li>
 *   <li>Motion/Jump only act on servers, as upstream ({@code getCurrentServerData() != null}).</li>
 * </ul>
 */
@InDevelopment
public class Jesus extends Module {
    private static final double[] DOLPHIN_BOUNCE = {
            0.499, 0.484, 0.468, 0.436, 0.404, 0.372, 0.34, 0.308, 0.276, 0.244, 0.212, 0.18, 0.166, 0.166, 0.156, 0.123,
            0.135, 0.111, 0.086, 0.098, 0.073, 0.048, 0.06, 0.036, 0.0106, 0.015, 0.0, 0.0, 0.0, -0.013, -0.045, -0.077,
            -0.109
    };

    public int liquidTicks;
    private int dolphinTicks;

    public Jesus() {
        super(ModuleCategory.MOVEMENT, "Jesus", "Where's the scientific proof?");
        this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Basic", "Dolphin"));
        this.registerSetting(new BooleanSetting("Swim up", "Automatically swim up", true));
    }

    /** Gives liquid blocks under the feet a solid top. May run off the client thread (CR-M2-5): reads only. */
    @EventTarget
    public void onBlockCollision(EventBlockCollision event) {
        if (mc.level == null || mc.player == null || isMlgActive()) {
            return;
        }

        BlockPos pos = event.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty() && !state.is(Blocks.SEAGRASS)) {
            return;
        }

        double feet = mc.player.getY();
        if (pos.getY() >= feet - (feet % 0.5 != 0.0 ? 0.0 : 0.5)) {
            return;
        }

        if (this.isInLiquid(mc.player.getBoundingBox()) || mc.player.isShiftKeyDown() || mc.player.fallDistance > 10.0) {
            return;
        }

        event.setVoxelShape(fluid.getAmount() > 3 ? Shapes.block() : Shapes.empty());
    }

    @EventTarget
    public void onMotion(EventMotion event) {
        if (!event.isPre() || mc.level == null || mc.getCurrentServer() == null) {
            return;
        }

        if (isWalkingOnLiquid() && !this.isInLiquid(mc.player.getBoundingBox())) {
            ((LivingEntityAccessor) mc.player).sigma$setNoJumpDelay(0);
            this.liquidTicks++;
            if (this.liquidTicks % 2 == 0) {
                event.setY(event.getY() - 0.001);
            }
        } else {
            this.liquidTicks = mc.player.onGround() ? 0 : 1;
        }
    }

    @EventTarget
    @LowerPriority
    public void onMove(EventMove event) {
        if (mc.level == null || isMlgActive()) {
            return;
        }

        if (this.isInLiquid(mc.player.getBoundingBox()) && !mc.player.isShiftKeyDown()) {
            FluidState fluid = mc.level.getFluidState(mc.player.blockPosition());
            if (!fluid.isEmpty() && fluid.getOwnHeight() > 0.4) {
                if (this.getBooleanValueFromSettingName("Swim up")) {
                    event.setY(0.13);
                }

                if (!this.isInLiquid(mc.player.getBoundingBox().move(0.0, event.getY(), 0.0))) {
                    event.setY((int) mc.player.getY() + 1 - mc.player.getY());
                    mc.player.setOnGround(true);
                    this.liquidTicks = 1;
                }
            }
            return;
        }

        if (isWalkingOnLiquid() && event.getY() != -0.0784000015258789 && event.getY() != MovementUtil.getJumpValue()) {
            event.setY(-0.078);
        }

        if ("Dolphin".equals(this.getStringSettingValueByName("Mode"))) {
            this.dolphin(event);
        }

        Vec3 motion = mc.player.getDeltaMovement();
        mc.player.setDeltaMovement(motion.x, event.getY(), motion.z);
    }

    @EventTarget
    public void onJump(EventJump event) {
        if (mc.level != null && mc.getCurrentServer() != null && isWalkingOnLiquid()) {
            if (this.liquidTicks % 2 != 0) {
                event.cancelled = true;
            }

            event.setStrafeSpeed(0.2);
        }
    }

    @EventTarget
    public void onStep(EventStep event) {
        if (event.getHeight() >= 0.2 && isWalkingOnLiquid()) {
            event.cancelled = true;
        }
    }

    /** Used by Speed modes: walking on a liquid surface (and not swimming). */
    @Override
    public boolean isEnabled2() {
        return this.isEnabled() && mc.player != null && isWalkingOnLiquid() && !mc.player.isInWater();
    }

    private void dolphin(EventMove event) {
        if (this.dolphinTicks > 0) {
            if (BlockUtil.isAboveBounds(mc.player, 0.001F)) {
                this.dolphinTicks = 0;
                return;
            }

            if (mc.player.isShiftKeyDown() || mc.player.verticalCollision) {
                this.dolphinTicks = 0;
                return;
            }

            MoveEvents.setMotion(event, 0.25 + MovementUtil.getSmartSpeed() * 0.05);
            this.dolphinTicks++;
            double y = this.dolphinBounce(this.dolphinTicks);
            if (y != -999.0) {
                ((LocalPlayerAccessor) mc.player).sigma$setYLast(0.0);
                event.setY(y);
            }
        } else if (isWalkingOnLiquid() && this.liquidTicks % 2 == 0) {
            this.dolphinTicks++;
            double y = this.dolphinBounce(this.dolphinTicks);
            MoveEvents.setMotion(event, 0.25);
            if (y != -999.0) {
                event.setY(y);
            }
        }
    }

    private double dolphinBounce(int tick) {
        int index = tick - 1;
        return index >= 0 && index < DOLPHIN_BOUNCE.length ? DOLPHIN_BOUNCE[index] : -999.0;
    }

    private boolean isInLiquid(AABB box) {
        return mc.level.containsAnyLiquid(box);
    }

    private static boolean isMlgActive() {
        AutoMLG mlg = Client.getInstance().getModule(AutoMLG.class);
        return mlg != null && mlg.isEnabled() && mlg.isPlacing();
    }

    /** True when every collision just under the feet comes from a liquid (or seagrass) block. */
    public static boolean isWalkingOnLiquid() {
        if (mc.player == null || mc.level == null) {
            return false;
        }

        AABB box = mc.player.getBoundingBox().move(0.0, -0.001, 0.0);
        boolean any = false;
        for (VoxelShape shape : mc.level.getBlockCollisions(mc.player, box)) {
            any = true;
            Block block = mc.level.getBlockState(BlockPos.containing(shape.bounds().getCenter())).getBlock();
            if (block != Blocks.WATER && block != Blocks.LAVA && block != Blocks.AIR && block != Blocks.SEAGRASS && block != Blocks.TALL_SEAGRASS) {
                return false;
            }
        }

        return any;
    }
}
