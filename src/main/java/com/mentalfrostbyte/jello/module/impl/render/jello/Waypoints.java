package com.mentalfrostbyte.jello.module.impl.render.jello;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.TextureImpl;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Waypoints (upstream module.impl.render.jello.Waypoints): draws every visible waypoint of the current dimension
 * within 300 blocks, from {@link WaypointStore} (Maps, death and portal waypoints). Each marker has a ground disc, a
 * spinning ring, four rotating fins and a camera-facing Jello label, scaled by distance. A waypoint whose height is
 * unknown (legacy Maps import) eases toward the world surface, as in 1.16. "Unspawn Positions" adds an in-memory
 * "&lt;name&gt; Unspawn" marker where a player despawned; it goes when they spawn again, on world load and on disable.
 * Drawn with the compat GL layer in EventRender3D (camera-relative).
 *
 * <p>Jello Atlas's markers ({@code jello.atlas.hud}) now draw for this module; {@link #onRender3D} is no longer
 * subscribed and stays until it is removed.
 */
public class Waypoints extends Module {
    private static final double RANGE = 300.0;
    private final Map<UUID, Marker> unspawns = new HashMap<>();
    /** Eased heights of waypoints whose y is unknown, by waypoint id. */
    private final Map<UUID, Float> easedY = new HashMap<>();

    private record Marker(UUID id, String name, double x, double y, double z, boolean yKnown, int color) {
    }

    public Waypoints() {
        super(ModuleCategory.RENDER, "Waypoints", "Renders waypoints you added in Jello maps");
        this.registerSetting(new BooleanSetting("Unspawn Positions", "Adds a waypoint when a player unspawns", false));
        this.setAvailableOnClassic(false);
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        this.unspawns.clear();
        this.easedY.clear();
    }

    @Override
    public void onDisable() {
        this.unspawns.clear();
    }

    @EventTarget
    public void onReceivePacket(EventReceivePacket event) {
        if (mc.level == null) {
            return;
        }
        if (event.packet instanceof ClientboundRemoveEntitiesPacket remove) {
            for (int id : remove.entityIds()) {
                Entity entity = mc.level.getEntity(id);
                if (entity instanceof Player player && player != mc.player) {
                    this.unspawns.put(player.getUUID(), new Marker(player.getUUID(), player.getName().getString() + " Unspawn",
                            Math.floor(player.getX()), Math.floor(player.getY()), Math.floor(player.getZ()), true,
                            ClientColors.DARK_OLIVE.getColor()));
                }
            }
        } else if (event.packet instanceof ClientboundAddEntityPacket add) {
            this.unspawns.remove(add.getUUID());
        }
    }

    /** The "Unspawn Positions" markers as waypoints (of the current world), for the Atlas markers. */
    public List<Waypoint> unspawnWaypoints(ResourceKey<Level> dimension) {
        List<Waypoint> waypoints = new ArrayList<>();
        if (this.getBooleanValueFromSettingName("Unspawn Positions")) {
            for (Marker marker : this.unspawns.values()) {
                waypoints.add(new Waypoint(marker.id, marker.name, BlockPos.containing(marker.x, marker.y, marker.z), true,
                        dimension, marker.color, "pin", Waypoint.Type.MANUAL, true));
            }
        }
        return waypoints;
    }

    private List<Marker> markers() {
        List<Marker> markers = new ArrayList<>();
        WaypointStore store = WaypointStore.current();
        for (Waypoint waypoint : store.inDimension(mc.level.dimension())) {
            if (waypoint.visible()) {
                BlockPos pos = waypoint.pos();
                markers.add(new Marker(waypoint.id(), waypoint.name(), pos.getX(), pos.getY(), pos.getZ(), waypoint.yKnown(), waypoint.color()));
            }
        }
        if (this.getBooleanValueFromSettingName("Unspawn Positions")) {
            markers.addAll(this.unspawns.values());
        }
        // far first, so near labels draw on top
        Vec3 eye = mc.player.position();
        markers.sort(Comparator.comparingDouble((Marker marker) -> eye.distanceToSqr(marker.x + 0.5, marker.y, marker.z + 0.5)).reversed());
        return markers;
    }

    public void onRender3D(EventRender3D event) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        Vec3 camera = WorldRender.cameraPos();
        for (Marker marker : this.markers()) {
            double distance = Math.sqrt(mc.player.position().distanceToSqr(marker.x + 0.5, marker.y, marker.z + 0.5));
            if (distance > RANGE) {
                continue;
            }
            float y = this.height(marker);
            float scale = (float) Math.max(1.0, distance / Math.sqrt(30.0));
            this.drawMarker((float) (marker.x - camera.x), (float) (y - camera.y), (float) (marker.z - camera.z), marker.name, marker.color, scale);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        TextureImpl.unbind();
    }

    /** The marker's height: its own y, or for an unknown y one that eases 10 % a frame toward the world surface. */
    private float height(Marker marker) {
        if (marker.yKnown) {
            return (float) marker.y;
        }
        float current = this.easedY.getOrDefault(marker.id, (float) marker.y);
        int x = (int) marker.x;
        int z = (int) marker.z;
        if (mc.level.hasChunkAt(new BlockPos(x, 0, z))) {
            int surface = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (surface <= mc.level.getMinY()) {
                surface = 64;
            }
            current += (surface - current) * 0.1F;
            this.easedY.put(marker.id, current);
        }
        return current;
    }

    private void drawMarker(float x, float y, float z, String name, int color, float scale) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glAlphaFunc(519, 0.0F);
        float spin = (float) (mc.player.tickCount % 90 * 4);

        // ground disc
        GL11.glPushMatrix();
        GL11.glColor4f(0.0F, 0.0F, 0.0F, 0.114F);
        GL11.glTranslated(x + 0.5, y, z + 0.5);
        GL11.glRotatef(90.0F, -1.0F, 0.0F, 0.0F);
        circle(0.5F, true);
        GL11.glPopMatrix();

        // spinning ring
        GL11.glPushMatrix();
        GL11.glColor4fv(RenderUtil.method17709(color));
        GL11.glTranslated(x + 0.5, y + 0.7F, z + 0.5);
        GL11.glRotatef(spin, 0.0F, -1.0F, 0.0F);
        GL11.glLineWidth(1.4F + 1.0F / scale * 1.4F);
        circle(0.6F, false);
        GL11.glPopMatrix();

        // fins
        GL11.glPushMatrix();
        GL11.glTranslated(x + 0.5, y + 0.7F, z + 0.5);
        GL11.glRotatef(spin, 0.0F, 1.0F, 0.0F);
        fins(color);
        GL11.glPopMatrix();

        // label
        GL11.glPushMatrix();
        GL11.glTranslated(x + 0.5, y + 1.9, z + 0.5);
        GL11.glRotatef(WorldRender.cameraYaw(), 0.0F, -1.0F, 0.0F);
        GL11.glRotatef(WorldRender.cameraPitch(), 1.0F, 0.0F, 0.0F);
        GL11.glScalef(-0.009F * scale, -0.009F * scale, -0.009F * scale);
        GL11.glTranslated(0.0, -20.0 * Math.sqrt(Math.sqrt(scale)), 0.0);
        label(name);
        GL11.glPopMatrix();

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_LINE_SMOOTH);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
    }

    private static void label(String name) {
        TrueTypeFont font = ResourceRegistry.JelloLightFont25;
        int width = font.getWidth(name);
        int background = RenderUtil.applyAlpha(RenderUtil.method17690(ClientColors.LIGHT_GREYISH_BLUE.getColor(),
                ClientColors.DEEP_TEAL.getColor(), 75.0F), 0.5F);
        RenderUtil.drawRect(-width / 2.0F - 14.0F, -5.0F, width / 2.0F + 14.0F, font.getHeight() + 7.0F, background);
        RenderUtil.drawRoundedRect(-width / 2.0F - 14.0F, -5.0F, width + 28.0F, font.getHeight() + 12.0F, 20.0F, 0.5F);
        TextureImpl.unbind();
        RenderUtil.drawString(font, -width / 2.0F, 0.0F, name, RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.8F));
        GL11.glDisable(GL11.GL_TEXTURE_2D);
    }

    /** Four fins above and four below, each a shade further from the colour toward teal (upstream method16278). */
    private static void fins(int color) {
        for (int flip = 0; flip < 2; flip++) {
            for (int angle = 0; angle <= 270; angle += 90) {
                GL11.glPushMatrix();
                GL11.glRotatef(angle, 0.0F, 1.0F, 0.0F);
                if (flip == 0) {
                    GL11.glRotatef(180.0F, 1.0F, 0.0F, 0.0F);
                }
                GL11.glColor4fv(RenderUtil.method17709(
                        RenderUtil.method17690(ClientColors.DEEP_TEAL.getColor(), color, 0.04F * angle / 90.0F)));
                GL11.glTranslatef(0.0F, 0.0F, 0.3F);
                GL11.glNormal3f(0.0F, 0.0F, 1.0F);
                GL11.glRotated(-37.0, 1.0, 0.0, 0.0);
                GL11.glBegin(GL11.GL_TRIANGLE_FAN);
                GL11.glVertex2f(0.0F, 0.4985F);
                GL11.glVertex2f(-0.3F, 0.0F);
                GL11.glVertex2f(0.3F, 0.0F);
                GL11.glEnd();
                GL11.glPopMatrix();
            }
        }
    }

    private static void circle(float radius, boolean filled) {
        GL11.glBegin(filled ? GL11.GL_TRIANGLE_FAN : GL11.GL_LINE_LOOP);
        for (int i = 0; i < 360; i++) {
            double angle = i * Math.PI / 180.0;
            GL11.glVertex2d(Math.cos(angle) * radius, Math.sin(angle) * radius);
        }
        GL11.glEnd();
    }
}
