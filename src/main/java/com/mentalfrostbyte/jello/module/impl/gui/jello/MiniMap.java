package com.mentalfrostbyte.jello.module.impl.gui.jello;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.hud.AtlasHudPanelScreen;
import com.mentalfrostbyte.jello.atlas.hud.HudSettings;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.MapTexture;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.jello.minimap.MinimapChunkHandler;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.timeline.TimelineScrubber;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * Port of upstream {@code module/impl/gui/jello/MiniMap} (f07acc6b), verbatim except:
 * <ul>
 *   <li>Mojang names: {@code mc.world} → {@code mc.level}, {@code chunkCoordX/Z} → {@code chunkPosition()},
 *       {@code getPosY()} → {@code getY()}, {@code Chunk} → {@code LevelChunk}; showDebugInfo/hideGUI via
 *       {@link HudState}.</li>
 *   <li>HUD-editor placement: drawing is wrapped in the element's placement. The clip
 *       ({@code drawBlurredBackground}, a screen-space scissor) gets the placement shift. A moved map does not push
 *       the elements below it down.</li>
 *   <li>The colours come from W1's {@code WaypointsManager.getWaypointHeight}.</li>
 *   <li>Unloaded chunks in the 10x10 window are skipped and drawn in the empty-map colour. 1.16 stopped at the first
 *       one (the client's shared empty chunk at 0,0), which blanked the map away from spawn at low render
 *       distances.</li>
 * </ul>
 * W2 polish, with the defaults drawing as 1.16 did:
 * <ul>
 *   <li>Fixes: the map image is assembled into one reused buffer (1.16 allocated 101 direct buffers a tick) and kept
 *       on the GPU ({@link MapTexture}), uploaded once a tick instead of every frame into the gingerbread icon's
 *       texture. The map follows the player smoothly between ticks instead of stepping 20 times a second.</li>
 *   <li>The Baritone route and goal, as on the full map, with an arrow on the edge when the goal is off the map
 *       ("Route", on: it shows only while a goto runs).</li>
 *   <li>New, off by default: a round shape, a north-up mode ("Rotate" off), zoom (setting and keys), waypoints with
 *       edge arrows for the nearest ones off the map, other players (friends green), a north marker and a
 *       coordinates line under the map (the HUD editor's frame grows with it).</li>
 * </ul>
 * Jello Atlas's MiniMap 2 ({@code jello.atlas.hud}) now draws this module with the same settings. The drawing below
 * ({@link #onTick} and {@link #onRender2D}) is no longer subscribed to any event; it stays until it is removed.
 */
public class MiniMap extends Module {
    private static float field23708 = 64.0F;
    public ByteBuffer field23704 = null;
    public List<MinimapChunkHandler> field23716 = new ArrayList<>();
    private int field23707;
    private final int field23715 = 10;
    private double field23717;
    private double field23718;
    private final ModuleHudElement hudElement = new ModuleHudElement(this, "sigma.minimap");

    // ---- W2 ----
    private static final int X = 10;
    private static final int SIZE = 150;
    private static final float BASE_SCALE = 1.5F;
    private static final int COORDS_H = 20;
    private static final float ZOOM_STEP = 0.5F;
    private static final float EDGE = 9;

    private final ModeSetting shape = new ModeSetting("Shape", "The minimap's shape", 1, "Square", "Round");
    private final BooleanSetting rotate = new BooleanSetting("Rotate", "Turns the map with you; off keeps north up", true);
    private final NumberSetting<Float> zoom = new NumberSetting<>("Zoom", "How close the map is", 1.5F, 1.0F, 3.0F, 0.25F);
    private final KeybindSetting zoomIn = new KeybindSetting("Zoom in", "Zooms the map in");
    private final KeybindSetting zoomOut = new KeybindSetting("Zoom out", "Zooms the map out");
    private final BooleanSetting route = new BooleanSetting("Route", "The Baritone route and goal, with an arrow on the edge when the goal is off the map", true);
    private final BooleanSetting waypoints = new BooleanSetting("Waypoints", "Arrows on the edge for the nearest waypoints off the map", true);
    private final BooleanSetting players = new BooleanSetting("Players", "Other players; friends in green", false);
    private final BooleanSetting north = new BooleanSetting("North", "Marks north on the edge", true);
    private final BooleanSetting coordinates = new BooleanSetting("Coordinates", "Your coordinates under the map", false);

    /** These settings as MiniMap 2 reads them, plus the two it adds. */
    private final HudSettings atlas = new HudSettings(this.shape, this.rotate, this.zoom, this.route, this.waypoints,
            this.coordinates, this.north);

    /** The 10x10 window's chunk images (the empty-map colour where none), rows world X, columns world Z. */
    private final ByteBuffer image = BufferUtils.createByteBuffer(this.field23715 * 16 * this.field23715 * 16 * 3);
    private static final ByteBuffer EMPTY_CHUNK = BufferUtils.createByteBuffer(768);
    private final MinimapChunkHandler[] slots = new MinimapChunkHandler[this.field23715 * this.field23715];
    private final MapTexture texture = new MapTexture();
    private boolean imageDirty;
    private int imageChunkX;
    private int imageChunkZ;
    private final Spring zoomSpring = new Spring(1.0F, Spring.SOFT_OMEGA);
    private final Projection projection = new Projection();
    private final Waypoint[] nearest = new Waypoint[3];
    private final double[] nearestDist = new double[3];
    private int coordsBlockX = Integer.MIN_VALUE;
    private int coordsBlockY = Integer.MIN_VALUE;
    private int coordsBlockZ = Integer.MIN_VALUE;
    private String coordsText = "";
    private int goalMetres = -1;
    private String goalText = "";

    static {
        method16503(EMPTY_CHUNK);
    }

    public MiniMap() {
        super(ModuleCategory.GUI, "MiniMap", "Shows a mini map");
        this.setAvailableOnClassic(false);
        this.registerSetting(this.shape);
        this.registerSetting(this.rotate);
        this.registerSetting(this.zoom);
        this.registerSetting(this.zoomIn);
        this.registerSetting(this.zoomOut);
        this.registerSetting(this.route);
        this.registerSetting(this.waypoints);
        this.registerSetting(this.players);
        this.registerSetting(this.north);
        this.registerSetting(this.coordinates);
        this.atlas.added().forEach(this::registerSetting);
        HudRegistry.register(this.hudElement);
    }

    /** MiniMap 2's place this frame {x, y}, Sigma units; {@link #slotAt} is when it was reserved. */
    private final int[] slot = new int[2];
    private long slotAt;

    /**
     * Takes the 1.16 minimap's slot in the left module column (after TabGUI, before Coords) at its size, so MiniMap 2
     * sits where the old map did and nothing below it moves. {@code jello.atlas.hud} draws there.
     */
    @EventTarget
    @HigherPriority
    public void onPlace(EventRender2DOffset event) {
        if (this.isEnabled() && mc.player != null && mc.level != null && !HudState.isDebugOpen()
                && !HudState.isHudHidden() && this.hudElement.isShown()) {
            int height = SIZE + (this.coordinates.getCurrentValue() ? COORDS_H : 0);
            boolean moved = this.hudElement.track(X, event.getYOffset(), SIZE, height);
            this.slot[0] = this.hudElement.currentX();
            this.slot[1] = this.hudElement.currentY();
            this.slotAt = System.currentTimeMillis();
            if (!moved) {
                event.addOffset(height + 10);
            }
        }
    }

    /** Where MiniMap 2 draws {x, y} in Sigma units, or null when it has no place this frame. */
    public int[] hudSlot() {
        return System.currentTimeMillis() - this.slotAt < 250L ? this.slot : null;
    }

    /** What MiniMap 2 covers this frame {x, y, width, height}, Sigma units: the map and its coordinates pill; or null. */
    public int[] hudArea() {
        int[] at = this.hudSlot();
        return at == null ? null : new int[]{at[0], at[1], SIZE, SIZE + (this.coordinates.getCurrentValue() ? COORDS_H + 3 : 3)};
    }

    /** The map's side in Sigma units, as in 1.16. */
    public int hudSize() {
        return SIZE;
    }

    public HudSettings atlas() {
        return this.atlas;
    }

    public ModuleHudElement hudElement() {
        return this.hudElement;
    }

    public boolean showsOtherPlayers() {
        return this.players.getCurrentValue();
    }

    public static void method16503(ByteBuffer buff) {
        int var3 = -7687425;

        for (int var4 = 0; var4 < 16; var4++) {
            for (int var5 = 0; var5 < 16; var5++) {
                buff.put((byte) (var3 >> 16 & 0xFF));
                buff.put((byte) (var3 >> 8 & 0xFF));
                buff.put((byte) (var3 & 0xFF));
            }
        }

        buff.flip();
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.field23716.clear();
    }

    @Override
    public void onDisable() {
        this.field23716.clear();
    }

    /** The zoom keys (unbound by default): half a step closer or further. */
    @EventTarget
    public void onKey(EventKeyPress event) {
        // isPressed() is a key repeat: one step per press; not while typing in a screen
        if (!this.isEnabled() || event.isPressed() || mc.gui.screen() != null) {
            return;
        }
        int key = event.getKey();
        if (this.zoomIn.isBound() && this.zoomIn.getKey().getValue() == key) {
            this.atlas.zoomBy(ZOOM_STEP);
        } else if (this.zoomOut.isBound() && this.zoomOut.getKey().getValue() == key) {
            this.atlas.zoomBy(-ZOOM_STEP);
        } else if (this.atlas.options.isBound() && this.atlas.options.getKey().getValue() == key) {
            AtlasHudPanelScreen.open(null);
        }
    }

    public void onTick(EventUpdate event) {
        if (this.isEnabled() && mc.player != null && mc.level != null) {
            this.field23707++;
            if ((double) field23708 < mc.player.getY() && mc.player.onGround()) {
                field23708 += 0.5F;
            }

            if ((double) field23708 > mc.player.getY() && mc.player.onGround()) {
                field23708 -= 0.5F;
            }

            if (this.field23707 >= 1) {
                ChunkPos playerChunk = mc.player.chunkPosition();
                int pcx = playerChunk.x(), pcz = playerChunk.z();
                int half = this.field23715 / 2;

                for (int i = this.field23716.size() - 1; i >= 0; i--) {
                    ChunkPos pos = this.field23716.get(i).chunk.getPos();
                    if (Math.max(Math.abs(pos.x() - pcx), Math.abs(pos.z() - pcz)) > 7) {
                        this.field23716.remove(i);
                    }
                }

                // which handler covers which window cell (1.16 searched the list for every chunk, twice a tick)
                Arrays.fill(this.slots, null);
                for (MinimapChunkHandler handler : this.field23716) {
                    ChunkPos pos = handler.chunk.getPos();
                    int ox = pos.x() - pcx + half, oz = pos.z() - pcz + half;
                    if (ox >= 0 && ox < this.field23715 && oz >= 0 && oz < this.field23715) {
                        this.slots[ox * this.field23715 + oz] = handler;
                    }
                }

                // as 1.16: one new chunk a tick, the first loaded one without a handler in window order
                add:
                for (int var5 = -half; var5 < half; var5++) {
                    for (int var6 = -half; var6 < half; var6++) {
                        int slot = (var5 + half) * this.field23715 + var6 + half;
                        if (this.slots[slot] != null) {
                            continue;
                        }
                        // 1.16 returned here (null) or took the client's shared empty chunk, which says 0,0: away from
                        // spawn its handler was dropped as too far and re-added every tick, so the walk never got past
                        // an unloaded chunk. Skip it; the image paints it the empty-map colour.
                        LevelChunk chunk = mc.level.getChunk(pcx + var5, pcz + var6);
                        if (isLoaded(chunk)) {
                            MinimapChunkHandler handler = new MinimapChunkHandler(chunk);
                            this.field23716.add(handler);
                            this.slots[slot] = handler;
                            break add;
                        }
                    }
                }

                for (MinimapChunkHandler var16 : this.field23716) {
                    var16.checkAndUpdateBuffer();
                }

                this.field23717 = (mc.player.getX() - (double) (pcx * 16)) / 16.0;
                this.field23718 = (mc.player.getZ() - (double) (pcz * 16)) / 16.0;
                int field23706 = 95;
                this.field23704 = this.method16502(field23706);
                this.imageChunkX = pcx;
                this.imageChunkZ = pcz;
                this.imageDirty = true;
                this.field23707 = 0;
            }
        }
    }

    public void onRender2D(EventRender2DOffset event) {
        if (this.isEnabled() && mc.player != null && mc.level != null) {
            if (this.field23704 != null) {
                if (!HudState.isDebugOpen()) {
                    if (!HudState.isHudHidden() && this.hudElement.isShown()) {
                        int yOffset = event.getYOffset();
                        int field23709 = SIZE;
                        int height = SIZE + (this.coordinates.getCurrentValue() ? COORDS_H : 0);
                        boolean moved;
                        String arrow = "^";
                        TrueTypeFont var6 = ResourceRegistry.JelloMediumFont20;
                        int field23710 = SIZE;
                        int field23711 = X;
                        boolean round = this.shape.getModeIndex() == 1;
                        moved = this.hudElement.track(field23711, yOffset, field23710, height);
                        this.hudElement.pushPlacement();
                        int dx = this.hudElement.shiftX();
                        int dy = this.hudElement.shiftY();
                        float cx = field23711 + field23710 / 2.0F, cy = yOffset + field23709 / 2.0F;
                        if (this.imageDirty) {
                            this.texture.upload(this.field23704, this.field23715 * 16, this.field23715 * 16);
                            this.imageDirty = false;
                        }

                        // where the player is this frame, and how the map is turned
                        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                        double px = Mth.lerp(partial, mc.player.xo, mc.player.getX()), pz = Mth.lerp(partial, mc.player.zo, mc.player.getZ());
                        float zoomNow = this.zoomSpring.target(this.zoom.getCurrentValue()).get();
                        float yawEq = this.rotate.getCurrentValue() ? mc.player.getYRot() : 180.0F;
                        float turn = 90.0F - yawEq;
                        float scale = BASE_SCALE * zoomNow;
                        double fx = (px - this.imageChunkX * 16.0) / 16.0, fz = (pz - this.imageChunkZ * 16.0) / 16.0;
                        this.projection.set(px, pz, field23710 / (float) this.field23715 * scale / 16.0F, turn, cx, cy);

                        if (round) {
                            UxRender.circle(cx, cy, SIZE / 2.0F, -7687425);
                        } else {
                            RenderUtil.drawRect2((float) field23711, (float) yOffset, (float) field23710, (float) field23709, -7687425);
                        }
                        // the clip first, unturned: a scissor as in 1.16, or a stencil disc (through the placement matrix)
                        this.beginClip(round, field23711, yOffset, dx, dy, cx, cy);
                        GL11.glPushMatrix();
                        float var8 = (float) (field23710 / this.field23715);
                        float var9 = (float) ((double) (var8 * scale) * fz);
                        float var10 = (float) ((double) (-var8 * scale) * fx);
                        GL11.glTranslatef(cx, cy, 0.0F);
                        GL11.glRotatef(turn, 0.0F, 0.0F, 1.0F);
                        GL11.glTranslatef((float) (-field23710 / 2), (float) (-field23709 / 2), 0.0F);
                        float var11 = (float) field23710 * scale;
                        float var12 = (float) field23709 * scale;
                        float var13 = -var11 / 2.0F + (float) (field23710 / 2) + var9;
                        float var14 = -var12 / 2.0F + (float) (field23709 / 2) + var10;
                        this.texture.draw(var13, var14, var11, var12, ClientColors.LIGHT_GREYISH_BLUE.getColor(), true, false);
                        GL11.glPopMatrix();
                        // inside the clip, unturned: the route, waypoints, players
                        this.drawInside(px, pz);
                        this.endClip(round);

                        GL11.glPushMatrix();
                        int direction = (int) MovementUtil.getDirection();
                        GL11.glTranslatef((float) (field23711 + field23710 / 2 + 1),
                                (float) (yOffset + field23709 / 2 + 3), 0.0F);
                        GL11.glRotatef((float) (direction) - yawEq, 0.0F, 0.0F, 1.0F);
                        GL11.glTranslatef((float) (-(field23711 + field23710 / 2 + 1)),
                                (float) (-(yOffset + field23709 / 2)), 0.0F);
                        RenderUtil.drawString(
                                var6, (float) (field23711 + field23710 / 2 - 4),
                                (float) (yOffset + field23709 / 2 - 8), arrow, 1879048192);
                        GL11.glPopMatrix();
                        GL11.glPushMatrix();
                        GL11.glTranslatef((float) (field23711 + field23710 / 2 + 1),
                                (float) (yOffset + field23709 / 2), 0.0F);
                        GL11.glRotatef((float) (direction) - yawEq, 0.0F, 0.0F, 1.0F);
                        GL11.glTranslatef((float) (-(field23711 + field23710 / 2 + 1)),
                                (float) (-(yOffset + field23709 / 2)), 0.0F);
                        RenderUtil.drawString(
                                var6,
                                (float) (field23711 + field23710 / 2 - 4),
                                (float) (yOffset + field23709 / 2 - 8),
                                arrow,
                                ClientColors.LIGHT_GREYISH_BLUE.getColor());
                        GL11.glPopMatrix();
                        if (round) {
                            this.drawRoundFrame(cx, cy);
                        } else {
                            RenderUtil.method11464((float) field23711, (float) yOffset,
                                    (float) field23710, (float) field23709, 23.0F, 0.75F);
                            RenderUtil.drawRoundedRect((float) field23711, (float) yOffset,
                                    (float) field23710, (float) field23709, 8.0F, 0.7F);
                        }
                        // on the edge, over the frame: arrows to what is off the map, north
                        this.drawEdge(round, cx, cy, px, pz);
                        if (this.coordinates.getCurrentValue()) {
                            this.drawCoords(field23711, yOffset + field23709 + 4, field23710, px, pz);
                        }
                        this.hudElement.popPlacement();

                        if (!moved) {
                            event.addOffset(height + 10);
                        }
                    }
                }
            }
        }
    }

    /** A chunk the client has, not its shared empty chunk (which reports 0,0) for one it has not. */
    private static boolean isLoaded(LevelChunk chunk) {
        return chunk != null && !(chunk instanceof EmptyLevelChunk);
    }

    /**
     * The window's chunk images in one buffer: chunk (dx, dz) of the window at rows {@code dx * 16}, columns
     * {@code dz * 16}, as 1.16 laid them out. The buffer is reused; 1.16 allocated it, and a 768-byte buffer per chunk,
     * every tick.
     */
    public ByteBuffer method16502(int var1) {
        int window = this.field23715;
        int rowBytes = window * 16 * 3;
        for (int cell = 0; cell < window * window; cell++) {
            MinimapChunkHandler handler = this.slots[cell];
            ByteBuffer source = handler != null && handler.chunkBuffer != null && handler.chunkBuffer.limit() >= 768 ? handler.chunkBuffer : EMPTY_CHUNK;
            int base = (cell / window) * 16 * rowBytes + (cell % window) * 48;
            for (int row = 0; row < 16; row++) {
                int to = base + row * rowBytes, from = row * 48;
                for (int i = 0; i < 48; i++) {
                    this.image.put(to + i, source.get(from + i));
                }
            }
        }
        this.image.position(0);
        this.image.limit(this.image.capacity());
        return this.image;
    }

    // ---- W2: clip, overlays, edge ----

    private void beginClip(boolean round, int x, int y, int dx, int dy, float cx, float cy) {
        if (round) {
            RenderUtil.initStencilBuffer();
            UxRender.circle(cx, cy, SIZE / 2.0F, 0xFFFFFFFF);
            RenderUtil.configureStencilTest();
        } else {
            RenderUtil.drawBlurredBackground(x + dx, y + dy, x + SIZE + dx, y + SIZE + dy);
        }
    }

    private void endClip(boolean round) {
        if (round) {
            RenderUtil.restorePreviousStencilBuffer();
        } else {
            RenderUtil.restoreScissor();
        }
    }

    /** World to the map's screen: the player at the centre, turned like the map. */
    private static final class Projection implements RouteOverlay.Projection {
        private double px;
        private double pz;
        private float scale;
        private float cos;
        private float sin;
        private float cx;
        private float cy;

        void set(double px, double pz, float pixelsPerBlock, float turnDegrees, float cx, float cy) {
            this.px = px;
            this.pz = pz;
            this.scale = pixelsPerBlock;
            double t = Math.toRadians(turnDegrees);
            this.cos = (float) Math.cos(t);
            this.sin = (float) Math.sin(t);
            this.cx = cx;
            this.cy = cy;
        }

        /** The map's texture puts world -Z to the right and +X down, before the turn. */
        private float lx(double wz) {
            return (float) (-(wz - this.pz) * this.scale);
        }

        private float ly(double wx) {
            return (float) ((wx - this.px) * this.scale);
        }

        @Override
        public float x(double wx, double wz) {
            return this.cx + this.lx(wz) * this.cos - this.ly(wx) * this.sin;
        }

        @Override
        public float y(double wx, double wz) {
            return this.cy + this.lx(wz) * this.sin + this.ly(wx) * this.cos;
        }
    }

    private void drawInside(double px, double pz) {
        TimelineScrubber.drawOnMiniMap(this.projection); // W1: the timeline's recent trail, when on (CR-W1-6)
        if (this.route.getCurrentValue()) {
            RouteOverlay.draw(this.projection, 1.0F, 0.6F);
        }
        if (this.waypoints.getCurrentValue()) {
            WaypointStore store = W2Services.waypoints();
            for (Waypoint w : store.inDimension(store.currentDimension())) {
                if (w.visible()) {
                    float x = this.projection.x(w.pos().getX() + 0.5, w.pos().getZ() + 0.5), y = this.projection.y(w.pos().getX() + 0.5, w.pos().getZ() + 0.5);
                    UxMapFrame.drawPin(x, y, 0.42F, w.color() | 0xFF000000, false, 1.0F);
                }
            }
        }
        if (this.players.getCurrentValue()) {
            var friends = Client.getInstance().friendManager;
            for (Player other : mc.level.players()) {
                if (other != mc.player && !other.isSpectator()) {
                    boolean friend = friends != null && friends.isFriend(other);
                    UxMapFrame.drawPlayerDot(this.projection.x(other.getX(), other.getZ()), this.projection.y(other.getX(), other.getZ()),
                            friend ? UxRender.GREEN : UxRender.TEXT, 0.75F, 1.0F);
                }
            }
        }
        if (this.route.getCurrentValue()) {
            Vec3 goal = RouteOverlay.goal();
            if (goal != null) {
                float x = this.projection.x(goal.x, goal.z), y = this.projection.y(goal.x, goal.z);
                UxRender.glow(x, y, 12, alpha(UxRender.ACCENT, 0.35F));
                UxRender.circle(x, y, 5, UxRender.WHITE);
                UxRender.circle(x, y, 3.2F, UxRender.ACCENT);
            }
        }
    }

    /** The round shape's frame: a soft shadow outside and a thin white rim. */
    private void drawRoundFrame(float cx, float cy) {
        float r = SIZE / 2.0F;
        for (int i = 0; i < 4; i++) {
            UxRender.arc(cx, cy, r - 1.5F - i * 2.5F, 2.5F, 0, 360, alpha(0xFF000000, 0.07F * (4 - i) / 4.0F));
        }
        UxRender.arc(cx, cy, r + 3, 6, 0, 360, alpha(0xFF000000, 0.08F));
        UxRender.arc(cx, cy, r - 0.5F, 1.5F, 0, 360, alpha(UxRender.WHITE, 0.6F));
    }

    private boolean inside(boolean round, float ox, float oy, float margin) {
        float half = SIZE / 2.0F - margin;
        return round ? ox * ox + oy * oy <= half * half : Math.abs(ox) <= half && Math.abs(oy) <= half;
    }

    /** How far along (ux, uy) from the centre the edge is, inset by {@link #EDGE}. */
    private float edgeDistance(boolean round, float ux, float uy) {
        float half = SIZE / 2.0F - EDGE;
        if (round) {
            return half;
        }
        float tx = Math.abs(ux) < 1e-4F ? Float.MAX_VALUE : half / Math.abs(ux);
        float ty = Math.abs(uy) < 1e-4F ? Float.MAX_VALUE : half / Math.abs(uy);
        return Math.min(tx, ty);
    }

    /** An arrow on the edge pointing at something off the map: a white rim around {@code color}. */
    private static void edgeArrow(float x, float y, float ux, float uy, int color, float size) {
        float nx = -uy, ny = ux;
        float tipX = x + ux * size, tipY = y + uy * size;
        float bx = x - ux * size * 0.7F, by = y - uy * size * 0.7F;
        float w = size * 0.95F;
        UxRender.convex(new float[]{tipX + ux * 2.2F, tipY + uy * 2.2F, bx + nx * (w + 2.2F) - ux * 1.2F, by + ny * (w + 2.2F) - uy * 1.2F,
                bx - nx * (w + 2.2F) - ux * 1.2F, by - ny * (w + 2.2F) - uy * 1.2F}, UxRender.WHITE);
        UxRender.convex(new float[]{tipX, tipY, bx + nx * w, by + ny * w, bx - nx * w, by - ny * w}, color);
    }

    private void drawEdge(boolean round, float cx, float cy, double px, double pz) {
        if (this.waypoints.getCurrentValue()) {
            // arrows for the three nearest waypoints off the map
            Arrays.fill(this.nearest, null);
            WaypointStore store = W2Services.waypoints();
            for (Waypoint w : store.inDimension(store.currentDimension())) {
                if (!w.visible()) {
                    continue;
                }
                double wx = w.pos().getX() + 0.5, wz = w.pos().getZ() + 0.5;
                if (this.inside(round, this.projection.x(wx, wz) - cx, this.projection.y(wx, wz) - cy, 4)) {
                    continue;
                }
                double d = (wx - px) * (wx - px) + (wz - pz) * (wz - pz);
                for (int i = 0; i < this.nearest.length; i++) {
                    if (this.nearest[i] == null || d < this.nearestDist[i]) {
                        for (int j = this.nearest.length - 1; j > i; j--) {
                            this.nearest[j] = this.nearest[j - 1];
                            this.nearestDist[j] = this.nearestDist[j - 1];
                        }
                        this.nearest[i] = w;
                        this.nearestDist[i] = d;
                        break;
                    }
                }
            }
            for (Waypoint w : this.nearest) {
                if (w != null) {
                    this.arrowTo(round, cx, cy, w.pos().getX() + 0.5, w.pos().getZ() + 0.5, w.color() | 0xFF000000, 4.5F);
                }
            }
        }
        if (this.route.getCurrentValue()) {
            Vec3 goal = RouteOverlay.goal();
            if (goal != null && this.arrowTo(round, cx, cy, goal.x, goal.z, UxRender.ACCENT, 6)) {
                // how far, just inside the arrow
                int metres = (int) Math.round(Math.hypot(goal.x - px, goal.z - pz));
                if (metres != this.goalMetres) {
                    this.goalMetres = metres;
                    this.goalText = W2Services.formatDistance(metres);
                }
                float ox = this.projection.x(goal.x, goal.z) - cx, oy = this.projection.y(goal.x, goal.z) - cy;
                float len = (float) Math.sqrt(ox * ox + oy * oy);
                float ux = ox / len, uy = oy / len;
                float d = this.edgeDistance(round, ux, uy) - 16;
                float tw = UxRender.width(UxRender.LIGHT12, this.goalText) + 10;
                float tx = cx + ux * d - tw / 2 - ux * tw * 0.35F, ty = cy + uy * d - 8;
                UxRender.round(tx, ty, tw, 16, 8, alpha(UxRender.WHITE, 0.9F));
                UxRender.textCentered(UxRender.LIGHT12, tx + tw / 2, ty + (16 - UxRender.height(UxRender.LIGHT12)) / 2.0F, this.goalText, alpha(UxRender.ACCENT, 1.0F));
            }
        }
        if (this.north.getCurrentValue()) {
            // north is world -Z
            float ox = this.projection.x(px, pz - 100) - cx, oy = this.projection.y(px, pz - 100) - cy;
            float len = (float) Math.sqrt(ox * ox + oy * oy);
            float ux = ox / len, uy = oy / len;
            float d = this.edgeDistance(round, ux, uy) - 1;
            float nx = cx + ux * d, ny = cy + uy * d;
            UxRender.shadow(nx - 7, ny - 7, 14, 14, 7, 4, 1, 0.2F);
            UxRender.circle(nx, ny, 7.5F, alpha(UxRender.WHITE, 0.95F));
            UxRender.textCentered(UxRender.LIGHT12, nx, ny - UxRender.height(UxRender.LIGHT12) / 2.0F, "N", UxRender.RED);
        }
    }

    /** Draws an edge arrow when (wx, wz) is off the map; true when it did. */
    private boolean arrowTo(boolean round, float cx, float cy, double wx, double wz, int color, float size) {
        float ox = this.projection.x(wx, wz) - cx, oy = this.projection.y(wx, wz) - cy;
        if (this.inside(round, ox, oy, 4)) {
            return false;
        }
        float len = (float) Math.sqrt(ox * ox + oy * oy);
        if (len < 1e-3F) {
            return false;
        }
        float ux = ox / len, uy = oy / len;
        float d = this.edgeDistance(round, ux, uy);
        edgeArrow(cx + ux * d, cy + uy * d, ux, uy, color, size);
        return true;
    }

    /** "X 120  Y 64  Z -45" under the map, in the HUD's light text with a soft shadow. */
    private void drawCoords(int x, int y, int width, double px, double pz) {
        int bx = Mth.floor(px), by = Mth.floor(mc.player.getY()), bz = Mth.floor(pz);
        if (bx != this.coordsBlockX || by != this.coordsBlockY || bz != this.coordsBlockZ) {
            this.coordsBlockX = bx;
            this.coordsBlockY = by;
            this.coordsBlockZ = bz;
            this.coordsText = "X " + bx + "   Y " + by + "   Z " + bz;
        }
        float tw = UxRender.tabularWidth(UxRender.LIGHT14, this.coordsText);
        float tx = x + (width - tw) / 2.0F;
        UxRender.tabular(UxRender.LIGHT14, tx + 1, y + 1, this.coordsText, alpha(0xFF000000, 0.35F));
        UxRender.tabular(UxRender.LIGHT14, tx, y, this.coordsText, ClientColors.LIGHT_GREYISH_BLUE.getColor());
    }
}
