package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.timeline.TimelineScrubber;
import com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.MapTiles;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * W2's {@link MapFrame} with lane UX's motion and pins, a drop-in replacement (W2's MapPanel constructs it; see
 * docs/ux-patches): inertial drag, smooth zoom at the cursor, spring "fly to" for {@link #focus} and recenter,
 * vector pins that scale with zoom, a callout card on click (distance, ETA, Go, More), zoom and recenter buttons,
 * the cursor's coordinates and the Baritone route. MapFrame's public fields stay in step every frame, so W2's
 * screen (editor popover anchoring, {@code selected}) works unchanged.
 * <p>
 * Polish: a right-click menu (Go here, or Guide here without Baritone; Add waypoint, which opens W2's editor as
 * right-click used to; Copy coordinates), a hover card on pins, a Layers panel that filters waypoint types and shows
 * other players (friends in green; off by default, as in 1.16), and tooltips on the buttons. The map image is fetched
 * with a two-chunk margin, so a drag does not refetch at every chunk border, and kept on the GPU ({@link MapTexture})
 * instead of being uploaded every frame. Nothing here allocates per frame except text that changed.
 * <p>
 * Frame times (lane W2): chunks sampled while the map is open are patched into the texture 16x16 at a time
 * ({@link #PATCHES_PER_FRAME} a frame) instead of fetching and uploading the whole image every 10 frames. When a drag
 * reaches the margin's edge the next image is assembled on a worker and swapped in when ready; the image is still
 * fetched on the spot whenever the one on the GPU would no longer cover the view, so what is drawn never changes.
 * Image buffers are reused.
 */
public class UxMapFrame extends MapFrame {
    private static final float BUTTON = 36;
    private static final float CARD_W = 236;
    private static final float CARD_H = 108;
    private static final float MENU_W = 196;
    private static final float MENU_ROW = 32;
    private static final float MENU_HEAD = 34;
    private static final float LAYERS_W = 206;
    private static final float LAYERS_ROW = 32;
    private static final float LAYERS_HEAD = 34;
    /** Chunks fetched beyond the view on each side: the centre may drift this far before the image is fetched again. */
    private static final int MARGIN = 2;
    /** One map is open at a time; its image stays on the GPU between frames and between openings. */
    private static final MapTexture TEXTURE = new MapTexture();
    /** Changed chunks written into the texture per frame; the rest wait for the next frames. */
    private static final int PATCHES_PER_FRAME = 32;
    /** Pending changes past which the whole image is fetched instead. */
    private static final int MAX_PENDING = 2048;
    /** Assembles map images off the client thread (one at a time). */
    private static final Executor BUILDER = runnable -> {
        Thread thread = new Thread(runnable, "Sigma map image");
        thread.setDaemon(true);
        thread.start();
    };
    /** Image buffers not in use, reused for the next image (client thread). */
    private static final ArrayDeque<ByteBuffer> SPARE = new ArrayDeque<>();
    private static final ByteBuffer PATCH = BufferUtils.createByteBuffer(16 * 16 * 3);

    /** The Layers panel's rows: what they show, in order. */
    private enum Layer {
        WAYPOINTS(UxIcons.PIN),
        DEATHS(UxIcons.ALERT),
        PORTALS(UxIcons.RETURN),
        LOGOUTS(UxIcons.POWER),
        PLAYERS(UxIcons.FRIEND);

        final UxIcons icon;

        Layer(UxIcons icon) {
            this.icon = icon;
        }

        String label() {
            return switch (this) {
                case WAYPOINTS -> JelloText.t("maps.layer.waypoints", "Waypoints");
                case DEATHS -> JelloText.t("maps.layer.deaths", "Deaths");
                case PORTALS -> JelloText.t("maps.layer.portals", "Portals");
                case LOGOUTS -> JelloText.t("maps.layer.logouts", "Logouts");
                case PLAYERS -> JelloText.t("maps.layer.players", "Players");
            };
        }

        static Layer of(Waypoint.Type type) {
            return switch (type) {
                case DEATH -> DEATHS;
                case PORTAL -> PORTALS;
                case LOGOUT -> LOGOUTS;
                case MANUAL, STASH -> WAYPOINTS;
            };
        }
    }

    private static final String[] MENU_KEYS = {"menu0", "menu1", "menu2"};
    private static final String[] LAYER_KEYS = {"layer0", "layer1", "layer2", "layer3", "layer4"};
    private static final String[] SWITCH_KEYS = {"switch0", "switch1", "switch2", "switch3", "switch4"};

    /** Hidden layers, for the session. Players start hidden: 1.16's map showed none. */
    private static final EnumSet<Layer> HIDDEN = EnumSet.of(Layer.PLAYERS);

    /** "More" on a pin's card; MapsScreen sets it to open its editor popover. Default: copy the coordinates. */
    public Consumer<Waypoint> onMore = waypoint -> {
        W2Services.copyToClipboard(W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()));
        StatusPill.post(UxIcons.COPY, JelloText.t("maps.coordsCopied", "Coordinates copied"), waypoint.name());
    };

    private final MapView view;
    private double writtenX;
    private double writtenZ;
    private int writtenZoom;
    private boolean wasPressed;
    private int lastMouseX;
    private int lastMouseY;
    private int mouseX = -1;
    /** W1: the timeline scrubber along the bottom (CR-W1-6). */
    private final TimelineScrubber timeline = new TimelineScrubber();
    private int mouseY = -1;

    // map image
    private @Nullable Chunk tile;
    private @Nullable Chunk uploaded;
    private int tileX;
    private int tileZ;
    private int tileSize;
    private int tileRevision = Integer.MIN_VALUE;
    private int framesSinceFetch;
    private final long[] changes = new long[1024];
    private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
    private byte[][] window = new byte[0][];
    private @Nullable CompletableFuture<Build> building;
    /** Counts {@link #fetch}es: a worker image started before the last one is not used. */
    private int fetches;

    /** An image assembled on the worker: {@code size} chunks around ({@code x}, {@code z}), complete at {@code revision}. */
    private record Build(int x, int z, int size, int revision, int fetches, ByteBuffer pixels) {
    }

    // pins and card
    private static final class PinHit {
        Waypoint waypoint;
        float x;
        float y;
        float r;
    }

    private final List<PinHit> pinPool = new ArrayList<>();
    private int pinCount;
    private final List<Waypoint> pinScratch = new ArrayList<>();
    private final Map<UUID, Spring> pinHover = new HashMap<>();
    private final int[] layerCounts = new int[Layer.values().length];
    private @Nullable Waypoint card;
    private final Spring cardOpen = new Spring(0, Spring.BOUNCY_OMEGA);
    private final Map<String, Spring> hovers = new HashMap<>();
    private float @Nullable [] cardRect;

    // buttons, laid out once a frame (frame coordinates: x, y, w, h)
    private final float[] inRect = new float[4];
    private final float[] outRect = new float[4];
    private final float[] centreRect = new float[4];
    private final float[] layersRect = new float[4];
    private final float[] goRect = new float[4];
    private final float[] moreRect = new float[4];

    // right-click menu
    private boolean menuOpen;
    private float menuX;
    private float menuY;
    private int menuBlockX;
    private int menuBlockZ;
    private int menuScreenX;
    private int menuScreenY;
    private final Spring menuPop = new Spring(0, Spring.BOUNCY_OMEGA);
    private String menuHead = "";

    // layers panel
    private boolean layersOpen;
    private final Spring layersPop = new Spring(0, Spring.BOUNCY_OMEGA);

    // the coordinates readout, rebuilt when the block changes
    private int coordsX = Integer.MIN_VALUE;
    private int coordsZ = Integer.MIN_VALUE;
    private String coordsText = "";

    public UxMapFrame(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
        super(parent, name, x, y, width, height);
        this.field20647.setSelfVisible(false);
        Minecraft mc = Minecraft.getInstance();
        double px = mc.player != null ? mc.player.getX() : 0, pz = mc.player != null ? mc.player.getZ() : 0;
        this.view = new MapView(px, pz, this.field20649);
        RouteOverlay.registerWorld();
        this.writeFields();
    }

    public MapView view() {
        return this.view;
    }

    // ---- MapFrame state, kept in step ----

    private double fieldsX() {
        return this.chunkPos.x() * 16.0 - this.field20651 * 16.0;
    }

    private double fieldsZ() {
        return this.chunkPos.z() * 16.0 - this.field20650 * 16.0;
    }

    private void writeFields() {
        double x = this.view.centerX(), z = this.view.centerZ();
        int cx = (int) Math.floor(x / 16.0), cz = (int) Math.floor(z / 16.0);
        if (this.chunkPos == null || this.chunkPos.x() != cx || this.chunkPos.z() != cz) {
            this.chunkPos = new ChunkPos(cx, cz);
        }
        this.field20651 = (float) (cx - x / 16.0);
        this.field20650 = (float) (cz - z / 16.0);
        this.field20649 = Math.round(this.view.zoom());
        this.writtenX = this.fieldsX();
        this.writtenZ = this.fieldsZ();
        this.writtenZoom = this.field20649;
    }

    /** Someone set MapFrame's fields directly (the old API): animate there. */
    private void readExternal() {
        double x = this.fieldsX(), z = this.fieldsZ();
        if (Math.abs(x - this.writtenX) > 0.01 || Math.abs(z - this.writtenZ) > 0.01) {
            this.view.flyTo(x, z);
        }
        if (this.field20649 != this.writtenZoom) {
            this.view.zoomTo(this.field20649, 0, 0);
        }
    }

    private float size() {
        return Math.max(this.widthA, this.heightA);
    }

    @Override
    public void method13076(boolean zoomIn) {
        this.view.zoomTo(this.view.targetZoom() * (zoomIn ? 0.7F : 1 / 0.7F), 0, 0);
        this.method13083();
    }

    @Override
    public void method13077(int x, int z) {
        this.view.flyTo(x + 0.5, z + 0.5);
        this.writtenX = Double.NaN;
    }

    @Override
    public int[] focus(int x, int z, int tipFromTop) {
        this.closeCard();
        this.menuOpen = false;
        float ppb = MapView.pixelsPerBlock(this.size(), this.view.targetZoom());
        double cz = z + 0.5 - (tipFromTop - this.heightA / 2.0F) / ppb;
        this.view.flyTo(x + 0.5, cz);
        return new int[]{this.widthA / 2, tipFromTop};
    }

    // ---- input ----

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        boolean pressed = this.field20909;
        // MapFrame pans in integer-zoom steps while pressed; the view does it here instead.
        this.field20909 = false;
        super.updatePanelDimensions(mouseX, mouseY);
        this.field20909 = pressed;
        if (pressed && !this.wasPressed) {
            this.view.grab();
        } else if (pressed) {
            this.view.drag(mouseX - this.lastMouseX, mouseY - this.lastMouseY);
        } else if (this.wasPressed) {
            this.view.release();
            W2Services.refreshMap();
        }
        this.wasPressed = pressed;
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        this.mouseX = mouseX - this.method13271();
        this.mouseY = mouseY - this.method13272();
        this.timeline.mouse(this.mouseX, this.mouseY);
    }

    @Override
    public void voidEvent3(float scroll) {
        if (this.method13298()) {
            this.menuOpen = false;
            this.view.zoomAt(scroll, this.mouseX - this.widthA / 2.0F, this.mouseY - this.heightA / 2.0F);
            this.method13083();
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        float lx = mouseX - this.method13271(), ly = mouseY - this.method13272();
        this.mouseX = (int) lx;
        this.mouseY = (int) ly;
        this.layoutButtons();
        if (mouseButton == 1 && this.method13298()) {
            this.openMenu(lx, ly, mouseX, mouseY);
            return false;
        }
        if (mouseButton != 0) {
            return super.onClick(mouseX, mouseY, mouseButton);
        }
        if (this.menuOpen) {
            // any left click answers the menu: a row runs, anywhere else just closes it
            int row = this.menuRowAt(lx, ly);
            this.menuOpen = false;
            if (row >= 0) {
                UxRender.sound("click");
                this.runMenu(row);
            }
            return true;
        }
        if (this.layersOpen) {
            int row = this.layerRowAt(lx, ly);
            if (row >= 0) {
                Layer layer = Layer.values()[row];
                if (!HIDDEN.remove(layer)) {
                    HIDDEN.add(layer);
                }
                UxRender.sound("click");
                return true;
            }
            if (!inRect(this.layersRect, lx, ly)) {
                this.layersOpen = false;
                return true;
            }
        }
        if (this.timeline.click(lx, ly)) {
            return true;
        }
        String button = this.buttonAt(lx, ly);
        if (button != null) {
            UxRender.sound("click");
            switch (button) {
                case "in" -> this.method13076(true);
                case "out" -> this.method13076(false);
                case "recenter" -> this.recenter();
                case "layers" -> {
                    this.layersOpen = !this.layersOpen;
                    if (this.layersOpen) {
                        this.closeCard();
                        this.layersPop.snap(0).target(1);
                    }
                }
                case "go" -> this.go(this.card);
                case "more" -> {
                    Waypoint w = this.card;
                    this.closeCard();
                    if (w != null) {
                        this.onMore.accept(w);
                    }
                }
                default -> {
                }
            }
            return true;
        }
        if (this.card != null && this.cardRect != null && inRect(this.cardRect, lx, ly)) {
            return true;
        }
        PinHit pin = this.pinAt(lx, ly);
        if (pin != null) {
            this.method13083();
            this.openCard(pin.waypoint);
            return true;
        }
        this.closeCard();
        return super.onClick(mouseX, mouseY, mouseButton);
    }

    public void recenter() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.view.flyTo(mc.player.getX(), mc.player.getZ());
        }
    }

    public void openCard(Waypoint waypoint) {
        UxRender.sound("pop");
        this.menuOpen = false;
        this.layersOpen = false;
        this.selected = waypoint.id();
        this.card = waypoint;
        this.cardOpen.snap(0).target(1);
    }

    public void closeCard() {
        if (this.card != null) {
            this.card = null;
            this.cardRect = null;
        }
    }

    /** Go (or Stop) on a waypoint, as the card's button does. */
    public void go(@Nullable Waypoint waypoint) {
        if (waypoint == null) {
            return;
        }
        String failure = W2Services.gotoOrStop(waypoint);
        if (failure != null) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("maps.cantGoTo", "Can't go to {0}", waypoint.name()), failure, UxRender.RED, 3200L);
        }
    }

    // ---- the right-click menu ----

    /** Opens the menu for the block under {@code (lx, ly)}; {@code screenX, screenY} anchor W2's editor for Add. */
    public void openMenu(float lx, float ly, int screenX, int screenY) {
        double wx = this.view.worldX(lx - this.widthA / 2.0F), wz = this.view.worldZ(ly - this.heightA / 2.0F);
        this.menuBlockX = (int) Math.floor(wx);
        this.menuBlockZ = (int) Math.floor(wz);
        this.menuScreenX = screenX;
        this.menuScreenY = screenY;
        float h = MENU_HEAD + 3 * MENU_ROW + 8;
        // beside the cursor, flipped to stay inside the map
        this.menuX = lx + 8 + MENU_W <= this.widthA - 8 ? lx + 8 : Math.max(8, lx - 8 - MENU_W);
        this.menuY = ly + 8 + h <= this.heightA - 8 ? ly + 8 : Math.max(8, ly - 8 - h);
        this.menuHead = "X " + this.menuBlockX + "   Z " + this.menuBlockZ;
        this.closeCard();
        this.layersOpen = false;
        this.menuOpen = true;
        this.menuPop.snap(0).target(1);
        UxRender.sound("pop");
    }

    private String menuLabel(int row) {
        return switch (row) {
            case 0 -> W2Services.hasBaritone() ? JelloText.t("maps.menu.goHere", "Go here") : JelloText.t("maps.menu.guideHere", "Guide me here");
            case 1 -> JelloText.t("maps.menu.addWaypoint", "Add waypoint");
            default -> JelloText.t("maps.menu.copyCoords", "Copy coordinates");
        };
    }

    private int menuRowAt(float x, float y) {
        if (!this.menuOpen) {
            return -1;
        }
        for (int i = 0; i < 3; i++) {
            float ry = this.menuY + MENU_HEAD + i * MENU_ROW;
            if (x >= this.menuX + 6 && x <= this.menuX + MENU_W - 6 && y >= ry && y < ry + MENU_ROW) {
                return i;
            }
        }
        return -1;
    }

    private void runMenu(int row) {
        int x = this.menuBlockX, z = this.menuBlockZ;
        switch (row) {
            case 0 -> this.goHere(x, z);
            // W2's editor, as right-click opened it before
            case 1 -> this.method13081(this.menuScreenX, this.menuScreenY, new Vec3i(x, 0, z));
            default -> {
                String text = W2Services.formatCoords(new BlockPos(x, this.surfaceY(x, z), z), false);
                W2Services.copyToClipboard(text);
                StatusPill.post(UxIcons.COPY, JelloText.t("maps.coordsCopied", "Coordinates copied"), text);
            }
        }
    }

    /** Goto a map spot (X and Z only); in guide mode W1's guide shows the way instead. */
    private void goHere(int x, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        String label = x + ", " + z;
        GotoHandle handle = W2Services.pathing().goTo(new BlockPos(x, this.surfaceY(x, z), z), mc.level.dimension(),
                new GotoOptions(GotoOptions.Precision.XZ_ONLY, 2, false, false, label));
        if (!handle.accepted()) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("maps.cantGoTo", "Can't go to {0}", label), handle.failureReason(), UxRender.RED, 3200L);
        }
    }

    /** The surface at a map spot when its chunk is loaded, else the player's height. */
    private int surfaceY(int x, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.hasChunk(x >> 4, z >> 4)) {
            return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        }
        return mc.player != null ? (int) Math.floor(mc.player.getY()) : 64;
    }

    // ---- hit tests ----

    private @Nullable PinHit pinAt(float x, float y) {
        for (int i = this.pinCount - 1; i >= 0; i--) {
            PinHit p = this.pinPool.get(i);
            float dx = x - p.x, dy = y - p.y;
            if (dx * dx + dy * dy <= p.r * p.r) {
                return p;
            }
        }
        return null;
    }

    private static boolean inRect(float @Nullable [] r, float x, float y) {
        return r != null && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3];
    }

    private static void set(float[] r, float x, float y, float w, float h) {
        r[0] = x;
        r[1] = y;
        r[2] = w;
        r[3] = h;
    }

    /** The control rectangles in frame coordinates. */
    private void layoutButtons() {
        float x = this.widthA - 16 - BUTTON, y = this.heightA - 16 - BUTTON * 2;
        set(this.inRect, x, y, BUTTON, BUTTON);
        set(this.outRect, x, y + BUTTON, BUTTON, BUTTON);
        set(this.centreRect, x, y - 10 - BUTTON, BUTTON, BUTTON);
        set(this.layersRect, x, y - 20 - BUTTON * 2, BUTTON, BUTTON);
        if (this.card != null && this.cardRect != null) {
            float[] c = this.cardRect;
            float gw = this.goLabelWidth() + 40;
            set(this.goRect, c[0] + 14, c[1] + c[3] - 40, gw, 28);
            set(this.moreRect, c[0] + 14 + gw + 8, c[1] + c[3] - 40, 36, 28);
        }
    }

    private @Nullable String buttonAt(float x, float y) {
        if (this.card != null && this.cardRect != null) {
            if (inRect(this.goRect, x, y)) {
                return "go";
            }
            if (inRect(this.moreRect, x, y)) {
                return "more";
            }
        }
        if (inRect(this.inRect, x, y)) {
            return "in";
        }
        if (inRect(this.outRect, x, y)) {
            return "out";
        }
        if (inRect(this.centreRect, x, y)) {
            return "recenter";
        }
        return inRect(this.layersRect, x, y) ? "layers" : null;
    }

    private float layersPanelX() {
        return this.layersRect[0] - 10 - LAYERS_W;
    }

    private float layersPanelY() {
        float h = LAYERS_HEAD + Layer.values().length * LAYERS_ROW + 8;
        return Math.min(this.layersRect[1], this.heightA - 16 - h);
    }

    private int layerRowAt(float x, float y) {
        float px = this.layersPanelX(), py = this.layersPanelY();
        for (int i = 0; i < Layer.values().length; i++) {
            float ry = py + LAYERS_HEAD + i * LAYERS_ROW;
            if (x >= px + 6 && x <= px + LAYERS_W - 6 && y >= ry && y < ry + LAYERS_ROW) {
                return i;
            }
        }
        return -1;
    }

    private float hover(String key, boolean on) {
        return this.hovers.computeIfAbsent(key, k -> new Spring(0, Spring.FAST_OMEGA)).target(on ? 1 : 0).get();
    }

    private boolean overlayAt(float x, float y) {
        return this.timeline.contains(x, y) || (this.menuOpen && x >= this.menuX && x <= this.menuX + MENU_W && y >= this.menuY && y <= this.menuY + MENU_HEAD + 3 * MENU_ROW + 8)
                || (this.layersOpen && x >= this.layersPanelX() && x <= this.layersPanelX() + LAYERS_W && y >= this.layersPanelY()
                && y <= this.layersPanelY() + LAYERS_HEAD + Layer.values().length * LAYERS_ROW + 8)
                || this.buttonAt(x, y) != null;
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        float a = Math.max(0, Math.min(1, partialTicks));
        this.readExternal();
        this.view.update(this.size());
        this.writeFields();
        this.layoutButtons();
        float ox = this.xA + this.widthA / 2.0F, oy = this.yA + this.heightA / 2.0F;

        RenderUtil.startScissor(this.xA, this.yA, this.xA + this.widthA, this.yA + this.heightA, true);
        this.drawGround(a);
        Breadcrumbs.drawOnMap(this.view, ox, oy, a); // W1: the breadcrumb trail, under the route
        this.timeline.drawOnMap(this.view, ox, oy, a);
        RouteOverlay.drawOnMap(this.view, ox, oy, a);
        this.drawPins(ox, oy, a);
        this.drawPlayers(ox, oy, a);
        this.drawPlayer(ox, oy, a);
        this.drawMenuSpot(ox, oy, a);
        RenderUtil.restoreScissor();

        this.drawControls(a);
        this.drawCoords(a);
        this.drawCard(ox, oy, a);
        this.drawLayers(a);
        this.drawMenu(a);
        this.timeline.drawBar(this.xA, this.yA, this.widthA, this.heightA, a);
    }

    /** Fetches the image around ({@code cx}, {@code cz}) now, as the map always did (into a reused buffer). */
    private void fetch(int cx, int cz, int size, int revision) {
        if (this.window.length < size * size) {
            this.window = new byte[size * size][];
        }
        if (W2Services.mapWindow(new ChunkPos(cx, cz), size, this.window)) {
            ByteBuffer pixels = spare(size);
            MapTiles.assemble(this.window, size, pixels);
            java.util.Arrays.fill(this.window, 0, size * size, null);
            this.replaceTile(new Chunk(pixels, 16 * size, 16 * size), cx, cz, size);
        }
        this.tileRevision = revision;
        this.framesSinceFetch = 0;
        this.pending.clear();
        this.fetches++;
    }

    /** Collects the chunk images now and assembles them on the worker; {@link #adoptBuild} takes the result. */
    private void startBuild(int cx, int cz, int size, int revision) {
        byte[][] refs = new byte[size * size][];
        if (!W2Services.mapWindow(new ChunkPos(cx, cz), size, refs)) {
            return;
        }
        ByteBuffer pixels = spare(size);
        int fetches = this.fetches;
        this.building = CompletableFuture.supplyAsync(() -> {
            MapTiles.assemble(refs, size, pixels);
            return new Build(cx, cz, size, revision, fetches, pixels);
        }, BUILDER);
    }

    /**
     * Swaps in a finished worker image if it covers the view at the size the view needs and no fetch came after it;
     * otherwise its buffer is kept for later.
     */
    private void adoptBuild(int cx, int cz, int need) {
        CompletableFuture<Build> future = this.building;
        if (future == null || !future.isDone()) {
            return;
        }
        this.building = null;
        Build build = future.exceptionally(error -> null).join();
        if (build == null) {
            return;
        }
        boolean covers = Math.abs(cx - build.x()) <= MARGIN && Math.abs(cz - build.z()) <= MARGIN;
        boolean sized = build.size() >= need + 2 * MARGIN && build.size() <= need + 2 * MARGIN + 8;
        if (!covers || !sized || build.fetches() != this.fetches) {
            if (SPARE.size() < 3) {
                SPARE.push(build.pixels());
            }
            return;
        }
        this.replaceTile(new Chunk(build.pixels(), 16 * build.size(), 16 * build.size()), build.x(), build.z(), build.size());
        // changes after the snapshot are patched in by the revision check that follows
        this.tileRevision = build.revision();
        this.pending.clear();
    }

    private void replaceTile(Chunk fresh, int cx, int cz, int size) {
        Chunk old = this.tile;
        this.tile = fresh;
        this.tileX = cx;
        this.tileZ = cz;
        this.tileSize = size;
        if (old != null && old.field30546 != fresh.field30546 && SPARE.size() < 3) {
            SPARE.push(old.field30546);
        }
    }

    /** A free image buffer for {@code size} chunks a side. Client thread. */
    private static ByteBuffer spare(int size) {
        int bytes = 16 * size * 16 * size * 3;
        while (!SPARE.isEmpty()) {
            ByteBuffer buffer = SPARE.pop();
            if (buffer.capacity() >= bytes) {
                return buffer;
            }
        }
        return BufferUtils.createByteBuffer(bytes);
    }

    /** Writes up to {@link #PATCHES_PER_FRAME} changed chunks into the image and the texture. */
    private void applyPatches(Chunk tile) {
        int half = this.tileSize / 2;
        int pixels = tile.field30544;
        for (int done = 0; done < PATCHES_PER_FRAME && !this.pending.isEmpty(); ) {
            long key = this.pending.dequeueLong();
            int relX = ChunkPos.getX(key) - this.tileX, relZ = ChunkPos.getZ(key) - this.tileZ;
            if (relX < -half || relX >= half || relZ < -half || relZ >= half) {
                continue;
            }
            byte[] rgb = W2Services.mapChunk(key);
            if (rgb == null) {
                continue;
            }
            int row0 = (relX + half) * 16, col0 = (relZ + half) * 16;
            ByteBuffer image = tile.field30546;
            for (int localX = 0; localX < 16; localX++) {
                image.put(((row0 + localX) * pixels + col0) * 3, rgb, localX * 48, 48);
            }
            PATCH.clear();
            PATCH.put(0, rgb, 0, rgb.length);
            TEXTURE.uploadRegion(col0, row0, 16, 16, PATCH);
            done++;
        }
    }

    /** The map image when W1 provides one; otherwise a soft chunk grid so the map still reads as a surface. */
    private void drawGround(float a) {
        int cx = (int) (this.chunkPos.x() - Math.floor(this.field20651)), cz = (int) (this.chunkPos.z() - Math.floor(this.field20650));
        int need = 2 * (int) Math.ceil(this.view.zoom());
        this.framesSinceFetch++;
        int revision = W2Services.mapRevision();
        boolean drifted = this.tile == null || Math.abs(cx - this.tileX) > MARGIN || Math.abs(cz - this.tileZ) > MARGIN;
        boolean resized = this.tileSize < need + 2 * MARGIN || this.tileSize > need + 2 * MARGIN + 8;
        if (!drifted && !resized) {
            this.adoptBuild(cx, cz, need);
        }
        boolean stale = false;
        if (!drifted && !resized && revision != this.tileRevision) {
            int count = W2Services.mapChangesSince(this.tileRevision, this.changes);
            if (count >= 0 && this.pending.size() + count <= MAX_PENDING) {
                for (int i = 0; i < count; i++) {
                    this.pending.enqueue(this.changes[i]);
                }
                this.tileRevision = revision;
            } else {
                stale = this.framesSinceFetch >= 10;
            }
        }
        if (drifted || resized || stale) {
            this.fetch(cx, cz, need + 2 * MARGIN, revision);
        } else if (this.building == null && this.tile != null
                && (Math.abs(cx - this.tileX) >= MARGIN || Math.abs(cz - this.tileZ) >= MARGIN)) {
            this.startBuild(cx, cz, this.tileSize, revision); // at the margin's edge: have the next image ready
        }
        float ppc = this.view.pixelsPerBlock() * 16.0F;
        Chunk tile = this.tile;
        if (tile != null) {
            if (tile != this.uploaded) {
                TEXTURE.upload(tile.field30546, tile.field30544, tile.field30545);
                this.uploaded = tile;
            }
            this.applyPatches(tile);
            // MapFrame's placement, with a fractional zoom: the image is tileSize chunks wide around its centre chunk
            double dx = (this.tileX - cx) * ppc, dz = (this.tileZ - cz) * ppc;
            float d = this.tileSize * ppc;
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (this.xA + this.widthA / 2.0F + dx), (float) (this.yA + this.heightA / 2.0F + dz), 0);
            GL11.glRotatef(-90.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslated(-(this.field20650 - Math.floor(this.field20650)) * ppc, (this.field20651 - Math.floor(this.field20651)) * ppc, 0.0);
            TEXTURE.draw(-d / 2, -d / 2, d, d, alpha(UxRender.WHITE, a), true, false);
            GL11.glPopMatrix();
            return;
        }
        UxRender.rect(this.xA, this.yA, this.widthA, this.heightA, alpha(0xFFE8EDF1, a));
        float step = ppc;
        int every = 1;
        while (step * every < 14) {
            every *= 2;
        }
        double vx = this.view.centerX(), vz = this.view.centerZ();
        float spacing = step * every;
        double blocks = 16.0 * every;
        float x0 = (float) (this.xA + this.widthA / 2.0 - ((vx % blocks + blocks) % blocks) * this.view.pixelsPerBlock());
        float y0 = (float) (this.yA + this.heightA / 2.0 - ((vz % blocks + blocks) % blocks) * this.view.pixelsPerBlock());
        while (x0 > this.xA) {
            x0 -= spacing;
        }
        while (y0 > this.yA) {
            y0 -= spacing;
        }
        int line = alpha(UxRender.TEXT, 0.06F * a);
        for (float x = x0; x < this.xA + this.widthA; x += spacing) {
            UxRender.rect(x, this.yA, 1, this.heightA, line);
        }
        for (float y = y0; y < this.yA + this.heightA; y += spacing) {
            UxRender.rect(this.xA, y, this.widthA, 1, line);
        }
    }

    private float pinScale() {
        float ppb = this.view.pixelsPerBlock();
        return Math.max(0.62F, Math.min(1.15F, 0.62F + 0.2F * (float) (Math.log(Math.max(0.01, ppb)) / Math.log(2) + 1)));
    }

    private PinHit nextHit() {
        if (this.pinCount == this.pinPool.size()) {
            this.pinPool.add(new PinHit());
        }
        return this.pinPool.get(this.pinCount++);
    }

    private void drawPins(float ox, float oy, float a) {
        PinHit hovered = this.overlayAt(this.mouseX, this.mouseY) ? null : this.pinAt(this.mouseX, this.mouseY);
        Waypoint hoveredPin = hovered != null ? hovered.waypoint : null;
        this.pinCount = 0;
        java.util.Arrays.fill(this.layerCounts, 0);
        WaypointStore store = W2Services.waypoints();
        this.pinScratch.clear();
        this.pinScratch.addAll(store.inDimension(store.currentDimension()));
        float s = this.pinScale();
        boolean labels = this.view.pixelsPerBlock() >= 1.5F;
        Waypoint hoverCard = null;
        float hoverX = 0, hoverY = 0;
        // the selected pin last, so it draws on top
        for (int pass = 0; pass < 2; pass++) {
            for (Waypoint w : this.pinScratch) {
                boolean sel = w.id().equals(this.selected);
                if (sel != (pass == 1) || !w.visible()) {
                    continue;
                }
                Layer layer = Layer.of(w.type());
                this.layerCounts[layer.ordinal()]++;
                if (HIDDEN.contains(layer) && !sel) {
                    continue;
                }
                float tx = ox + this.view.screenX(w.pos().getX() + 0.5), ty = oy + this.view.screenY(w.pos().getZ() + 0.5);
                if (tx < this.xA - 60 || tx > this.xA + this.widthA + 60 || ty < this.yA - 20 || ty > this.yA + this.heightA + 80) {
                    continue;
                }
                boolean hover = hoveredPin != null && hoveredPin.id().equals(w.id());
                float h = this.pinHover.computeIfAbsent(w.id(), k -> new Spring(0, Spring.FAST_OMEGA)).target(hover || sel ? 1 : 0).get();
                float ps = s * (1 + 0.18F * h);
                drawPin(tx, ty, ps, w.color() | 0xFF000000, sel, a);
                PinHit hit = this.nextHit();
                hit.waypoint = w;
                hit.x = tx - this.xA;
                hit.y = ty - this.yA - 22 * ps;
                hit.r = 15 * ps + 4;
                if (hover && !sel && this.card == null) {
                    // drawn after the other pins, as a small card
                    hoverCard = w;
                    hoverX = tx;
                    hoverY = ty;
                } else if (labels || hover || sel) {
                    float lw = UxRender.width(UxRender.LIGHT14, w.name()) + 14;
                    float lx = tx - lw / 2, ly = ty + 5;
                    UxRender.round(lx, ly, lw, 18, 9, alpha(UxRender.WHITE, 0.9F * a));
                    UxRender.textCentered(UxRender.LIGHT14, tx, ly + (18 - UxRender.height(UxRender.LIGHT14)) / 2.0F, w.name(), alpha(UxRender.TEXT, 0.75F * a));
                }
            }
        }
        if (hoverCard != null) {
            this.drawHoverCard(hoverCard, hoverX, hoverY, a);
        }
    }

    /** Under a hovered pin: its name, and how far it is and where. */
    private void drawHoverCard(Waypoint w, float tx, float ty, float a) {
        double dist = W2Services.distanceTo(w.pos(), w.dim(), w.yKnown());
        String info = (dist >= 0 ? W2Services.formatDistance(dist) + "   " : "") + W2Services.formatCoords(w.pos(), w.yKnown());
        float cw = Math.max(UxRender.width(UxRender.LIGHT14, w.name()), UxRender.tabularWidth(UxRender.LIGHT12, info)) + 22;
        float ch = 38;
        float cx = Math.max(this.xA + 6, Math.min(this.xA + this.widthA - 6 - cw, tx - cw / 2)), cy = ty + 6;
        UxRender.shadow(cx, cy, cw, ch, 10, 10, 2, 0.14F * a);
        UxRender.round(cx, cy, cw, ch, 10, alpha(UxRender.WHITE, 0.97F * a));
        UxRender.circle(cx + 12, cy + 12, 3.5F, alpha(w.color() | 0xFF000000, a));
        UxRender.text(UxRender.LIGHT14, cx + 20, cy + 5, w.name(), alpha(UxRender.TEXT, 0.85F * a));
        UxRender.tabular(UxRender.LIGHT12, cx + 11, cy + 21, info, alpha(UxRender.TEXT, 0.5F * a));
    }

    /** A vector pin with its tip at (tx, ty): white-rimmed teardrop in the waypoint's colour. */
    public static void drawPin(float tx, float ty, float s, int color, boolean selected, float a) {
        float hy = ty - 22 * s, r = 11 * s;
        if (selected) {
            UxRender.glow(tx, hy, 30 * s, alpha(UxRender.ACCENT, 0.35F * a));
        }
        UxRender.shadow(tx - 5 * s, ty - 2 * s, 10 * s, 4 * s, 2 * s, 5 * s, 1, 0.25F * a);
        UxRender.circle(tx, hy, r + 2 * s, alpha(UxRender.WHITE, a));
        UxRender.convex(new float[]{tx - 9.6F * s, hy + 5.5F * s, tx + 9.6F * s, hy + 5.5F * s, tx, ty + 1.5F * s}, alpha(UxRender.WHITE, a));
        UxRender.circle(tx, hy, r, alpha(color, a));
        UxRender.convex(new float[]{tx - 8 * s, hy + 5 * s, tx + 8 * s, hy + 5 * s, tx, ty - 1 * s}, alpha(color, a));
        UxRender.circle(tx, hy, 4.2F * s, alpha(UxRender.WHITE, a));
    }

    /** Other players (Layers > Players): white dots, friends green, the name on hover. */
    private void drawPlayers(float ox, float oy, float a) {
        Minecraft mc = Minecraft.getInstance();
        if (HIDDEN.contains(Layer.PLAYERS) || mc.level == null || mc.player == null) {
            return;
        }
        var friends = Client.getInstance().friendManager;
        for (Player other : mc.level.players()) {
            if (other == mc.player || other.isSpectator()) {
                continue;
            }
            float px = ox + this.view.screenX(other.getX()), py = oy + this.view.screenY(other.getZ());
            if (px < this.xA - 10 || px > this.xA + this.widthA + 10 || py < this.yA - 10 || py > this.yA + this.heightA + 10) {
                continue;
            }
            boolean friend = friends != null && friends.isFriend(other);
            drawPlayerDot(px, py, friend ? UxRender.GREEN : UxRender.TEXT, 1, a);
            float dx = this.xA + this.mouseX - px, dy = this.yA + this.mouseY - py;
            if (dx * dx + dy * dy <= 64) {
                String name = other.getGameProfile().name();
                float lw = UxRender.width(UxRender.LIGHT14, name) + 14;
                UxRender.round(px - lw / 2, py + 8, lw, 18, 9, alpha(UxRender.WHITE, 0.92F * a));
                UxRender.textCentered(UxRender.LIGHT14, px, py + 8 + (18 - UxRender.height(UxRender.LIGHT14)) / 2.0F, name,
                        alpha(friend ? UxRender.GREEN : UxRender.TEXT, 0.85F * a));
            }
        }
    }

    /** Another player's dot: white rim, filled with {@code color}; shared with the mini-map. */
    public static void drawPlayerDot(float x, float y, int color, float scale, float a) {
        UxRender.shadow(x - 5 * scale, y - 5 * scale, 10 * scale, 10 * scale, 5 * scale, 4, 1, 0.2F * a);
        UxRender.circle(x, y, 5.5F * scale, alpha(UxRender.WHITE, a));
        UxRender.circle(x, y, 3.8F * scale, alpha(color, a));
    }

    private void drawPlayer(float ox, float oy, float a) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        float px = ox + this.view.screenX(mc.player.getX()), py = oy + this.view.screenY(mc.player.getZ());
        double yaw = Math.toRadians(mc.player.getYRot());
        float dx = (float) -Math.sin(yaw), dy = (float) Math.cos(yaw);
        float nx = -dy, ny = dx;
        UxRender.convex(new float[]{px + nx * 9, py + ny * 9, px + dx * 30 + nx * 13, py + dy * 30 + ny * 13,
                px + dx * 30 - nx * 13, py + dy * 30 - ny * 13, px - nx * 9, py - ny * 9}, alpha(UxRender.ACCENT, 0.18F * a));
        UxRender.shadow(px - 9, py - 9, 18, 18, 9, 6, 1, 0.2F * a);
        UxRender.circle(px, py, 9, alpha(UxRender.WHITE, a));
        UxRender.circle(px, py, 6.5F, alpha(UxRender.ACCENT, a));
    }

    /** While the menu is open: a ring on the block it is about. */
    private void drawMenuSpot(float ox, float oy, float a) {
        if (!this.menuOpen) {
            return;
        }
        float px = ox + this.view.screenX(this.menuBlockX + 0.5), py = oy + this.view.screenY(this.menuBlockZ + 0.5);
        float o = Math.max(0, Math.min(1, this.menuPop.get()));
        UxRender.glow(px, py, 22, alpha(UxRender.ACCENT, 0.3F * a * o));
        UxRender.circle(px, py, 7, alpha(UxRender.WHITE, a));
        UxRender.circle(px, py, 4.5F, alpha(UxRender.ACCENT, a));
    }

    private void drawButton(float[] r, String key, UxIcons icon, int iconColor, boolean active, float a) {
        float rx = this.xA + r[0], ry = this.yA + r[1];
        float hv = this.hover(key, inRect(r, this.mouseX, this.mouseY));
        UxRender.shadow(rx, ry, BUTTON, BUTTON, 10, 10, 2, 0.12F * a);
        UxRender.round(rx, ry, BUTTON, BUTTON, 10, alpha(active ? UxRender.mix(UxRender.WHITE, UxRender.ACCENT, 0.12F) : UxRender.WHITE, 0.96F * a));
        if (hv > 0.01F) {
            UxRender.round(rx + 3, ry + 3, BUTTON - 6, BUTTON - 6, 8, alpha(UxRender.TEXT, 0.05F * hv * a));
        }
        icon.draw(rx + BUTTON / 2, ry + BUTTON / 2, 17, alpha(iconColor, a));
    }

    private void drawControls(float a) {
        float x = this.xA + this.inRect[0], y = this.yA + this.inRect[1];
        UxRender.shadow(x, y, BUTTON, BUTTON * 2, 10, 10, 2, 0.12F * a);
        UxRender.round(x, y, BUTTON, BUTTON * 2, 10, alpha(UxRender.WHITE, 0.96F * a));
        float hi = this.hover("in", inRect(this.inRect, this.mouseX, this.mouseY)), ho = this.hover("out", inRect(this.outRect, this.mouseX, this.mouseY));
        if (hi > 0.01F) {
            UxRender.round(x + 3, y + 3, BUTTON - 6, BUTTON - 6, 8, alpha(UxRender.TEXT, 0.05F * hi * a));
        }
        if (ho > 0.01F) {
            UxRender.round(x + 3, y + BUTTON + 3, BUTTON - 6, BUTTON - 6, 8, alpha(UxRender.TEXT, 0.05F * ho * a));
        }
        UxRender.hairline(x + 8, y + BUTTON, BUTTON - 16, alpha(UxRender.TEXT, 0.1F * a));
        boolean canIn = this.view.targetZoom() > MapView.MIN_ZOOM + 0.01F, canOut = this.view.targetZoom() < MapView.MAX_ZOOM - 0.01F;
        UxIcons.PLUS.draw(x + BUTTON / 2, y + BUTTON / 2, 16, alpha(UxRender.TEXT, (canIn ? 0.7F : 0.25F) * a));
        UxIcons.MINUS.draw(x + BUTTON / 2, y + BUTTON * 1.5F, 16, alpha(UxRender.TEXT, (canOut ? 0.7F : 0.25F) * a));

        this.drawButton(this.centreRect, "recenter", UxIcons.RECENTER, UxRender.ACCENT, false, a);
        this.drawButton(this.layersRect, "layers", UxIcons.LIST, this.layersOpen ? UxRender.ACCENT : UxRender.TEXT, this.layersOpen, a);
        if (!this.menuOpen && !this.layersOpen) {
            this.tooltip(this.centreRect, "recenter", JelloText.t("maps.centre", "Centre on me"), a);
            this.tooltip(this.layersRect, "layers", JelloText.t("maps.layers", "Layers"), a);
        }
    }

    /** A small label left of a button while it is hovered. */
    private void tooltip(float[] r, String key, String text, float a) {
        float t = this.hover(text, inRect(r, this.mouseX, this.mouseY));
        if (t < 0.02F) {
            return;
        }
        float w = UxRender.width(UxRender.LIGHT14, text) + 18;
        float x = this.xA + r[0] - 8 - w + (1 - t) * 6, y = this.yA + r[1] + (BUTTON - 24) / 2;
        UxRender.shadow(x, y, w, 24, 12, 8, 2, 0.12F * a * t);
        UxRender.round(x, y, w, 24, 12, alpha(UxRender.WHITE, 0.96F * a * t));
        UxRender.text(UxRender.LIGHT14, x + 9, y + (24 - UxRender.height(UxRender.LIGHT14)) / 2.0F, text, alpha(UxRender.TEXT, 0.75F * a * t));
    }

    /** The cursor's block (or the centre's), bottom left, in tabular digits. */
    private void drawCoords(float a) {
        boolean over = this.mouseX >= 0 && this.mouseX < this.widthA && this.mouseY >= 0 && this.mouseY < this.heightA;
        double wx = over ? this.view.worldX(this.mouseX - this.widthA / 2.0F) : this.view.centerX();
        double wz = over ? this.view.worldZ(this.mouseY - this.heightA / 2.0F) : this.view.centerZ();
        int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
        if (bx != this.coordsX || bz != this.coordsZ) {
            this.coordsX = bx;
            this.coordsZ = bz;
            this.coordsText = "X " + bx + "   Z " + bz;
        }
        String text = this.coordsText;
        float w = UxRender.tabularWidth(UxRender.LIGHT14, text) + 20;
        float x = this.xA + 16, y = this.yA + this.heightA - 16 - 26;
        UxRender.round(x, y, w, 26, 13, alpha(UxRender.WHITE, 0.9F * a));
        UxRender.tabular(UxRender.LIGHT14, x + 10, y + (26 - UxRender.height(UxRender.LIGHT14)) / 2.0F, text, alpha(UxRender.TEXT, 0.6F * a));
    }

    private String goLabel() {
        return this.card != null && W2Services.isActiveGoal(this.card) ? JelloText.t("maps.stop", "Stop") : W2Services.gotoLabel(this.card);
    }

    private float goLabelWidth() {
        return UxRender.width(UxRender.LIGHT14, this.goLabel());
    }

    private void drawCard(float ox, float oy, float a) {
        Waypoint w = this.card;
        if (w == null) {
            return;
        }
        Waypoint live = null;
        for (Waypoint p : W2Services.waypoints().all()) {
            if (p.id().equals(w.id())) {
                live = p;
                break;
            }
        }
        if (live == null || !live.dim().equals(W2Services.waypoints().currentDimension())) {
            this.closeCard();
            return;
        }
        this.card = live;
        float s = this.pinScale() * 1.18F;
        float tx = ox + this.view.screenX(live.pos().getX() + 0.5), ty = oy + this.view.screenY(live.pos().getZ() + 0.5);
        float cx = Math.max(this.xA + 10, Math.min(this.xA + this.widthA - 10 - CARD_W, tx - CARD_W / 2));
        boolean above = ty - 30 * s - 12 - CARD_H >= this.yA + 8;
        float cy = above ? ty - 30 * s - 12 - CARD_H : ty + 12;
        if (this.cardRect == null) {
            this.cardRect = new float[4];
        }
        set(this.cardRect, cx - this.xA, cy - this.yA, CARD_W, CARD_H);
        this.layoutButtons();
        float o = this.cardOpen.get();
        float ca = a * Math.max(0, Math.min(1, o * 1.6F));
        GL11.glPushMatrix();
        float px = Math.max(cx + 16, Math.min(cx + CARD_W - 16, tx)), py = above ? cy + CARD_H : cy;
        GL11.glTranslatef(px, py, 0);
        float sc = 0.85F + 0.15F * o;
        GL11.glScalef(sc, sc, 1);
        GL11.glTranslatef(-px, -py, 0);
        UxRender.shadow(cx, cy, CARD_W, CARD_H, 14, 18, 5, 0.16F * ca);
        UxRender.round(cx, cy, CARD_W, CARD_H, 14, alpha(UxRender.WHITE, 0.97F * ca));
        UxRender.convex(above ? new float[]{px - 8, py - 0.5F, px + 8, py - 0.5F, px, py + 7}
                : new float[]{px - 8, py + 0.5F, px, py - 7, px + 8, py + 0.5F}, alpha(UxRender.WHITE, 0.97F * ca));

        UxRender.circle(cx + 22, cy + 22, 6, alpha(live.color() | 0xFF000000, ca));
        UxRender.textFit(UxRender.LIGHT20, cx + 36, cy + 11, live.name(), (int) CARD_W - 50, alpha(UxRender.TEXT, 0.85F * ca));
        double dist = W2Services.distanceTo(live.pos(), live.dim(), live.yKnown());
        PathStatus status = W2Services.pathing().status();
        boolean active = W2Services.isActiveGoal(live);
        double eta = active ? status.etaTicks() : dist < 0 ? -1 : dist / 4.317 * 20.0;
        String distText = W2Services.formatDistance(active && status.distance() >= 0 ? status.distance() : dist);
        String etaText = (active || eta < 0 ? "" : "~") + W2Services.formatEta(eta);
        float iy = cy + 38;
        UxIcons.WAYPOINT.draw(cx + 20, iy + 7, 12, alpha(UxRender.TEXT, 0.4F * ca));
        UxRender.tabular(UxRender.LIGHT14, cx + 30, iy, distText, alpha(UxRender.TEXT, 0.65F * ca));
        float ex = cx + 30 + UxRender.tabularWidth(UxRender.LIGHT14, distText) + 16;
        UxIcons.CLOCK.draw(ex + 6, iy + 7, 12, alpha(UxRender.TEXT, 0.4F * ca));
        UxRender.tabular(UxRender.LIGHT14, ex + 16, iy, etaText, alpha(UxRender.TEXT, 0.65F * ca));

        float[] go = this.goRect, more = this.moreRect;
        String coords = W2Services.formatCoords(live.pos(), live.yKnown());
        float coordsLeft = this.xA + more[0] + more[2] + 10;
        if (cx + CARD_W - 14 - UxRender.tabularWidth(UxRender.LIGHT14, coords) >= coordsLeft) {
            UxRender.tabularRight(UxRender.LIGHT14, cx + CARD_W - 14, this.yA + go[1] + (28 - UxRender.height(UxRender.LIGHT14)) / 2.0F, coords,
                    alpha(UxRender.TEXT, 0.4F * ca));
        }

        float gx = this.xA + go[0], gy = this.yA + go[1];
        float hg = this.hover("go", inRect(go, this.mouseX, this.mouseY));
        int goColor = active ? UxRender.RED : UxRender.ACCENT;
        UxRender.round(gx, gy, go[2], go[3], 14, alpha(UxRender.mix(goColor, 0xFF000000, 0.1F * hg), ca));
        (active ? UxIcons.STOP : UxIcons.GO).draw(gx + 15, gy + 14, 12, alpha(UxRender.WHITE, ca));
        UxRender.text(UxRender.LIGHT14, gx + 26, gy + (28 - UxRender.height(UxRender.LIGHT14)) / 2.0F, this.goLabel(), alpha(UxRender.WHITE, ca));
        float mx = this.xA + more[0], my = this.yA + more[1];
        float hm = this.hover("more", inRect(more, this.mouseX, this.mouseY));
        UxRender.round(mx, my, more[2], more[3], 14, alpha(UxRender.TEXT, (0.06F + 0.05F * hm) * ca));
        UxIcons.MORE.draw(mx + more[2] / 2, my + 14, 16, alpha(UxRender.TEXT, 0.6F * ca));
        GL11.glPopMatrix();
    }

    // ---- for the dev harness ----

    /** For the dev harness: a control's centre in frame coordinates ("in", "out", "recenter", "layers", "go", "more"), or null. */
    public float @Nullable [] buttonCentreForHarness(String name) {
        this.layoutButtons();
        float[] r = switch (name) {
            case "in" -> this.inRect;
            case "out" -> this.outRect;
            case "recenter" -> this.centreRect;
            case "layers" -> this.layersRect;
            case "go" -> this.card != null ? this.goRect : null;
            case "more" -> this.card != null ? this.moreRect : null;
            default -> null;
        };
        return r == null ? null : new float[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    /** For the dev harness: where a pin's head was drawn last frame, in frame coordinates, or null. */
    public float @Nullable [] pinForHarness(UUID id) {
        for (int i = 0; i < this.pinCount; i++) {
            PinHit hit = this.pinPool.get(i);
            if (hit.waypoint.id().equals(id)) {
                return new float[]{hit.x, hit.y};
            }
        }
        return null;
    }

    /** For the dev harness: the right-click menu's row centre in frame coordinates, or null when it is closed. */
    public float @Nullable [] menuRowForHarness(int row) {
        return this.menuOpen ? new float[]{this.menuX + MENU_W / 2, this.menuY + MENU_HEAD + row * MENU_ROW + MENU_ROW / 2} : null;
    }

    /** Pops out of a corner on a spring, like the pin card. */
    private void pop(float o, float px, float py) {
        float sc = 0.88F + 0.12F * o;
        GL11.glTranslatef(px, py, 0);
        GL11.glScalef(sc, sc, 1);
        GL11.glTranslatef(-px, -py, 0);
    }

    /** The right-click menu: the block's coordinates, then Go here, Add waypoint and Copy coordinates. */
    private void drawMenu(float a) {
        if (!this.menuOpen) {
            return;
        }
        float o = this.menuPop.get();
        float ma = a * Math.max(0, Math.min(1, o * 1.6F));
        float x = this.xA + this.menuX, y = this.yA + this.menuY, h = MENU_HEAD + 3 * MENU_ROW + 8;
        GL11.glPushMatrix();
        this.pop(o, x, y);
        UxRender.shadow(x, y, MENU_W, h, 12, 16, 4, 0.16F * ma);
        UxRender.round(x, y, MENU_W, h, 12, alpha(UxRender.WHITE, 0.97F * ma));
        UxIcons.WAYPOINT.draw(x + 18, y + 18, 12, alpha(UxRender.TEXT, 0.4F * ma));
        UxRender.tabular(UxRender.LIGHT14, x + 30, y + 18 - UxRender.height(UxRender.LIGHT14) / 2.0F, this.menuHead, alpha(UxRender.TEXT, 0.55F * ma));
        UxRender.hairline(x + 12, y + MENU_HEAD - 3, MENU_W - 24, alpha(UxRender.TEXT, 0.08F * ma));
        for (int i = 0; i < 3; i++) {
            float ry = y + MENU_HEAD + i * MENU_ROW;
            boolean over = this.menuRowAt(this.mouseX, this.mouseY) == i;
            float hv = this.hover(MENU_KEYS[i], over);
            if (hv > 0.01F) {
                UxRender.round(x + 6, ry + 1, MENU_W - 12, MENU_ROW - 2, 8, alpha(i == 0 ? UxRender.ACCENT : UxRender.TEXT, (i == 0 ? 0.1F : 0.05F) * hv * ma));
            }
            UxIcons icon = i == 0 ? UxIcons.GO : i == 1 ? UxIcons.PIN : UxIcons.COPY;
            int color = i == 0 ? UxRender.ACCENT : UxRender.TEXT;
            icon.draw(x + 22, ry + MENU_ROW / 2, 14, alpha(color, (i == 0 ? 1.0F : 0.55F) * ma));
            UxRender.text(UxRender.LIGHT14, x + 38, ry + (MENU_ROW - UxRender.height(UxRender.LIGHT14)) / 2.0F, this.menuLabel(i),
                    alpha(i == 0 ? UxRender.ACCENT : UxRender.TEXT, (i == 0 ? 1.0F : 0.8F) * ma));
        }
        GL11.glPopMatrix();
    }

    /** Layers: what the map shows, with a count and a switch per row. The rows double as the legend. */
    private void drawLayers(float a) {
        if (!this.layersOpen) {
            return;
        }
        float o = this.layersPop.get();
        float la = a * Math.max(0, Math.min(1, o * 1.6F));
        float x = this.xA + this.layersPanelX(), y = this.yA + this.layersPanelY();
        float h = LAYERS_HEAD + Layer.values().length * LAYERS_ROW + 8;
        GL11.glPushMatrix();
        this.pop(o, x + LAYERS_W, y);
        UxRender.shadow(x, y, LAYERS_W, h, 12, 16, 4, 0.16F * la);
        UxRender.round(x, y, LAYERS_W, h, 12, alpha(UxRender.WHITE, 0.97F * la));
        UxRender.text(UxRender.LIGHT14, x + 16, y + 18 - UxRender.height(UxRender.LIGHT14) / 2.0F, JelloText.t("maps.showOnMap", "Show on the map"), alpha(UxRender.TEXT, 0.5F * la));
        UxRender.hairline(x + 12, y + LAYERS_HEAD - 3, LAYERS_W - 24, alpha(UxRender.TEXT, 0.08F * la));
        Minecraft mc = Minecraft.getInstance();
        int players = 0;
        if (mc.level != null) {
            for (Player other : mc.level.players()) {
                if (other != mc.player && !other.isSpectator()) {
                    players++;
                }
            }
        }
        for (Layer layer : Layer.values()) {
            float ry = y + LAYERS_HEAD + layer.ordinal() * LAYERS_ROW;
            boolean on = !HIDDEN.contains(layer);
            float hv = this.hover(LAYER_KEYS[layer.ordinal()], this.layerRowAt(this.mouseX, this.mouseY) == layer.ordinal());
            if (hv > 0.01F) {
                UxRender.round(x + 6, ry + 1, LAYERS_W - 12, LAYERS_ROW - 2, 8, alpha(UxRender.TEXT, 0.05F * hv * la));
            }
            int color = layer == Layer.PLAYERS ? UxRender.GREEN : layer == Layer.DEATHS ? UxRender.RED : UxRender.ACCENT;
            layer.icon.draw(x + 22, ry + LAYERS_ROW / 2, 14, alpha(on ? color : UxRender.TEXT, (on ? 1.0F : 0.3F) * la));
            float ty = ry + (LAYERS_ROW - UxRender.height(UxRender.LIGHT14)) / 2.0F;
            UxRender.text(UxRender.LIGHT14, x + 38, ty, layer.label(), alpha(UxRender.TEXT, (on ? 0.8F : 0.45F) * la));
            int count = layer == Layer.PLAYERS ? players : this.layerCounts[layer.ordinal()];
            float sx = x + LAYERS_W - 16 - 30;
            UxRender.tabularRight(UxRender.LIGHT14, sx - 10, ty, Integer.toString(count), alpha(UxRender.TEXT, 0.35F * la));
            float t = this.hovers.computeIfAbsent(SWITCH_KEYS[layer.ordinal()], k -> new Spring(0, Spring.FAST_OMEGA)).target(on ? 1 : 0).get();
            float swy = ry + (LAYERS_ROW - 18) / 2;
            UxRender.round(sx, swy, 30, 18, 9, alpha(UxRender.mix(UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.18F), UxRender.ACCENT, t), la));
            UxRender.shadow(sx + 2 + 12 * t, swy + 2, 14, 14, 7, 4, 1, 0.12F * la);
            UxRender.circle(sx + 9 + 12 * t, swy + 9, 7, alpha(UxRender.WHITE, la));
        }
        GL11.glPopMatrix();
    }
}
