package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * W2's {@link MapFrame} with lane UX's motion and pins, a drop-in replacement (W2's MapPanel constructs it; see
 * docs/ux-patches): inertial drag, smooth zoom at the cursor, spring "fly to" for {@link #focus} and recenter,
 * vector pins that scale with zoom, a callout card on click (distance, ETA, Go, More), zoom and recenter buttons,
 * the cursor's coordinates and the Baritone route. MapFrame's public fields stay in step every frame, so W2's
 * screen (right-click menu, editor popover anchoring, {@code selected}) works unchanged.
 */
public class UxMapFrame extends MapFrame {
    private static final float BUTTON = 36;
    private static final float CARD_W = 236;
    private static final float CARD_H = 108;

    /** "More" on a pin's card; MapsScreen sets it to open its editor popover. Default: copy the coordinates. */
    public Consumer<Waypoint> onMore = waypoint -> {
        W2Services.copyToClipboard(W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()));
        StatusPill.post(UxIcons.COPY, "Coordinates copied", waypoint.name());
    };

    private final MapView view;
    private double writtenX;
    private double writtenZ;
    private int writtenZoom;
    private boolean wasPressed;
    private int lastMouseX;
    private int lastMouseY;
    private int mouseX = -1;
    private int mouseY = -1;

    // map image
    private Chunk tile;
    private ChunkPos tileCentre;
    private int tileSize;
    private int tileRevision = Integer.MIN_VALUE;
    private int framesSinceFetch;

    // pins and card
    private record PinHit(Waypoint waypoint, float x, float y, float r) {
    }

    private final List<PinHit> pinHits = new ArrayList<>();
    private final Map<UUID, Spring> pinHover = new HashMap<>();
    private Waypoint card;
    private final Spring cardOpen = new Spring(0, Spring.BOUNCY_OMEGA);
    private final Map<String, Spring> hovers = new HashMap<>();
    private float[] cardRect;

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
        this.chunkPos = new ChunkPos((int) Math.floor(x / 16.0), (int) Math.floor(z / 16.0));
        this.field20651 = (float) (this.chunkPos.x() - x / 16.0);
        this.field20650 = (float) (this.chunkPos.z() - z / 16.0);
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
    }

    @Override
    public void voidEvent3(float scroll) {
        if (this.method13298()) {
            this.view.zoomAt(scroll, this.mouseX - this.widthA / 2.0F, this.mouseY - this.heightA / 2.0F);
            this.method13083();
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        float lx = mouseX - this.method13271(), ly = mouseY - this.method13272();
        this.mouseX = (int) lx;
        this.mouseY = (int) ly;
        if (mouseButton == 1 && this.method13298()) {
            double wx = this.view.worldX(lx - this.widthA / 2.0F), wz = this.view.worldZ(ly - this.heightA / 2.0F);
            this.method13081(mouseX, mouseY, new Vec3i((int) Math.floor(wx), 0, (int) Math.floor(wz)));
            return false;
        }
        if (mouseButton != 0) {
            return super.onClick(mouseX, mouseY, mouseButton);
        }
        String button = this.buttonAt(lx, ly);
        if (button != null) {
            UxRender.sound("click");
            switch (button) {
                case "in" -> this.method13076(true);
                case "out" -> this.method13076(false);
                case "recenter" -> this.recenter();
                case "go" -> this.go(this.card);
                case "more" -> {
                    Waypoint w = this.card;
                    this.closeCard();
                    this.onMore.accept(w);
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
            this.openCard(pin.waypoint());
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
    public void go(Waypoint waypoint) {
        if (waypoint == null) {
            return;
        }
        String failure = W2Services.gotoOrStop(waypoint);
        if (failure != null) {
            StatusPill.post(UxIcons.ALERT, "Can't go to " + waypoint.name(), failure, UxRender.RED, 3200L);
        }
    }

    private PinHit pinAt(float x, float y) {
        for (int i = this.pinHits.size() - 1; i >= 0; i--) {
            PinHit p = this.pinHits.get(i);
            float dx = x - p.x(), dy = y - p.y();
            if (dx * dx + dy * dy <= p.r() * p.r()) {
                return p;
            }
        }
        return null;
    }

    private static boolean inRect(float[] r, float x, float y) {
        return r != null && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3];
    }

    /** The control rectangles in frame coordinates: name to x, y, w, h. */
    private Map<String, float[]> buttons() {
        Map<String, float[]> b = new HashMap<>();
        float x = this.widthA - 16 - BUTTON, y = this.heightA - 16 - BUTTON * 2;
        b.put("in", new float[]{x, y, BUTTON, BUTTON});
        b.put("out", new float[]{x, y + BUTTON, BUTTON, BUTTON});
        b.put("recenter", new float[]{x, y - 10 - BUTTON, BUTTON, BUTTON});
        if (this.card != null && this.cardRect != null) {
            float[] c = this.cardRect;
            float gw = this.goLabelWidth() + 40;
            b.put("go", new float[]{c[0] + 14, c[1] + c[3] - 40, gw, 28});
            b.put("more", new float[]{c[0] + 14 + gw + 8, c[1] + c[3] - 40, 36, 28});
        }
        return b;
    }

    private String buttonAt(float x, float y) {
        for (Map.Entry<String, float[]> e : this.buttons().entrySet()) {
            if (inRect(e.getValue(), x, y)) {
                return e.getKey();
            }
        }
        return null;
    }

    private float hover(String key, boolean on) {
        return this.hovers.computeIfAbsent(key, k -> new Spring(0, Spring.FAST_OMEGA)).target(on ? 1 : 0).get();
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        float a = Math.max(0, Math.min(1, partialTicks));
        this.readExternal();
        this.view.update(this.size());
        this.writeFields();
        float ox = this.xA + this.widthA / 2.0F, oy = this.yA + this.heightA / 2.0F;

        RenderUtil.startScissor(this.xA, this.yA, this.xA + this.widthA, this.yA + this.heightA, true);
        this.drawGround(a);
        Breadcrumbs.drawOnMap(this.view, ox, oy, a); // W1: the breadcrumb trail, under the route
        RouteOverlay.drawOnMap(this.view, ox, oy, a);
        this.drawPins(ox, oy, a);
        this.drawPlayer(ox, oy, a);
        RenderUtil.restoreScissor();

        this.drawControls(a);
        this.drawCoords(a);
        this.drawCard(ox, oy, a);
    }

    /** The map image when W1 provides one; otherwise a soft chunk grid so the map still reads as a surface. */
    private void drawGround(float a) {
        ChunkPos centre = new ChunkPos((int) (this.chunkPos.x() - Math.floor(this.field20651)), (int) (this.chunkPos.z() - Math.floor(this.field20650)));
        int n = 2 * (int) Math.ceil(this.view.zoom());
        this.framesSinceFetch++;
        int revision = W2Services.mapRevision();
        if (!centre.equals(this.tileCentre) || n != this.tileSize || (revision != this.tileRevision && this.framesSinceFetch >= 10)) {
            Chunk fresh = W2Services.mapTile(centre, n);
            if (fresh != null) {
                this.tile = fresh;
                this.tileCentre = centre;
                this.tileSize = n;
            }
            this.tileRevision = revision;
            this.framesSinceFetch = 0;
        }
        float ppc = this.view.pixelsPerBlock() * 16.0F;
        if (this.tile != null && this.tileCentre != null) {
            // MapFrame's placement, with a fractional zoom: the image is tileSize chunks wide around its centre chunk
            double dx = (this.tileCentre.x() - centre.x()) * ppc, dz = (this.tileCentre.z() - centre.z()) * ppc;
            float d = this.tileSize * ppc;
            GL11.glPushMatrix();
            GL11.glTranslatef((float) (this.xA + this.widthA / 2.0F + dx), (float) (this.yA + this.heightA / 2.0F + dz), 0);
            GL11.glRotatef(-90.0F, 0.0F, 0.0F, 1.0F);
            GL11.glTranslated(-(this.field20650 - Math.floor(this.field20650)) * ppc, (this.field20651 - Math.floor(this.field20651)) * ppc, 0.0);
            RenderUtil.method11453(-d / 2, -d / 2, d, d, this.tile.field30546, alpha(UxRender.WHITE, a), 0, 0,
                    this.tile.field30544, this.tile.field30545, true, false);
            GL11.glPopMatrix();
            return;
        }
        UxRender.rect(this.xA, this.yA, this.widthA, this.heightA, alpha(0xFFE8EDF1, a));
        float step = ppc;
        int every = 1;
        while (step * every < 14) {
            every *= 2;
        }
        double cx = this.view.centerX(), cz = this.view.centerZ();
        float spacing = step * every;
        double blocks = 16.0 * every;
        float x0 = (float) (this.xA + this.widthA / 2.0 - ((cx % blocks + blocks) % blocks) * this.view.pixelsPerBlock());
        float y0 = (float) (this.yA + this.heightA / 2.0 - ((cz % blocks + blocks) % blocks) * this.view.pixelsPerBlock());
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

    private void drawPins(float ox, float oy, float a) {
        this.pinHits.clear();
        WaypointStore store = W2Services.waypoints();
        float s = this.pinScale();
        List<Waypoint> pins = new ArrayList<>(store.inDimension(store.currentDimension()));
        pins.removeIf(w -> !w.visible());
        pins.sort((p, q) -> Boolean.compare(p.id().equals(this.selected), q.id().equals(this.selected)));
        boolean labels = this.view.pixelsPerBlock() >= 1.5F;
        PinHit hovered = this.pinAt(this.mouseX, this.mouseY);
        for (Waypoint w : pins) {
            float tx = ox + this.view.screenX(w.pos().getX() + 0.5), ty = oy + this.view.screenY(w.pos().getZ() + 0.5);
            if (tx < this.xA - 60 || tx > this.xA + this.widthA + 60 || ty < this.yA - 20 || ty > this.yA + this.heightA + 80) {
                continue;
            }
            boolean sel = w.id().equals(this.selected);
            boolean hover = hovered != null && hovered.waypoint().id().equals(w.id());
            float h = this.pinHover.computeIfAbsent(w.id(), k -> new Spring(0, Spring.FAST_OMEGA)).target(hover || sel ? 1 : 0).get();
            float ps = s * (1 + 0.18F * h);
            drawPin(tx, ty, ps, w.color() | 0xFF000000, sel, a);
            this.pinHits.add(new PinHit(w, tx - this.xA, ty - this.yA - 22 * ps, 15 * ps + 4));
            if (labels || hover || sel) {
                float lw = UxRender.width(UxRender.LIGHT14, w.name()) + 14;
                float lx = tx - lw / 2, ly = ty + 5;
                UxRender.round(lx, ly, lw, 18, 9, alpha(UxRender.WHITE, 0.9F * a));
                UxRender.textCentered(UxRender.LIGHT14, tx, ly + (18 - UxRender.height(UxRender.LIGHT14)) / 2.0F, w.name(), alpha(UxRender.TEXT, 0.75F * a));
            }
        }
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

    private void drawControls(float a) {
        Map<String, float[]> b = this.buttons();
        float[] in = b.get("in"), out = b.get("out"), rc = b.get("recenter");
        float x = this.xA + in[0], y = this.yA + in[1];
        UxRender.shadow(x, y, BUTTON, BUTTON * 2, 10, 10, 2, 0.12F * a);
        UxRender.round(x, y, BUTTON, BUTTON * 2, 10, alpha(UxRender.WHITE, 0.96F * a));
        float hi = this.hover("in", inRect(in, this.mouseX, this.mouseY)), ho = this.hover("out", inRect(out, this.mouseX, this.mouseY));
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

        float rx = this.xA + rc[0], ry = this.yA + rc[1];
        float hr = this.hover("recenter", inRect(rc, this.mouseX, this.mouseY));
        UxRender.shadow(rx, ry, BUTTON, BUTTON, 10, 10, 2, 0.12F * a);
        UxRender.round(rx, ry, BUTTON, BUTTON, 10, alpha(UxRender.WHITE, 0.96F * a));
        if (hr > 0.01F) {
            UxRender.round(rx + 3, ry + 3, BUTTON - 6, BUTTON - 6, 8, alpha(UxRender.TEXT, 0.05F * hr * a));
        }
        UxIcons.RECENTER.draw(rx + BUTTON / 2, ry + BUTTON / 2, 17, alpha(UxRender.ACCENT, a));
    }

    /** The cursor's block (or the centre's), bottom left, in tabular digits. */
    private void drawCoords(float a) {
        boolean over = this.mouseX >= 0 && this.mouseX < this.widthA && this.mouseY >= 0 && this.mouseY < this.heightA;
        double wx = over ? this.view.worldX(this.mouseX - this.widthA / 2.0F) : this.view.centerX();
        double wz = over ? this.view.worldZ(this.mouseY - this.heightA / 2.0F) : this.view.centerZ();
        String text = "X " + (int) Math.floor(wx) + "   Z " + (int) Math.floor(wz);
        float w = UxRender.tabularWidth(UxRender.LIGHT14, text) + 20;
        float x = this.xA + 16, y = this.yA + this.heightA - 16 - 26;
        UxRender.round(x, y, w, 26, 13, alpha(UxRender.WHITE, 0.9F * a));
        UxRender.tabular(UxRender.LIGHT14, x + 10, y + (26 - UxRender.height(UxRender.LIGHT14)) / 2.0F, text, alpha(UxRender.TEXT, 0.6F * a));
    }

    private String goLabel() {
        return this.card != null && W2Services.isActiveGoal(this.card) ? "Stop" : W2Services.gotoLabel(this.card);
    }

    private float goLabelWidth() {
        return UxRender.width(UxRender.LIGHT14, this.goLabel());
    }

    private void drawCard(float ox, float oy, float a) {
        Waypoint w = this.card;
        if (w == null) {
            return;
        }
        Waypoint live = W2Services.waypoints().all().stream().filter(p -> p.id().equals(w.id())).findFirst().orElse(null);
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
        this.cardRect = new float[]{cx - this.xA, cy - this.yA, CARD_W, CARD_H};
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

        Map<String, float[]> b = this.buttons();
        float[] go = b.get("go"), more = b.get("more");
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
}
