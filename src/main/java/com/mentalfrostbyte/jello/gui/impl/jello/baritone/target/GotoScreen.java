package com.mentalfrostbyte.jello.gui.impl.jello.baritone.target;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.FilterChips;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.NavList;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.PickList;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.WaypointIconItems;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Goto: pick a target (coordinates, waypoint, player, block, direction), pick how precisely to arrive, press
 * one big button. On success it opens the Hub so the user sees progress; on failure the reason shows next to
 * the button. Without Baritone the button reads "Guide" and Block is disabled (only Baritone can search blocks).
 */
public class GotoScreen extends JelloCardScreen {
    public static final int WIDTH = 720;
    public static final int HEIGHT = 470;
    public static final int SIDEBAR = 200;
    public static final int COORDINATES = 0;
    public static final int WAYPOINT = 1;
    public static final int PLAYER = 2;
    public static final int BLOCK = 3;
    public static final int DIRECTION = 4;
    private static final List<ResourceKey<Level>> DIMENSIONS = List.of(Level.OVERWORLD, Level.NETHER, Level.END);
    private static final GotoOptions.Precision[] PRECISIONS = {GotoOptions.Precision.EXACT, GotoOptions.Precision.NEAR, GotoOptions.Precision.XZ_ONLY};

    private final NavList tabs;
    private final Tab[] panels = new Tab[5];
    private final FilterChips precision;
    private final Checkbox walkOnly;
    private final Checkbox elytra;
    private final ActionButton goButton;
    private @Nullable String error;

    public GotoScreen() {
        this(COORDINATES);
    }

    public GotoScreen(int tab) {
        super("BaritoneGoto", W2Services.gotoLabel(), WIDTH, HEIGHT, SIDEBAR);
        boolean baritone = W2Services.hasBaritone();
        this.card.sidebarLabel = "Target";
        this.card.subtitle = baritone ? W2Services.pathing().backendName() : "Guide mode: an arrow points the way";
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();
        int contentW = w - SIDEBAR;
        int tabH = h - 150;

        this.panels[COORDINATES] = new CoordinatesTab(this.card, contentW, tabH);
        this.panels[WAYPOINT] = new WaypointTab(this.card, contentW, tabH);
        this.panels[PLAYER] = new PlayerTab(this.card, contentW, tabH);
        this.panels[BLOCK] = new BlockTab(this.card, contentW, tabH);
        this.panels[DIRECTION] = new DirectionTab(this.card, contentW, tabH);
        for (Tab panel : this.panels) {
            this.card.addToList(panel);
        }

        int initial = baritone || tab != BLOCK ? tab : COORDINATES;
        this.card.addToList(this.tabs = new NavList(this.card, "tabs", 0, 70, SIDEBAR,
                Arrays.asList("Coordinates", "Waypoint", "Player", "Block", "Direction"), initial, this::showTab));
        this.tabs.setEnabled(BLOCK, baritone);
        this.showTab(initial);

        String back = "« Hub";
        add(this.card, new TextButton(this.card, "back", 30, h - 44, ResourceRegistry.JelloLightFont18.getWidth(back), 24,
                ColorHelper.field27961, back, ResourceRegistry.JelloLightFont18))
                .onClick((screen, button) -> this.navigate(new BaritoneHubScreen()));

        // Options strip, shared by every tab; the labels draw under the chips and checkboxes.
        int optionsY = h - 128;
        this.card.addToList(new OptionsView(this.card, SIDEBAR, h - 150, contentW, 150));
        this.card.addToList(this.precision = FilterChips.small(this.card, "precision", SIDEBAR + 110, optionsY,
                Arrays.asList("Exact", "Near", "XZ only"), 1, index -> {
                }));
        this.card.addToList(this.walkOnly = new Checkbox(this.card, "walkOnly", SIDEBAR + 30, optionsY + 36, 24, 24));
        this.card.addToList(this.elytra = new Checkbox(this.card, "elytra", SIDEBAR + 170, optionsY + 36, 24, 24));
        this.walkOnly.setSelfVisible(baritone);
        this.elytra.setSelfVisible(baritone);

        this.card.addToList(this.goButton = new ActionButton(this.card, "go", w - 30 - 170, h - 74, 170, 44, ActionButton.BLUE, W2Services.gotoLabel()));
        this.goButton.onClick((screen, button) -> this.go());
    }

    private void showTab(int index) {
        for (int i = 0; i < this.panels.length; i++) {
            this.panels[i].setSelfVisible(i == index);
        }
        this.error = null;
    }

    private Tab current() {
        return this.panels[this.tabs.selected()];
    }

    private GotoOptions options(String label, boolean yKnown) {
        GotoOptions.Precision chosen = PRECISIONS[this.precision.selected()];
        if (!yKnown) {
            chosen = GotoOptions.Precision.XZ_ONLY;
        }
        return new GotoOptions(chosen, 2, this.walkOnly.method13703(), this.elytra.method13703(), label);
    }

    private void go() {
        if (!W2Services.inWorld()) {
            this.error = "Join a world first";
            return;
        }

        Tab tab = this.current();
        String problem = tab.problem();
        if (problem != null) {
            this.error = problem;
            return;
        }

        GotoHandle handle = tab.go();
        if (handle.accepted()) {
            this.navigate(new BaritoneHubScreen());
        } else {
            this.error = handle.failureReason() != null ? handle.failureReason() : "Couldn't start";
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.goButton.setEnabled(this.current().problem() == null);
    }

    /** Bottom strip of the content column: rule, "Arrive" and checkbox labels, and the hint or error line. */
    private class OptionsView extends Element {
        OptionsView(CustomGuiScreen parent, int x, int y, int width, int height) {
            super(parent, "optionsView", x, y, width, height, false);
        }

        @Override
        public void draw(float partialTicks) {
            int x = this.xA;
            int y = this.yA + 22;
            JelloDraw.rule(x + 30, this.yA + 4, this.widthA - 60, partialTicks);
            JelloDraw.note(x + 30, y + 4, "Arrive", partialTicks);
            if (W2Services.hasBaritone()) {
                RenderUtil.drawString(ResourceRegistry.JelloLightFont18, x + 62, y + 39, "Walk only", RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks));
                RenderUtil.drawString(ResourceRegistry.JelloLightFont18, x + 202, y + 39, "Use elytra", RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks));
            }

            Tab tab = GotoScreen.this.current();
            String error = GotoScreen.this.error;
            String line = error != null ? error : tab.hint();
            if (line == null) {
                line = tab.problem();
            }
            if (line != null) {
                int color = error != null ? JelloDraw.RED : JelloDraw.TEXT;
                RenderUtil.drawString(ResourceRegistry.JelloLightFont14, x + 30, this.yA + this.heightA - 58,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, line, this.widthA - 60 - 180),
                        RenderUtil2.applyAlpha(color, (error != null ? 0.9F : 0.5F) * partialTicks));
            }
            super.draw(partialTicks);
        }
    }

    // ---- tabs ----

    /** One target kind. problem() is null when Goto can run; hint() is the grey line next to the button. */
    private abstract class Tab extends Element {
        Tab(CustomGuiScreen parent, String name, int width, int height) {
            super(parent, name, SIDEBAR, 0, width, height, false);
        }

        abstract @Nullable String problem();

        @Nullable String hint() {
            return null;
        }

        abstract GotoHandle go();

        abstract String title();

        @Override
        public void draw(float partialTicks) {
            JelloDraw.heading(this.xA + 30, this.yA + 25, this.title(), partialTicks);
            this.drawLabels(partialTicks);
            super.draw(partialTicks);
        }

        void drawLabels(float partialTicks) {
        }
    }

    private class CoordinatesTab extends Tab {
        private final TextField x;
        private final TextField y;
        private final TextField z;
        private FilterChips dimension;

        CoordinatesTab(CustomGuiScreen parent, int width, int height) {
            super(parent, "coordinates", width, height);
            int fieldW = (width - 60 - 20) / 3;
            this.addToList(this.x = field(this, "x", 30, 86, fieldW, "x"));
            this.addToList(this.y = field(this, "y", 40 + fieldW, 86, fieldW, "y (any)"));
            this.addToList(this.z = field(this, "z", 50 + fieldW * 2, 86, fieldW, "z"));
            add(this, new TextButton(this, "here", 30, 128, ResourceRegistry.JelloLightFont14.getWidth("Use my position"), 20,
                    ColorHelper.field27961, "Use my position", ResourceRegistry.JelloLightFont14))
                    .onClick((screen, button) -> {
                        BlockPos pos = W2Services.playerPos();
                        this.x.setText(String.valueOf(pos.getX()));
                        this.y.setText(String.valueOf(pos.getY()));
                        this.z.setText(String.valueOf(pos.getZ()));
                        this.dimension.select(Math.max(0, DIMENSIONS.indexOf(W2Services.playerDimension())));
                    });
            add(this, new TextButton(this, "paste", 50 + ResourceRegistry.JelloLightFont14.getWidth("Use my position"), 128,
                    ResourceRegistry.JelloLightFont14.getWidth("Paste"), 20, ColorHelper.field27961, "Paste", ResourceRegistry.JelloLightFont14))
                    .onClick((screen, button) -> {
                        int[] parsed = W2Services.parseCoords(W2Services.clipboard());
                        if (parsed == null) {
                            GotoScreen.this.error = "The clipboard has no coordinates";
                            return;
                        }
                        this.x.setText(String.valueOf(parsed[0]));
                        this.y.setText(parsed[1] == Integer.MIN_VALUE ? "" : String.valueOf(parsed[1]));
                        this.z.setText(String.valueOf(parsed[2]));
                        GotoScreen.this.error = null;
                    });
            int here = Math.max(0, DIMENSIONS.indexOf(W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD));
            this.addToList(this.dimension = FilterChips.small(this, "dimension", 30, 176, Arrays.asList("Overworld", "Nether", "End"), here, index -> {
            }));
        }

        @Override
        String title() {
            return "Coordinates";
        }

        @Override
        void drawLabels(float partialTicks) {
            JelloDraw.note(this.xA + 30, this.yA + 66, "X, Y and Z. ~ means your position; leave Y empty for any height.", partialTicks);
        }

        private @Nullable Integer axis(TextField field, int relativeTo) {
            return field.getText().isBlank() ? null : W2Services.parseAxis(field.getText(), relativeTo);
        }

        @Override
        @Nullable String problem() {
            BlockPos me = W2Services.inWorld() ? W2Services.playerPos() : BlockPos.ZERO;
            if (this.x.getText().isBlank() || this.z.getText().isBlank()) {
                return "Enter X and Z";
            }
            if (this.axis(this.x, me.getX()) == null || this.axis(this.z, me.getZ()) == null
                    || !this.y.getText().isBlank() && this.axis(this.y, me.getY()) == null) {
                return "Coordinates are whole numbers or ~";
            }
            return null;
        }

        private BlockPos target() {
            BlockPos me = W2Services.playerPos();
            Integer y = this.axis(this.y, me.getY());
            return new BlockPos(this.axis(this.x, me.getX()), y != null ? y : me.getY(), this.axis(this.z, me.getZ()));
        }

        @Override
        @Nullable String hint() {
            if (this.problem() != null || !W2Services.inWorld()) {
                return null;
            }
            ResourceKey<Level> dim = DIMENSIONS.get(this.dimension.selected());
            boolean yKnown = !this.y.getText().isBlank();
            double distance = W2Services.distanceTo(this.target(), dim, yKnown);
            String where = dim.equals(W2Services.playerDimension()) ? "" : " · through a portal";
            return (distance >= 0 ? W2Services.formatDistance(distance) + " away" : W2Services.dimensionName(dim)) + where;
        }

        @Override
        GotoHandle go() {
            boolean yKnown = !this.y.getText().isBlank();
            BlockPos target = this.target();
            ResourceKey<Level> dim = DIMENSIONS.get(this.dimension.selected());
            return W2Services.pathing().goTo(target, dim, GotoScreen.this.options(W2Services.formatCoords(target, yKnown), yKnown));
        }
    }

    private class WaypointTab extends Tab {
        private final TextField search;
        private final PickList list;

        WaypointTab(CustomGuiScreen parent, int width, int height) {
            super(parent, "waypoint", width, height);
            this.addToList(this.search = field(this, "search", 30, 62, width - 60, "Search"));
            this.addToList(this.list = new PickList(this, "list", 30, 100, width - 60, height - 110));
            this.list.emptyText = "No waypoints yet. Add one in Maps.";
            this.list.onPick = entry -> GotoScreen.this.error = null;
        }

        @Override
        String title() {
            return "Waypoint";
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            String query = this.search.getText().trim().toLowerCase(Locale.ROOT);
            List<PickList.Entry> entries = new ArrayList<>();
            for (Waypoint waypoint : W2Services.waypoints().all()) {
                if (!query.isEmpty() && !waypoint.name().toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                double distance = W2Services.distanceTo(waypoint.pos(), waypoint.dim(), waypoint.yKnown());
                String detail = W2Services.formatCoords(waypoint.pos(), waypoint.yKnown()) + "  ·  " + W2Services.dimensionName(waypoint.dim())
                        + (distance >= 0 ? "  ·  " + W2Services.formatDistance(distance) : "");
                entries.add(new PickList.Entry(waypoint.id().toString(), WaypointIconItems.stack(waypoint.icon()), waypoint.name(), detail, true));
            }
            this.list.setEntries(entries);
        }

        private @Nullable Waypoint chosen() {
            PickList.Entry entry = this.list.selected();
            return entry == null ? null : W2Services.waypoints().byId(UUID.fromString(entry.key())).orElse(null);
        }

        @Override
        @Nullable String problem() {
            return this.chosen() == null ? "Pick a waypoint" : null;
        }

        @Override
        GotoHandle go() {
            Waypoint waypoint = this.chosen();
            return W2Services.pathing().goTo(waypoint, GotoScreen.this.options(waypoint.name(), waypoint.yKnown()));
        }
    }

    private class PlayerTab extends Tab {
        private final PickList list;
        private final Checkbox follow;

        PlayerTab(CustomGuiScreen parent, int width, int height) {
            super(parent, "player", width, height);
            this.addToList(this.list = new PickList(this, "list", 30, 62, width - 60, height - 110));
            this.list.emptyText = "No other players in sight";
            this.list.onPick = entry -> GotoScreen.this.error = null;
            this.addToList(this.follow = new Checkbox(this, "follow", 30, height - 38, 24, 24));
            this.follow.setSelfVisible(W2Services.hasBaritone());
        }

        @Override
        String title() {
            return "Player";
        }

        @Override
        void drawLabels(float partialTicks) {
            if (W2Services.hasBaritone()) {
                RenderUtil.drawString(ResourceRegistry.JelloLightFont18, this.xA + 62, this.yA + this.heightA - 35, "Keep following",
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks));
            }
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            List<PickList.Entry> entries = new ArrayList<>();
            if (mc.level != null && mc.player != null) {
                for (AbstractClientPlayer player : mc.level.players()) {
                    if (player == mc.player) {
                        continue;
                    }
                    String detail = W2Services.formatDistance(player.distanceTo(mc.player)) + "  ·  " + W2Services.formatCoords(player.blockPosition(), true);
                    entries.add(new PickList.Entry(player.getUUID().toString(), new ItemStack(Items.PLAYER_HEAD), player.getName().getString(), detail, true));
                }
            }
            this.list.setEntries(entries);
        }

        private @Nullable AbstractClientPlayer chosen() {
            PickList.Entry entry = this.list.selected();
            if (entry == null || mc.level == null) {
                return null;
            }
            UUID id = UUID.fromString(entry.key());
            for (AbstractClientPlayer player : mc.level.players()) {
                if (player.getUUID().equals(id)) {
                    return player;
                }
            }
            return null;
        }

        @Override
        @Nullable String problem() {
            return this.chosen() == null ? (this.list.selected() == null ? "Pick a player" : "That player is out of sight") : null;
        }

        @Override
        GotoHandle go() {
            AbstractClientPlayer player = this.chosen();
            if (this.follow.method13703() && W2Services.hasBaritone()) {
                UUID id = player.getUUID();
                return W2Services.pathing().follow(entity -> entity.getUUID().equals(id))
                        ? W2Services.acceptedHandle() : GotoHandle.refused("Baritone refused to follow");
            }
            return W2Services.pathing().goTo(player.blockPosition(), mc.level.dimension(), GotoScreen.this.options(player.getName().getString(), true));
        }
    }

    private class BlockTab extends Tab {
        private static final int LIMIT = 150;
        private final TextField search;
        private final PickList list;
        private @Nullable String lastQuery;

        BlockTab(CustomGuiScreen parent, int width, int height) {
            super(parent, "block", width, height);
            this.addToList(this.search = field(this, "search", 30, 62, width - 60, "Search blocks"));
            this.addToList(this.list = new PickList(this, "list", 30, 100, width - 60, height - 110));
            this.list.emptyText = "No block matches";
            this.list.onPick = entry -> GotoScreen.this.error = null;
        }

        @Override
        String title() {
            return "Nearest block";
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            String query = this.search.getText().trim().toLowerCase(Locale.ROOT);
            if (query.equals(this.lastQuery)) {
                return;
            }
            this.lastQuery = query;
            List<PickList.Entry> starts = new ArrayList<>();
            List<PickList.Entry> contains = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                if (block == Blocks.AIR || block.asItem() == Items.AIR) {
                    continue;
                }
                String name = block.getName().getString();
                String lower = name.toLowerCase(Locale.ROOT);
                List<PickList.Entry> bucket = query.isEmpty() || lower.startsWith(query) ? starts : lower.contains(query) ? contains : null;
                if (bucket != null && starts.size() + contains.size() < LIMIT) {
                    String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                    bucket.add(new PickList.Entry(id, new ItemStack(block.asItem()), name, id, true));
                }
            }
            starts.addAll(contains);
            this.list.setEntries(starts);
        }

        @Override
        @Nullable String hint() {
            return this.list.selected() != null ? "Goes to the nearest one Baritone knows about" : null;
        }

        @Override
        @Nullable String problem() {
            if (!W2Services.hasBaritone()) {
                return "Finding blocks needs Baritone";
            }
            return this.list.selected() == null ? "Pick a block" : null;
        }

        @Override
        GotoHandle go() {
            PickList.Entry entry = this.list.selected();
            Block block = BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse(entry.key()));
            return W2Services.pathing().goToBlock(block, GotoScreen.this.options(entry.title(), true));
        }
    }

    private class DirectionTab extends Tab {
        private final FilterChips direction;
        private final TextField distance;

        DirectionTab(CustomGuiScreen parent, int width, int height) {
            super(parent, "direction", width, height);
            this.addToList(this.direction = FilterChips.small(this, "direction", 30, 86,
                    Arrays.asList("Facing", "North", "East", "South", "West"), 0, index -> {
                    }));
            this.addToList(this.distance = field(this, "distance", 30, 146, 160, "Blocks"));
            this.distance.setText("1000");
        }

        @Override
        String title() {
            return "Direction";
        }

        @Override
        void drawLabels(float partialTicks) {
            JelloDraw.note(this.xA + 30, this.yA + 66, "Walk a straight line, any height.", partialTicks);
            JelloDraw.note(this.xA + 30, this.yA + 128, "Distance", partialTicks);
        }

        private @Nullable Integer blocks() {
            try {
                int value = Integer.parseInt(this.distance.getText().trim());
                return value > 0 ? value : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private BlockPos target() {
            BlockPos me = W2Services.playerPos();
            int blocks = this.blocks();
            double dx;
            double dz;
            switch (this.direction.selected()) {
                case 1 -> { dx = 0; dz = -1; }
                case 2 -> { dx = 1; dz = 0; }
                case 3 -> { dx = 0; dz = 1; }
                case 4 -> { dx = -1; dz = 0; }
                default -> {
                    float yaw = W2Services.playerYaw() * Mth.DEG_TO_RAD;
                    dx = -Mth.sin(yaw);
                    dz = Mth.cos(yaw);
                }
            }
            return new BlockPos(me.getX() + (int) Math.round(dx * blocks), me.getY(), me.getZ() + (int) Math.round(dz * blocks));
        }

        @Override
        @Nullable String hint() {
            return this.problem() == null && W2Services.inWorld() ? "To " + W2Services.formatCoords(this.target(), false) : null;
        }

        @Override
        @Nullable String problem() {
            return this.blocks() == null ? "Distance is a whole number of blocks" : null;
        }

        @Override
        GotoHandle go() {
            BlockPos target = this.target();
            return W2Services.pathing().goTo(target, W2Services.playerDimension(), GotoScreen.this.options(W2Services.formatCoords(target, false), false));
        }
    }

    private static TextField field(CustomGuiScreen parent, String name, int x, int y, int width, String placeholder) {
        TextField field = new TextField(parent, name, x, y, width, 32, TextField.field20741, "", placeholder, ResourceRegistry.JelloLightFont18);
        field.setRoundedThingy(false);
        return field;
    }
}
