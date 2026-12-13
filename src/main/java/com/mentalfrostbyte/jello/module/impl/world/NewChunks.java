package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.ViewCull;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NewChunks, same look as 1.16 (a 16x16x16 PALE_ORANGE box, α .1, at world y 0..16, kept while within 30 chunks).
 * <p>
 * Fixes:
 * <ul>
 *     <li>1.16 drew each box at the chunk coordinate instead of its block coordinate (x16 missing), so every box sat
 *     near the world origin. Boxes now start at {@link ChunkPos#getMinBlockX()} / {@link ChunkPos#getMinBlockZ()}.</li>
 *     <li>1.16 detected "non full chunk" data packets, which no longer exist. Detection is now: a chunk counts as new
 *     when, within {@link #NEW_WINDOW_MS} of its chunk packet, the server sends a block update whose fluid is flowing
 *     (not a source). Freshly generated terrain settles its fluids right after it is sent; terrain generated before
 *     has already settled, so it sends none.</li>
 *     <li>The lists are concurrent (packets arrive on the network thread, rendering reads them on the client thread)
 *     and are cleared on world change.</li>
 *     <li>Boxes outside the view are skipped ({@link ViewCull}): they draw no pixel, and in fresh terrain, where every
 *     chunk around is new, drawing all of them took a quarter of the frame.</li>
 * </ul>
 * TrailFinder uses the same rule ("Use New Chunks"); the M4 self-test checks it on freshly generated terrain (old
 * chunks are told apart from the new chunks around them). A chunk sent again without being forgotten keeps its first
 * arrival time, so a re-send does not reopen the window.
 */
public class NewChunks extends Module {
    private static final long NEW_WINDOW_MS = 10_000L;
    private static final int KEEP_RANGE = 30;

    private final Map<Long, Long> receivedAt = new ConcurrentHashMap<>();
    private final Set<Long> newChunks = ConcurrentHashMap.newKeySet();

    public NewChunks() {
        super(ModuleCategory.WORLD, "NewChunks", "Detects new chunks on non vanilla servers");
    }

    @Override
    public void onDisable() {
        this.receivedAt.clear();
        this.newChunks.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.receivedAt.clear();
        this.newChunks.clear();
    }

    /** Network thread: reads the packets only, never the world. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundLevelChunkWithLightPacket packet) {
            this.receivedAt.putIfAbsent(ChunkPos.pack(packet.x(), packet.z()), System.currentTimeMillis());
        } else if (event.getPacket() instanceof ClientboundForgetLevelChunkPacket packet) {
            this.receivedAt.remove(packet.pos().pack());
        } else if (event.getPacket() instanceof ClientboundBlockUpdatePacket packet) {
            this.checkFlow(packet.getPos(), packet.getBlockState());
        } else if (event.getPacket() instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates(this::checkFlow);
        }
    }

    private void checkFlow(BlockPos pos, BlockState state) {
        FluidState fluid = state.getFluidState();
        if (fluid.isEmpty() || fluid.isSource()) {
            return;
        }
        long key = ChunkPos.pack(pos);
        Long received = this.receivedAt.get(key);
        if (received != null && System.currentTimeMillis() - received <= NEW_WINDOW_MS) {
            this.newChunks.add(key);
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (mc.player == null) {
            return;
        }
        ChunkPos playerChunk = mc.player.chunkPosition();
        Vec3 cam = WorldRender.cameraPos();
        int color = RenderUtil.applyAlpha(ClientColors.PALE_ORANGE.getColor(), 0.1F);
        GL11.glDisable(GL11.GL_DEPTH_TEST); // and left off: the event's initial state
        ViewCull.update();
        boolean inRange = false, drawn = false;
        for (Long key : this.newChunks) {
            ChunkPos chunkPos = ChunkPos.unpack(key);
            int dx = playerChunk.x() - chunkPos.x();
            int dz = playerChunk.z() - chunkPos.z();
            if (Math.sqrt(dx * dx + dz * dz) > KEEP_RANGE) {
                this.newChunks.remove(key);
                continue;
            }
            double x = chunkPos.getMinBlockX() - cam.x;
            double z = chunkPos.getMinBlockZ() - cam.z;
            double y = -cam.y;
            inRange = true;
            if (!ViewCull.visible(x, y, z, x + 16.0, y + 16.0, z + 16.0)) {
                continue;
            }
            BoundingBox box = new BoundingBox(x, y, z, x + 16.0, y + 16.0, z + 16.0);
            RenderUtil.render3DColoredBox(box, color);
            RenderUtil.renderWireframeBox(box, color);
            GL11.glColor3f(1.0F, 1.0F, 1.0F);
            drawn = true;
        }
        if (inRange && !drawn) {
            // the GL state a drawn box leaves, so later handlers see the same state as when every box was drawn
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_LINE_SMOOTH);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glLineWidth(2.8F);
            GL11.glColor3f(1.0F, 1.0F, 1.0F);
        }
    }
}
