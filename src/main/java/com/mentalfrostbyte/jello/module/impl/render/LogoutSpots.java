package com.mentalfrostbyte.jello.module.impl.render;

import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EspTargets;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.BoundingBox;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.newdawn.slick.TrueTypeFont;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * LogoutSpots (new P1 parity module, no upstream code; extends the old Waypoints "Unspawn Positions" idea).
 * <p>
 * When a player whose entity was loaded leaves the tab list, their last box stays in the world with a NameTags-style
 * label, and (with "Waypoints") a {@link Waypoint.Type#LOGOUT} waypoint is added to the current store, so the Maps
 * screen and Baritone Goto can use it. When the player joins again the spot and its waypoint are removed.
 * <p>
 * Packets only queue UUIDs (network thread); everything else happens on the client thread. A player last seen up to
 * {@link #SEEN_GRACE_TICKS} ago still counts, because the entity is often removed a tick before the tab-list entry.
 */
public class LogoutSpots extends Module {
    private static final int SEEN_GRACE_TICKS = 40;

    private final BooleanSetting waypoints;
    private final ColorSetting color;
    private final Map<UUID, Seen> seen = new HashMap<>();
    private final Map<UUID, Spot> spots = new LinkedHashMap<>();
    private final Queue<UUID> leaves = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> joins = new ConcurrentLinkedQueue<>();
    private int tick = 0;

    private record Seen(String name, AABB box, ResourceKey<Level> dim, int tick) {
    }

    private record Spot(String name, AABB box, UUID waypointId) {
    }

    public LogoutSpots() {
        super(ModuleCategory.RENDER, "LogoutSpots", "Marks where players logged out");
        this.registerSetting(this.waypoints = new BooleanSetting("Waypoints", "Adds a waypoint for every logout spot", true));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", ClientColors.PALE_ORANGE.getColor()));
    }

    @Override
    public void onDisable() {
        this.seen.clear();
        this.spots.clear();
        this.leaves.clear();
        this.joins.clear();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.seen.clear();
        this.spots.clear();
        this.leaves.clear();
        this.joins.clear();
    }

    /** Network thread: queue only. */
    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (event.getPacket() instanceof ClientboundPlayerInfoRemovePacket packet) {
            this.leaves.addAll(packet.profileIds());
        } else if (event.getPacket() instanceof ClientboundPlayerInfoUpdatePacket packet) {
            for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.newEntries()) {
                this.joins.add(entry.profileId());
            }
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        this.tick++;

        // Leaves first, against what was seen before this tick.
        for (UUID id; (id = this.leaves.poll()) != null; ) {
            Seen last = this.seen.remove(id);
            if (last == null || this.tick - last.tick() > SEEN_GRACE_TICKS || this.spots.containsKey(id)) {
                continue;
            }
            UUID waypointId = null;
            if (this.waypoints.getCurrentValue()) {
                Vec3 feet = last.box().getBottomCenter();
                Waypoint waypoint = Waypoint.create(last.name() + " logout", BlockPos.containing(feet),
                        last.dim(), this.color.getCurrentValue(), WaypointIcons.FLAG, Waypoint.Type.LOGOUT);
                WaypointStore.current().add(waypoint);
                waypointId = waypoint.id();
            }
            this.spots.put(id, new Spot(last.name(), last.box(), waypointId));
        }

        for (UUID id; (id = this.joins.poll()) != null; ) {
            Spot spot = this.spots.remove(id);
            if (spot != null && spot.waypointId() != null) {
                WaypointStore.current().remove(spot.waypointId());
            }
        }

        for (Player player : mc.level.players()) {
            if (player instanceof RemotePlayer && !EspTargets.isBot(player)) {
                this.seen.put(player.getUUID(), new Seen(player.getName().getString(), player.getBoundingBox(), mc.level.dimension(), this.tick));
            }
        }
        this.seen.values().removeIf(entry -> this.tick - entry.tick() > SEEN_GRACE_TICKS);
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (this.spots.isEmpty()) {
            return;
        }
        Vec3 cam = WorldRender.cameraPos();
        int color = this.color.getCurrentValue();
        for (Spot spot : this.spots.values()) {
            AABB box = spot.box().move(-cam.x, -cam.y, -cam.z);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            BoundingBox render = new BoundingBox(box);
            RenderUtil.render3DColoredBox(render, RenderUtil.applyAlpha(color, 0.14F));
            RenderUtil.renderWireframeBox(render, RenderUtil.applyAlpha(color, 0.6F));
            GL11.glColor3f(1.0F, 1.0F, 1.0F);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
    }

    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        for (Spot spot : this.spots.values()) {
            AABB box = spot.box();
            event.labels.billboard((box.minX + box.maxX) / 2.0, box.maxY + 0.5, (box.minZ + box.maxZ) / 2.0, 0.009F,
                    () -> label(spot.name()));
        }
    }

    /** The NameTags panel with the name only; Jello 5's is its soft shadow alone. */
    private static void label(String name) {
        TrueTypeFont font = ResourceRegistry.JelloLightFont25;
        int halfWidth = GuiUx.width(font, name) / 2;
        if (GuiUx.six()) {
            WorldLabels.panel(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, font.getHeight() + 10, WorldLabels.background(), 20.0F);
        } else {
            GuiUx.shadow(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, font.getHeight() + 10, 20.0F, 0.5F);
        }
        GuiUx.text(font, -halfWidth, -20.0F, name, ClientColors.LIGHT_GREYISH_BLUE.getColor());
    }
}
