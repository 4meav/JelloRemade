package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BreakIndicators (new parity module, no upstream code). Shows how far other players have got breaking a block, from
 * the server's block-destruction packets (stages 0-9; the server sends none for your own breaking). A box grows from
 * the block's centre with the stage and shifts from "Start Color" to "End Color". Drawn through walls, α .2 fill and
 * a .8 wire.
 * <p>
 * Packets arrive on the network thread and only touch the concurrent map. An entry ends when the server sends a stage
 * outside 0-9, or after {@link #TIMEOUT_MS} without an update (vanilla's 400 ticks).
 */
public class BreakIndicators extends Module {
    private static final long TIMEOUT_MS = 20_000L;

    private final ColorSetting startColor;
    private final ColorSetting endColor;
    private final Map<Integer, Break> breaks = new ConcurrentHashMap<>();

    /** {@code breaker}'s current block and stage (0-9). */
    public record Break(BlockPos pos, int stage, long updatedAt) {
    }

    public BreakIndicators() {
        super(ModuleCategory.RENDER, "BreakIndicators", "Shows the blocks other players are breaking");
        this.registerSetting(this.startColor = new ColorSetting("Start Color", "Color when breaking starts", 0xFF3BFF6E));
        this.registerSetting(this.endColor = new ColorSetting("End Color", "Color when the block is about to break", 0xFFFF3B3B));
    }

    @Override
    public void onDisable() {
        this.breaks.clear();
    }

    /** Current breaks by breaker entity id. */
    public Map<Integer, Break> breaks() {
        return this.breaks;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.breaks.clear();
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundBlockDestructionPacket packet) {
            if (packet.getProgress() >= 0 && packet.getProgress() < 10) {
                this.breaks.put(packet.getId(), new Break(packet.getPos(), packet.getProgress(), System.currentTimeMillis()));
            } else {
                this.breaks.remove(packet.getId());
            }
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.breaks.isEmpty() || mc.level == null) {
            return;
        }
        long now = System.currentTimeMillis();
        this.breaks.values().removeIf(b -> now - b.updatedAt() > TIMEOUT_MS);
        Vec3 cam = WorldRender.cameraPos();

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);

        for (Break b : this.breaks.values()) {
            VoxelShape shape = mc.level.getBlockState(b.pos()).getShape(mc.level, b.pos());
            AABB bounds = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
            float fraction = (b.stage() + 1) / 10.0F;
            Vec3 c = bounds.getCenter();
            double hx = bounds.getXsize() / 2.0 * fraction;
            double hy = bounds.getYsize() / 2.0 * fraction;
            double hz = bounds.getZsize() / 2.0 * fraction;
            double x = b.pos().getX() + c.x - cam.x;
            double y = b.pos().getY() + c.y - cam.y;
            double z = b.pos().getZ() + c.z - cam.z;
            BoundingBox box = new BoundingBox(x - hx, y - hy, z - hz, x + hx, y + hy, z + hz);
            int color = blend(this.startColor.getCurrentValue(), this.endColor.getCurrentValue(), b.stage() / 9.0F);
            RenderUtil.render3DColoredBox(box, RenderUtil.applyAlpha(color, 0.2F));
            RenderUtil.renderWireframeBox(box, 2.0F, RenderUtil.applyAlpha(color, 0.8F));
        }

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glDepthMask(true);
    }

    /** RGB mix of {@code from} and {@code to} at {@code t} (0-1); alpha is applied by the caller. */
    private static int blend(int from, int to, float t) {
        int r = Math.round((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
        int g = Math.round((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
