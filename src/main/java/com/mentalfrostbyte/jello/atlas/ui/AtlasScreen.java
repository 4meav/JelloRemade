package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Jello Atlas: the full-screen map. The boards it draws are its {@link View}s. */
public final class AtlasScreen extends Screen {
    /** The boards. */
    public enum Board {
        HOME, RELIEF, LAYERS, TIMELINE, ROUTE, PARTY, POSTER, STORAGE, SEED
    }

    /** A menu item of a popup. */
    record Item(String icon, String label, @Nullable String chip, boolean highlight, Runnable action) {
        Item(String icon, String label, Runnable action) {
            this(icon, label, null, false, action);
        }
    }

    private record Menu(float x, float y, List<Item> items) {
    }

    final Atlas atlas = Atlas.get();
    final Hits hits = new Hits();
    /** The UI 6 widget kit's state: its own input, springs and focus. */
    final Ui6Context kit = new Ui6Context();
    final Widgets widgets = new Widgets(this.hits, this.kit);
    final MapCamera camera = new MapCamera();
    final Ui6Anim anim = new Ui6Anim();
    /** The goto strip's height at the bottom of the side column. */
    private static final float GOTO_STRIP = 116;
    /** What the goto strip shows: the latest goto, kept while the strip slides away. */
    private PathStatus stripStatus = PathStatus.IDLE;
    final MapPane map = new MapPane(this);
    private final @Nullable Screen previous;

    private final HomeView home = new HomeView(this);
    private final NetherView nether = new NetherView(this);
    private final LayersView layers = new LayersView(this);
    private final ReliefView relief = new ReliefView(this);
    private final TimelineView timeline = new TimelineView(this);
    private final RouteView route = new RouteView(this);
    private final PartyView party = new PartyView(this);
    private final PosterView poster = new PosterView(this);

    private Board board = Board.HOME;
    private Board flatBoard = Board.HOME;
    ResourceKey<Level> dim = Level.OVERWORLD;
    /** The slice height shown, or null for the surface. */
    @Nullable Integer sliceY;
    @Nullable UUID selected;
    @Nullable MapTextures textures;
    private @Nullable TerrainStore texturesStore;

    private boolean textInput;
    private @Nullable Menu menu;
    private @Nullable UUID renaming;
    private final TextInput nameInput = new TextInput("atlas-rename", () -> JelloText.t("atlas.screen.nameHint", "Name"), 32, null);
    private @Nullable String toast;
    private long toastAt;
    private long openedAt = System.currentTimeMillis();

    public AtlasScreen(@Nullable Screen previous) {
        super(Component.literal("Jello Atlas"));
        this.previous = previous;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            this.dim = mc.level.dimension();
            this.camera.jump(mc.player.getX(), mc.player.getZ());
        }
    }

    // ------------------------------------------------------------------------------------------------ state

    public Board board() {
        return this.board;
    }

    public void show(Board next) {
        if (next != Board.RELIEF && next != Board.POSTER) {
            this.flatBoard = next;
        }
        if (next != this.board) {
            this.board = next;
            this.menu = null;
            this.kit.input.clearFocus();
            if (next != Board.LAYERS) {
                this.sliceY = null;
            }
            this.view().opened();
        }
    }

    /** B5-AI: Jello AI's Farm panel on this farm's box; {@code back} opens Farm setup again when Esc leaves it. */
    public void showFarm(com.mentalfrostbyte.jello.ai.api.JobSpec.Farm farm,
                         java.util.function.Consumer<com.mentalfrostbyte.jello.ai.api.JobSpec.Farm> back) {
        AiAtlas.open(this, new AiFarmView(this, farm, back));
    }

    /** Jello AI's Area panel on a box for the Area screen; {@code back} hears the corners, the ones given after Esc. */
    public void showArea(@Nullable BlockPos corner1, @Nullable BlockPos corner2,
                         java.util.function.BiConsumer<@Nullable BlockPos, @Nullable BlockPos> back) {
        BlockPos here = this.minecraft.player == null ? BlockPos.ZERO : this.minecraft.player.blockPosition();
        AiAtlas.open(this, new AiAreaView(this, here, corner1, corner2, back));
    }

    /** Back from 3D (or the poster) to the flat board it came from. */
    void flat() {
        this.show(this.flatBoard);
    }

    public void showDimension(ResourceKey<Level> dimension) {
        if (this.dim.equals(dimension)) {
            return;
        }
        BlockPos here = DimensionMath.convert(BlockPos.containing(this.camera.x, 64, this.camera.z), this.dim, dimension)
                .orElse(BlockPos.ZERO);
        this.dim = dimension;
        this.selected = null;
        if (dimension.equals(this.playerDim()) && this.minecraft.player != null) {
            this.camera.jump(this.minecraft.player.getX(), this.minecraft.player.getZ());
        } else {
            this.camera.jump(here.getX(), here.getZ());
        }
    }

    private View view() {
        View ai = AiAtlas.view(this); // B5-AI: Jello AI's Go to and Area panels
        if (ai != null) {
            return ai;
        }
        return switch (this.board) {
            case HOME -> this.dim.equals(Level.NETHER) ? this.nether : this.home;
            case LAYERS -> this.layers;
            case RELIEF -> this.relief;
            case TIMELINE -> this.timeline;
            case ROUTE -> this.route;
            case PARTY -> this.party;
            case POSTER -> this.poster;
            case STORAGE -> StorageView.of(this);
            case SEED -> SeedView.of(this);
        };
    }

    HomeView home() {
        return this.home;
    }

    ReliefView relief() {
        return this.relief;
    }

    TimelineView timeline() {
        return this.timeline;
    }

    /** True while tiles, the relief or the poster are still being drawn (the screenshot scenarios wait on it). */
    boolean busy() {
        if (this.textures != null && this.textures.busy() || this.map.seed.busy()) {
            return true;
        }
        return switch (this.board) {
            case RELIEF -> this.relief.busy();
            case POSTER -> this.poster.busy();
            default -> false;
        };
    }

    PosterView poster() {
        return this.poster;
    }

    PartyView party() {
        return this.party;
    }

    ResourceKey<Level> playerDim() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? Level.OVERWORLD : mc.level.dimension();
    }

    String dimensionId() {
        return RouteSession.dimensionId(this.dim);
    }

    @Nullable TerrainStore store() {
        return this.atlas.store();
    }

    String worldLabel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldData().getLevelName();
        }
        if (mc.getCurrentServer() != null) {
            String name = mc.getCurrentServer().name;
            return name == null || name.isBlank() || name.equals("Minecraft Server") ? mc.getCurrentServer().ip : name;
        }
        return JelloText.t("atlas.screen.world", "World");
    }

    /** Horizontal distance from the player to a waypoint, converted between the Overworld and the Nether. */
    @Nullable Double distanceTo(BlockPos pos, ResourceKey<Level> dimension) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        BlockPos in = DimensionMath.convert(pos, dimension, this.playerDim()).orElse(null);
        return in == null ? null : Math.hypot(in.getX() + 0.5 - mc.player.getX(), in.getZ() + 0.5 - mc.player.getZ());
    }

    static String meters(double distance) {
        return distance >= 1000 ? JelloNumbers.decimal(distance / 1000, 1) + " km" : Math.round(distance) + " m";
    }

    static String clock(double seconds) {
        long s = Math.round(seconds);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    /** A whole number with a real minus sign, as the boards write coordinates. */
    static String number(int value) {
        return value < 0 ? "−" + -value : Integer.toString(value);
    }

    List<Waypoint> waypoints(ResourceKey<Level> dimension) {
        List<Waypoint> out = new ArrayList<>();
        for (Waypoint waypoint : WaypointStore.current().all()) {
            if (waypoint.dim().equals(dimension)) {
                out.add(waypoint);
            }
        }
        return out;
    }

    @Nullable Waypoint selectedWaypoint() {
        if (this.selected == null) {
            return null;
        }
        for (Waypoint waypoint : WaypointStore.current().all()) {
            if (waypoint.id().equals(this.selected)) {
                return waypoint;
            }
        }
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed != null) {
            for (AtlasPartyFeed.Folder folder : feed.folders()) {
                for (AtlasPartyFeed.Shared shared : folder.waypoints()) {
                    if (shared.waypoint().id().equals(this.selected)) {
                        return shared.waypoint();
                    }
                }
            }
        }
        return null;
    }

    /** Shows a place selected and centred (the Spotlight's "Show on Atlas"). */
    public void showPlace(Waypoint waypoint) {
        this.select(waypoint, true);
    }

    /** Centres the map on a column of a dimension. */
    public void showAt(ResourceKey<Level> dimension, double x, double z) {
        this.showDimension(dimension);
        this.camera.center(x, z);
    }

    /** A way a job went, drawn on the map of its dimension; null for none. */
    private @Nullable ResourceKey<Level> wayDim;
    private java.util.List<BlockPos> way = java.util.List.of();

    /** Shows the way a job went, all of it on the map (Jello AI's report). */
    public void showWay(ResourceKey<Level> dimension, java.util.List<BlockPos> path) {
        this.wayDim = dimension;
        this.way = java.util.List.copyOf(path);
        net.minecraft.world.level.levelgen.structure.BoundingBox box = net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(path).orElseThrow();
        this.showDimension(dimension);
        this.camera.jump(box.getCenter().getX(), box.getCenter().getZ());
        this.camera.jumpZoom(Math.min(4, Math.min(1000.0 / box.getXSpan(), 640.0 / box.getZSpan())));
    }

    java.util.List<BlockPos> way() {
        return this.dim.equals(this.wayDim) ? this.way : java.util.List.of();
    }

    void select(Waypoint waypoint, boolean center) {
        this.showDimension(waypoint.dim());
        this.selected = waypoint.id();
        if (center) {
            this.camera.center(waypoint.pos().getX() + 0.5, waypoint.pos().getZ() + 0.5);
        }
    }

    // ------------------------------------------------------------------------------------------------ actions

    void toast(String text) {
        this.toast = text;
        this.toastAt = System.currentTimeMillis();
    }

    void goTo(Waypoint waypoint) {
        String failure = W2Services.gotoOrStop(waypoint);
        if (failure != null) {
            this.toast(failure);
        } else {
            this.toast(W2Services.hasBaritone() ? JelloText.t("atlas.screen.goingTo", "Going to {0}", waypoint.name())
                    : JelloText.t("atlas.screen.guidingTo", "Guiding to {0}", waypoint.name()));
        }
    }

    /** A route from where the player stands to {@code target}, on the route board. */
    void routeTo(RouteSession.Stop target) {
        TerrainStore store = this.store();
        Minecraft mc = Minecraft.getInstance();
        if (store == null || mc.player == null) {
            return;
        }
        BlockPos pos = mc.player.blockPosition();
        String name = JelloText.t("atlas.screen.here", "Here");
        for (Waypoint waypoint : this.waypoints(this.playerDim())) {
            if (Math.hypot(waypoint.pos().getX() - pos.getX(), waypoint.pos().getZ() - pos.getZ()) < 12) {
                name = waypoint.name();
                pos = waypoint.pos();
                break;
            }
        }
        this.atlas.route().start(store, new RouteSession.Stop(name, this.playerDim(), pos, Style.accent()), target);
        this.show(Board.ROUTE);
    }

    void addStop(RouteSession.Stop stop) {
        TerrainStore store = this.store();
        if (store == null) {
            return;
        }
        if (this.atlas.route().isEmpty()) {
            this.routeTo(stop);
        } else {
            this.atlas.route().add(store, stop);
            this.show(Board.ROUTE);
        }
    }

    Waypoint addWaypoint(BlockPos pos, ResourceKey<Level> dimension) {
        int[] colors = {Style.accent(), Style.warning(), Style.success(), Style.pink(), Style.teal(), Style.yellow(), Style.portal()};
        int count = WaypointStore.current().all().size();
        Waypoint waypoint = Waypoint.create(JelloText.t("atlas.screen.waypointN", "Waypoint {0}", count + 1), pos, dimension, colors[count % colors.length],
                WaypointIcons.PIN, Waypoint.Type.MANUAL);
        WaypointStore.current().add(waypoint);
        this.select(waypoint, false);
        this.rename(waypoint);
        return waypoint;
    }

    /** The block the map shows at a column: its surface, or the player's height where unexplored. */
    int surfaceY(int x, int z, ResourceKey<Level> dimension) {
        TerrainStore store = this.store();
        if (store != null) {
            var chunk = store.peek(RouteSession.dimensionId(dimension), x >> 4, z >> 4);
            if (chunk != null) {
                return chunk.height[(x & 15) + (z & 15) * 16] + 1;
            }
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? 64 : mc.player.getBlockY();
    }

    void copyCoords(BlockPos pos) {
        this.minecraft.keyboardHandler.setClipboard(pos.getX() + " " + pos.getY() + " " + pos.getZ());
        this.toast(JelloText.t("atlas.screen.coordsCopied", "Coordinates copied"));
    }

    void ping(BlockPos pos, ResourceKey<Level> dimension) {
        this.party.ping(pos, dimension);
    }

    void share(Waypoint waypoint) {
        AtlasPartyFeed feed = AtlasParty.current();
        if (feed == null || !feed.connected()) {
            this.toast(JelloText.t("atlas.screen.joinToShare", "Join a party to share waypoints"));
        } else {
            feed.share(waypoint);
            this.toast(JelloText.t("atlas.screen.shared", "Shared {0} with your party", waypoint.name()));
        }
    }

    void rename(Waypoint waypoint) {
        this.menu = null;
        this.renaming = waypoint.id();
        this.nameInput.set(waypoint.name());
        this.nameInput.model.selectAll();
        this.focus(this.nameInput);
    }

    private void finishRename(boolean keep) {
        UUID id = this.renaming;
        this.renaming = null;
        this.focus(null);
        String name = this.nameInput.text().strip();
        if (!keep || id == null || name.isEmpty()) {
            return;
        }
        WaypointStore.current().all().stream().filter(w -> w.id().equals(id)).findFirst()
                .ifPresent(w -> WaypointStore.current().update(w.withName(name)));
    }

    void openMenu(float x, float y, List<Item> items) {
        this.menu = new Menu(x, y, items);
    }

    void closeMenu() {
        this.menu = null;
    }

    boolean menuOpen() {
        return this.menu != null;
    }

    /** The "…" menu of a waypoint. */
    void waypointMenu(float x, float y, Waypoint waypoint) {
        List<Item> items = new ArrayList<>();
        items.add(new Item("route", JelloText.t("atlas.menu.routeHere", "Route here"), () -> this.routeTo(RouteSession.Stop.of(waypoint))));
        items.add(new Item("plus", JelloText.t("atlas.menu.addToRoute", "Add to route"), () -> this.addStop(RouteSession.Stop.of(waypoint))));
        items.add(new Item("pin", JelloText.t("atlas.menu.rename", "Rename"), () -> this.rename(waypoint)));
        items.add(new Item("eye", waypoint.visible() ? JelloText.t("atlas.menu.hideInWorld", "Hide in the world")
                        : JelloText.t("atlas.menu.showInWorld", "Show in the world"),
                () -> WaypointStore.current().update(waypoint.withVisible(!waypoint.visible()))));
        items.add(new Item("users", JelloText.t("atlas.menu.shareWithParty", "Share with party"), () -> this.share(waypoint)));
        items.add(new Item("copy", JelloText.t("atlas.menu.copyCoords", "Copy coordinates"), () -> this.copyCoords(waypoint.pos())));
        items.add(new Item("close", JelloText.t("atlas.menu.delete", "Delete"), () -> {
            WaypointStore.current().remove(waypoint.id());
            this.selected = null;
            this.toast(JelloText.t("atlas.screen.deleted", "Deleted {0}", waypoint.name()));
        }));
        this.openMenu(x, y, items);
    }

    // ------------------------------------------------------------------------------------------------ focus

    void focus(@Nullable TextInput input) {
        if (input == null) {
            this.kit.input.clearFocus();
        } else {
            this.kit.input.focus(input.id());
        }
    }

    boolean isFocused(TextInput input) {
        return input.id().equals(this.kit.input.focus());
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        TerrainStore store = this.store();
        if (store != this.texturesStore) {
            if (this.textures != null) {
                this.textures.close();
            }
            this.textures = store == null ? null : new MapTextures(store);
            this.texturesStore = store;
        }
        if (this.textures != null) {
            this.textures.beginFrame();
        }
        this.camera.update();
        this.kit.begin(graphics, Paint.factor(), Paint.mouseX(), Paint.mouseY());
        try (Paint p = new Paint(graphics)) {
            this.hits.beginFrame(Paint.mouseX(), Paint.mouseY());
            this.draw(p);
            this.hits.endFrame();
        }
        this.kit.end();
        this.syncTextInput(this.kit.input.isCapturingText());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
    }

    private void draw(Paint p) {
        float open = this.anim.value(this, 0, 1, Spring.GENTLE);
        if (System.currentTimeMillis() - this.openedAt > 1500) {
            open = 1;
        }
        backdrop(p, 0, 0, p.width, p.height);
        View view = this.view();

        float cardX = 60;
        float cardY = 100;
        float cardW = p.width - 120;
        float cardH = p.height - 152;
        float side = view.sideWidth();

        p.push();
        p.alpha(Math.min(1, open * 1.4F));
        p.mid("Jello Atlas", cardX, 49, 38, Style.onAccent(), Paint.Weight.BOLD);
        float titleW = p.textWidth("Jello Atlas", 38, Paint.Weight.BOLD);
        p.mid(this.worldLabel() + " · " + view.subtitle(), cardX + titleW + 16, 55, 16, Style.onDark(0.88F), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.screen.escToClose", "Esc to close"), cardX + cardW, 58, 14, Style.onDark(0.78F), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
        this.hits.add("esc", cardX + cardW - 90, 46, 90, 24).click(this::onClose);
        p.pop();

        p.push();
        p.alpha(Math.min(1, open * 1.4F));
        p.scaleAbout(0.965F + 0.035F * open, p.width / 2, p.height / 2);
        p.shadow(cardX, cardY, cardW, cardH, 14, Style.Elevation.WINDOW);
        p.round(cardX, cardY, cardW, cardH, 14, Style.panel());

        float paneX = cardX + side;
        float paneW = cardW - side;
        p.push();
        p.clip(paneX, cardY, paneW, cardH);
        p.rect(paneX, cardY, paneW, cardH, Style.voidColor());
        view.pane(p, paneX, cardY, paneW, cardH);
        p.pop();
        this.roundCorners(p, cardX + cardW, cardY, cardH, Style.corner(cardW, cardH, 14));

        float strip = AiAtlas.owns(this) ? AiAtlas.strip(this, p, cardX, cardY + cardH, side) : this.gotoStrip(p, cardX, cardY + cardH, side);
        if (strip > 0) {
            // the side column gives the strip its room, as the old waypoint list did
            p.push();
            p.clip(cardX, cardY, side, cardH - strip);
            view.side(p, cardX, cardY, side, cardH - strip);
            p.pop();
        } else {
            view.side(p, cardX, cardY, side, cardH);
        }
        p.rect(paneX - 1, cardY, 1, cardH, Style.divider());

        this.drawRename(p);
        AtlasPings.card(this, p); // the open Orbit ping's card (b5-orbit)
        this.drawMenu(p);
        this.drawToast(p, cardX + cardW / 2, cardY + cardH - 22);
        p.pop();
    }

    /**
     * The goto strip from Jello Maps, at the bottom of the side column: while a goto runs (a waypoint's Go, Go here, a
     * command, a route leg) it slides up with the state, the goal, Hub and Stop, a progress bar and the time and distance
     * left, and slides back down when it ends. Returns the height it takes from the side column now.
     */
    private float gotoStrip(Paint p, float x, float bottom, float w) {
        PathStatus now = W2Services.pathing().status();
        if (now.state() != PathStatus.State.IDLE) {
            this.stripStatus = now; // the last state stays on the strip while it slides away
        }
        boolean active = now.isActive();
        float shown = this.anim.appear("goto-strip", 0, active, Spring.SNAPPY);
        if (shown <= 0.001F) {
            return 0;
        }
        PathStatus status = this.stripStatus;
        float top = bottom - GOTO_STRIP * shown;
        int color = stateColor(status.state());
        p.push();
        p.clip(x, top, w, bottom - top);
        p.rect(x, top, w, 1, Style.divider());
        float y = top + 16;
        String label = JelloDraw.stateLabel(status.state());
        float chip = p.textWidth(label, 11.5F, Paint.Weight.MEDIUM) + 30;
        p.round(x + 20, y, chip, 22, 11, Ui6Color.withAlpha(color, 0.14F));
        p.circle(x + 30.5F, y + 11, 3.5F, color);
        p.mid(label, x + 38, y + 11, 11.5F, Style.ink2(), Paint.Weight.MEDIUM);
        if (active) {
            float stopX = x + w - 20 - 71;
            this.widgets.button(p, "strip-stop", stopX, y - 3, 71, 28, "stop", JelloText.t("atlas.screen.stop", "Stop"), Ui6Widgets.ButtonKind.DANGER, () -> {
                if (this.atlas.route().isGoing()) {
                    this.atlas.route().stop();
                } else {
                    W2Services.stopPathing();
                }
            });
            if (W2Services.hasBaritone()) {
                this.widgets.button(p, "strip-hub", stopX - 8 - 60, y - 3, 60, 28, null, JelloText.t("atlas.screen.hub", "Hub »"), Ui6Widgets.ButtonKind.TONAL,
                        AiScreens::openHub); // B5-AI: the Jello AI hub
            }
        }
        String goal = status.goal() == null ? "" : status.goal();
        p.mid(p.fit(goal, 15, Paint.Weight.LIGHT, w - 40), x + 20, y + 44, 15, Style.ink(), Paint.Weight.LIGHT);
        float progress = this.widgets.ease("goto-strip", "progress", Math.max(0, status.progress()));
        p.round(x + 20, y + 60, w - 40, 6, 3, Style.wash(0.08F));
        if (status.progress() >= 0 && progress > 0.001F) {
            p.round(x + 20, y + 60, Math.max(6, (w - 40) * Math.min(1, progress)), 6, 3, color);
        }
        p.mid(JelloDraw.join(W2Services.formatEta(status.etaTicks()), W2Services.formatDistance(status.distance())), x + 20, y + 83,
                12, Style.ink3(), Paint.Weight.LIGHT);
        p.pop();
        return GOTO_STRIP * shown;
    }

    private static int stateColor(PathStatus.State state) {
        return switch (state) {
            case PLANNING, PATHING, PORTAL_TRANSIT, GUIDING -> Style.accent();
            case PAUSED -> Style.warning();
            case ARRIVED -> Style.success();
            case FAILED -> Style.danger();
            case IDLE, CANCELLED -> Style.ink3();
        };
    }

    /** The blurred world with the style's dark tint behind everything. */
    private static void backdrop(Paint p, float x, float y, float w, float h) {
        p.glass(x, y, w, h, 0, Style.backdrop());
    }

    /** Rounds the pane's right corners by painting the backdrop back outside the radius, one pixel row at a time. */
    private void roundCorners(Paint p, float right, float top, float height, float r) {
        float step = 1 / p.pixels();
        for (float row = 0; row < r; row += step) {
            float dy = r - row - step / 2;
            float inset = r - (float) Math.sqrt(Math.max(0, r * r - dy * dy));
            if (inset < step / 2) {
                continue;
            }
            for (float y : new float[] {top + row, top + height - row - step}) {
                p.push();
                p.clip(right - inset, y, inset + 1, step);
                backdrop(p, -10, -10, p.width + 20, p.height + 20);
                p.pop();
            }
        }
    }

    private void drawRename(Paint p) {
        if (this.renaming == null) {
            return;
        }
        float w = 300;
        float x = (p.width - w) / 2;
        float y = p.height / 2 - 70;
        this.hits.block("rename-scrim", 0, 0, p.width, p.height);
        p.rect(0, 0, p.width, p.height, com.mentalfrostbyte.jello.ui6.Ui6Tokens.color("scrim"));
        // the kit's widgets under the card must not react: cover them, then the card's own go on top
        boolean outside = this.kit.input.block("rename-scrim", 0, 0, p.width, p.height).clicked();
        this.kit.input.block("rename-card", x, y, w, 136);
        this.hits.block("rename-card", x, y, w, 136);
        p.shadow(x, y, w, 136, 16, Style.Elevation.WINDOW);
        p.round(x, y, w, 136, 16, Style.card(0.98F));
        p.mid(JelloText.t("atlas.screen.waypointName", "Waypoint name"), x + 20, y + 26, 18, Style.ink(), Paint.Weight.LIGHT);
        this.nameInput.draw(p, this.kit, x + 20, y + 48, w - 40, 34);
        if (outside || this.nameInput.submitted()) {
            this.finishRename(true);
        }
        this.widgets.button(p, "rename-ok", x + w - 100, y + 94, 80, 30, null, JelloText.t("atlas.screen.save", "Save"), Ui6Widgets.ButtonKind.PRIMARY,
                () -> this.finishRename(true));
        this.widgets.button(p, "rename-cancel", x + w - 188, y + 94, 80, 30, null, JelloText.t("atlas.screen.cancel", "Cancel"), Ui6Widgets.ButtonKind.TONAL,
                () -> this.finishRename(false));
    }

    private void drawMenu(Paint p) {
        Menu current = this.menu;
        if (current == null) {
            return;
        }
        float w = 216;
        float h = current.items().size() * 32 + 12;
        float x = Math.min(current.x(), p.width - w - 8);
        float y = Math.min(current.y(), p.height - h - 8);
        float t = this.anim.value(current, 0, 1, Spring.SNAPPY);
        this.hits.block("menu-scrim", 0, 0, p.width, p.height).click(() -> this.menu = null)
                .rightClick((a, b) -> this.menu = null);
        p.push();
        p.alpha(t);
        p.scaleAbout(0.94F + 0.06F * t, x, y);
        this.hits.block("menu-card", x, y, w, h);
        p.shadow(x, y, w, h, 12, Style.Elevation.POPOVER);
        p.round(x, y, w, h, 12, Style.card(0.97F));
        float row = y + 6;
        for (Item item : current.items()) {
            String id = "menu:" + item.label();
            boolean hover = this.hits.hover(id);
            if (hover || item.highlight()) {
                p.round(x + 6, row, w - 12, 32, 8, item.highlight() ? Style.accent(0.14F) : Style.wash(0.07F));
            }
            int color = item.highlight() ? Style.accentText() : JelloText.t("atlas.menu.delete", "Delete").equals(item.label()) ? Style.danger() : Style.ink();
            p.icon(item.icon(), x + 16, row + 8, 15, color);
            p.mid(item.label(), x + 40, row + 16, 13, color, item.highlight() ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT);
            if (item.chip() != null) {
                float cw = p.textWidth(item.chip(), 10, Paint.Weight.MEDIUM) + 14;
                p.round(x + w - 14 - cw, row + 8, cw, 16, 8, Style.accent(0.14F));
                p.mid(item.chip(), x + w - 14 - cw / 2, row + 16, 10, Style.accentText(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
            }
            this.hits.add(id, x + 6, row, w - 12, 32).click(() -> {
                this.menu = null;
                item.action().run();
            });
            row += 32;
        }
        p.pop();
    }

    private void drawToast(Paint p, float cx, float cy) {
        if (this.toast == null) {
            return;
        }
        long age = System.currentTimeMillis() - this.toastAt;
        if (age > 2600) {
            this.toast = null;
            return;
        }
        float in = Math.min(1, age / 160.0F) * Math.min(1, (2600 - age) / 250.0F);
        float w = p.textWidth(this.toast, 13, Paint.Weight.MEDIUM) + 28;
        p.push();
        p.alpha(in);
        p.translate(0, (1 - in) * 6);
        p.shadow(cx - w / 2, cy - 16, w, 32, 16, Style.Elevation.CARD);
        p.round(cx - w / 2, cy - 16, w, 32, 16, Style.darkFill(0.95F));
        p.mid(this.toast, cx, cy, 13, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
        p.pop();
    }

    // ------------------------------------------------------------------------------------------------ input

    /** SDL only delivers typed characters while text input is on. */
    private void syncTextInput(boolean wanted) {
        if (wanted && !this.textInput) {
            this.minecraft.textInputManager().startTextInput(this);
        } else if (!wanted && this.textInput) {
            this.minecraft.textInputManager().stopTextInput(this);
        }
        this.textInput = wanted;
    }

    // The kit's widgets get the pointer first; what is not on one of them is for the map and the boards' own controls.
    // An open menu lies over everything, so the kit hears nothing then.

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        boolean taken = this.menu == null && (right ? this.kit.input.rightDown() : this.kit.input.mouseDown(doubleClick));
        if (!taken) {
            this.hits.press(Paint.mouseX(), Paint.mouseY(), right);
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        this.hits.drag(Paint.mouseX(), Paint.mouseY());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            this.kit.input.rightUp();
        } else {
            this.kit.input.mouseUp();
        }
        this.hits.release(Paint.mouseX(), Paint.mouseY());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return this.hits.scroll(Paint.mouseX(), Paint.mouseY(), scrollY);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return this.kit.input.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (this.renaming != null) {
                this.finishRename(false);
            } else if (this.menu != null) {
                this.menu = null;
            } else if (this.kit.input.isCapturingText()) {
                this.kit.input.clearFocus();
            } else if (!this.view().key(key)) { // B5-AI: Esc leaves a Jello AI panel first
                this.onClose();
            }
            return true;
        }
        // a field being typed in takes every key; a focused switch or button only Enter, Space and the arrows
        boolean typing = this.kit.input.isCapturingText();
        if (this.kit.input.keyPressed(event) || typing) {
            return true;
        }
        if (this.view().key(key)) {
            return true;
        }
        if (key == InputConstants.KEY_SLASH) {
            this.show(Board.HOME);
            this.home.focusSearch();
        } else if (key == InputConstants.KEY_L) {
            this.show(this.board == Board.LAYERS ? Board.HOME : Board.LAYERS);
        } else if (key == InputConstants.KEY_T) {
            this.show(this.board == Board.TIMELINE ? Board.HOME : Board.TIMELINE);
        } else if (key == InputConstants.KEY_P) {
            this.show(this.board == Board.POSTER ? Board.HOME : Board.POSTER);
        } else if (key == InputConstants.KEY_R) {
            this.show(this.board == Board.ROUTE ? Board.HOME : Board.ROUTE);
        } else if (key == InputConstants.KEY_G) {
            this.show(this.board == Board.PARTY ? Board.HOME : Board.PARTY);
        } else if (key == InputConstants.KEY_3) {
            if (this.board == Board.RELIEF) {
                this.flat();
            } else {
                this.show(Board.RELIEF);
            }
        } else if (key == InputConstants.KEY_C) {
            this.centreOnPlayer();
        } else if (key == InputConstants.KEY_EQUALS) {
            this.camera.zoomAt(1.4, 0, 0);
        } else if (key == InputConstants.KEY_MINUS) {
            this.camera.zoomAt(1 / 1.4, 0, 0);
        } else if (isMapKey(event)) {
            this.onClose();
        } else {
            return super.keyPressed(event);
        }
        return true;
    }

    void centreOnPlayer() {
        if (this.minecraft.player != null) {
            this.showDimension(this.playerDim());
            this.camera.center(this.minecraft.player.getX(), this.minecraft.player.getZ());
        }
    }

    /** The key that opens the map closes it too. */
    private static boolean isMapKey(KeyEvent event) {
        var modules = com.mentalfrostbyte.Client.getInstance().moduleManager;
        if (modules == null) {
            return false;
        }
        String bound = modules.getKeyManager().getKeybindFor(com.mentalfrostbyte.jello.gui.impl.jello.KeyManager.MAPS_SCREEN);
        return InputConstants.getKey(event).getName().equals(bound);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.previous);
    }

    @Override
    public void removed() {
        this.syncTextInput(false);
        this.atlas.saveSettings();
        if (this.textures != null) {
            this.textures.close();
            this.textures = null;
            this.texturesStore = null;
        }
        this.map.seed.release();
        this.relief.release();
        this.timeline.release();
        this.poster.release();
    }
}
