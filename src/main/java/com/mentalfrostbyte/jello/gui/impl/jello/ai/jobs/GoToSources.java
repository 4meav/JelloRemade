package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiTerrainMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Go to's left panel (round 2 boards {@code r2-g1}, {@code r2-g5} and {@code r2-g6}): one field for anything, the
 * source chips, and what the picked source offers; each source turns what was picked into the screen's target.
 */
final class GoToSources {
    static final String FIELD = "goto_field";
    static final int VIOLET = 0xFF8F6FF0;
    static final int TEAL = 0xFF2BB5A8;
    private static final float IN = 18.0F;
    private static final float IW = AiGoToScreen.PW - 36.0F;
    private static final float ROW = 56.0F;
    private static final String[] BLOCKS = {
            "minecraft:diamond_ore", "minecraft:iron_ore", "minecraft:chest", "minecraft:obsidian", "minecraft:oak_log",
            "minecraft:water", "minecraft:coal_ore", "minecraft:gold_ore", "minecraft:crafting_table", "minecraft:copper_ore",
            "minecraft:redstone_ore", "minecraft:lapis_ore", "minecraft:emerald_ore", "minecraft:ancient_debris",
            "minecraft:deepslate_diamond_ore", "minecraft:spawner", "minecraft:furnace", "minecraft:bell", "minecraft:lava",
            "minecraft:sugar_cane", "minecraft:pumpkin", "minecraft:melon", "minecraft:hay_block", "minecraft:sand"};

    /** What each source remembers while the screen is open. */
    static final class State {
        @Nullable ResourceKey<Level> world;
        int stop = 1;
        boolean follow;
        int keep = 3;
        @Nullable String block;
        @Nullable String player;
        float bearing = Float.NaN;
        int howFar;
        final Ui6TextModel distance = new Ui6TextModel("500").maxLength(6).accepts(s -> s.chars().allMatch(Character::isDigit));
        @Nullable BlockPos pin;
        boolean pinKnown;
        boolean saved;
        @Nullable LookTarget look;
        boolean looked;
        boolean focused;
        String typed = "";
    }

    /** A player the Player source lists: in sight, or the party's last word on them. */
    record Person(String name, @Nullable UUID id, @Nullable BlockPos pos, ResourceKey<Level> dim, String sub, boolean inSight) {
    }

    private GoToSources() {
    }

    // ------------------------------------------------------------------------------------------------ the target

    /** Works the target out of the source and the field, before anything draws. */
    static void prepare(AiGoToScreen s, JelloAi ai) {
        State st = s.sources;
        String text = s.field.text().strip();
        if (!st.focused) {
            st.focused = true;
            s.context().input.focus(FIELD);
        }

        GoToParse.Coords coords = GoToParse.coords(text);
        if (coords != null && s.source == AiGoToScreen.Source.PLACE) {
            s.source = AiGoToScreen.Source.COORDS;
        }

        boolean changed = !text.equals(st.typed);
        st.typed = text;
        switch (s.source) {
            case PLACE -> {
                if (changed && !text.isEmpty()) {
                    List<AiPlaces.Place> shown = places(text);
                    s.target = shown.isEmpty() ? null : place(shown.getFirst());
                }
            }
            case FLY -> {
                if (coords != null) {
                    s.target = coordsTarget(st, coords, AiWords.t("ai.goto.coordinates", "Coordinates"));
                } else if (changed && !text.isEmpty()) {
                    List<AiPlaces.Place> shown = places(text);
                    s.target = shown.isEmpty() ? null : place(shown.getFirst());
                }
            }
            case COORDS -> s.target = coords == null ? null : coordsTarget(st, coords, AiWords.t("ai.goto.coordinates", "Coordinates"));
            case LOOK -> {
                if (!st.looked) {
                    st.looked = true;
                    st.look = ai.lookTarget(256);
                }

                s.target = lookTarget(st);
            }
            case PLAYER -> s.target = playerTarget(st, players(text));
            case BLOCK -> s.target = blockTarget(ai, st);
            case DIRECTION -> {
                float typed = GoToParse.bearing(text);
                if (changed && !Float.isNaN(typed)) {
                    st.bearing = typed;
                }

                if (Float.isNaN(st.bearing)) {
                    st.bearing = faceBearing();
                }

                s.target = directionTarget(st);
            }
            case MAP -> {
                if (changed && coords != null) {
                    int y = coords.y() != null ? coords.y() : s.map.surfaceY(coords.x(), coords.z(), dimension(st));
                    st.pin = new BlockPos(coords.x(), y, coords.z());
                    st.pinKnown = coords.y() != null || s.map.knows(coords.x(), coords.z(), dimension(st));
                    st.saved = false;
                }

                s.target = st.pin == null ? null : new AiGoToScreen.Target(AiWords.t("ai.goto.pin", "Pin"), st.pin, dimension(st),
                        st.pinKnown, AiLook.accent(), AiWords.dimension(dimension(st)) + " · " + xyz(st.pin, st.pinKnown), null);
            }
        }
    }

    /** The pin dropped on the map when it is the target (Map, or Fly there to a point on the map): it drags. */
    static @Nullable BlockPos dropped(AiGoToScreen s) {
        State st = s.sources;
        AiGoToScreen.Target t = s.target;
        boolean pinSource = s.source == AiGoToScreen.Source.MAP || s.source == AiGoToScreen.Source.FLY;
        return pinSource && st.pin != null && t != null && st.pin.equals(t.pos()) ? st.pin : null;
    }

    /** A click on the map: a pin there (Map), or a place to fly to (Fly there). */
    static void mapClicked(AiGoToScreen s, BlockPos at) {
        State st = s.sources;
        if (s.source != AiGoToScreen.Source.FLY) {
            s.source = AiGoToScreen.Source.MAP;
        }

        ResourceKey<Level> dim = dimension(st);
        st.pin = at;
        st.pinKnown = s.map.knows(at.getX(), at.getZ(), dim);
        st.saved = false;
        s.field.setText(at.getX() + " " + at.getZ());
        st.typed = s.field.text();
        if (s.source == AiGoToScreen.Source.MAP) {
            s.target = new AiGoToScreen.Target(AiWords.t("ai.goto.pin", "Pin"), at, dim, st.pinKnown, AiLook.accent(),
                    AiWords.dimension(dim) + " · " + xyz(at, st.pinKnown), null);
        } else {
            s.target = new AiGoToScreen.Target(AiWords.t("ai.goto.pin", "Pin"), at, dim, st.pinKnown, VIOLET,
                    AiWords.dimension(dim) + " · " + xyz(at, st.pinKnown), null);
        }
    }

    static AiGoToScreen.Target place(AiPlaces.Place p) {
        return new AiGoToScreen.Target(p.name(), p.pos(), p.dim(), p.yKnown(), p.color(), placeMeta(p), null);
    }

    private static String placeMeta(AiPlaces.Place p) {
        return AiWords.dimension(p.dim()) + " · " + xyz(p.pos(), p.yKnown());
    }

    private static AiGoToScreen.Target coordsTarget(State st, GoToParse.Coords c, String label) {
        ResourceKey<Level> dim = dimension(st);
        BlockPos pos = new BlockPos(c.x(), c.y() == null ? 64 : c.y(), c.z());
        String words = c.x() + " " + (c.y() == null ? "" : c.y() + " ") + c.z();
        return new AiGoToScreen.Target(words.replace("-", "−"), pos, dim, c.y() != null, AiLook.accent(),
                label + " · " + AiWords.dimension(dim), null);
    }

    private static AiGoToScreen.@Nullable Target lookTarget(State st) {
        LookTarget look = st.look;
        if (look == null) {
            return null;
        }

        String name = AiKit.itemName(look.blockId());
        String meta = AiWords.dimension(look.dimension()) + " · " + xyz(look.block(), true);
        return switch (st.stop) {
            case 0 -> new AiGoToScreen.Target(name, look.block().above(), look.dimension(), true, AiLook.accent(), meta, null);
            case 2 -> new AiGoToScreen.Target(name, look.stand(), look.dimension(), true, AiLook.accent(), meta,
                    new JobSpec.GoTo(look.stand(), look.dimension(), true, name, JobSpec.Precision.NEAR, 4, false, true));
            default -> new AiGoToScreen.Target(name, look.stand(), look.dimension(), true, AiLook.accent(), meta, null);
        };
    }

    private static AiGoToScreen.@Nullable Target playerTarget(State st, List<Person> people) {
        Person who = null;
        for (Person p : people) {
            if (p.name().equals(st.player)) {
                who = p;
            }
        }

        if (who == null) {
            return null;
        }

        int color = who.inSight() ? AiLook.accent() : 0xFF9AA3AD;
        if (st.follow) {
            return new AiGoToScreen.Target(who.name(), who.pos(), who.dim(), true, color, who.sub(),
                    new JobSpec.Follow(who.name(), false, st.keep, who.name()));
        }

        return who.pos() == null ? null : new AiGoToScreen.Target(who.name(), who.pos(), who.dim(), true, color, who.sub(), null);
    }

    private static AiGoToScreen.@Nullable Target blockTarget(JelloAi ai, State st) {
        if (st.block == null) {
            return null;
        }

        String name = AiKit.itemName(st.block);
        Known k = ai.known(st.block);
        ResourceKey<Level> dim = W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
        return new AiGoToScreen.Target(name, k.nearest(), dim, true, TEAL, knownWords(k),
                new JobSpec.GoToBlock(st.block, name, false));
    }

    private static AiGoToScreen.Target directionTarget(State st) {
        ResourceKey<Level> dim = W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
        String way = capitalize(GoToParse.compass(st.bearing));
        Minecraft mc = Minecraft.getInstance();
        if (st.howFar == 0) {
            int far = parseDistance(st);
            BlockPos at = BlockPos.ZERO;
            if (mc.player != null) {
                int[] xz = GoToParse.ahead(mc.player.getX(), mc.player.getZ(), st.bearing, far);
                at = new BlockPos(xz[0], mc.player.getBlockY(), xz[1]);
            }

            return new AiGoToScreen.Target(way + " " + AiWords.distance(far), at, dim, false, AiLook.accent(),
                    AiWords.t("ai.goto.then_stop", "{0}°, then stop", Math.round(st.bearing)), null);
        }

        Direction d = st.howFar == 1 ? Direction.fromYRot(st.bearing - 180.0F) : null;
        String label = st.howFar == 1 ? way : AiWords.t("ai.goto.new_chunks", "New chunks");
        return new AiGoToScreen.Target(label, null, dim, false, AiLook.accent(), st.howFar == 1
                ? AiWords.t("ai.goto.until_stop", "Walks {0} until you stop it", way.toLowerCase(Locale.ROOT))
                : AiWords.t("ai.goto.until_new", "Walks to chunks you haven’t seen"), new JobSpec.Explore(d, 0, label));
    }

    static String capitalize(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** "X 412 Y 64 Z −180" (no Y when it isn't known). */
    static String xyz(BlockPos p, boolean yKnown) {
        String out = "X " + p.getX() + (yKnown ? " Y " + p.getY() : "") + " Z " + p.getZ();
        return out.replace("-", "−");
    }

    private static int parseDistance(State st) {
        try {
            return Math.max(1, Math.min(100_000, Integer.parseInt(st.distance.text().strip())));
        } catch (NumberFormatException e) {
            return 500;
        }
    }

    static float faceBearing() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? 0.0F : GoToParse.bearing(mc.player.getYRot());
    }

    static ResourceKey<Level> dimension(State st) {
        if (st.world != null) {
            return st.world;
        }

        return W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
    }

    // ------------------------------------------------------------------------------------------------ lists

    /** Places matching {@code filter}, nearest first. */
    static List<AiPlaces.Place> places(String filter) {
        String f = filter.toLowerCase(Locale.ROOT);
        List<AiPlaces.Place> out = new ArrayList<>();
        for (AiPlaces.Place p : AiPlaces.all()) {
            if (f.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(f)) {
                out.add(p);
            }
        }

        out.sort(Comparator.comparingDouble(p -> W2Services.distanceTo(p.pos(), p.dim(), p.yKnown())));
        return out;
    }

    static List<AiPlaces.Place> nearest(int n) {
        List<AiPlaces.Place> all = places("");
        return all.subList(0, Math.min(n, all.size()));
    }

    /** Players in sight, then the party's members (the Orbit's last word on them), matching {@code filter}. */
    static List<Person> players(String filter) {
        String f = filter.toLowerCase(Locale.ROOT);
        Minecraft mc = Minecraft.getInstance();
        List<Person> out = new ArrayList<>();
        if (mc.level != null && mc.player != null) {
            for (AbstractClientPlayer p : mc.level.players()) {
                if (p == mc.player) {
                    continue;
                }

                String name = p.getGameProfile().name();
                if (!f.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(f)) {
                    continue;
                }

                Vec3 v = p.getDeltaMovement();
                String sub = AiWords.t("ai.goto.in_sight", "In sight");
                if (v.horizontalDistanceSqr() > 0.002) {
                    float b = (float) Math.toDegrees(Math.atan2(v.x, -v.z));
                    sub += " · " + AiWords.t("ai.goto.walking", "walking {0}", GoToParse.compass(b).toLowerCase(Locale.ROOT));
                }

                out.add(new Person(name, p.getUUID(), p.blockPosition(), mc.level.dimension(), sub, true));
            }
        }

        AtlasPartyFeed party = AtlasParty.current();
        if (party != null) {
            for (AtlasPartyFeed.Member m : party.members()) {
                if (mc.player != null && m.id().equals(mc.player.getUUID())) {
                    continue;
                }

                if (!f.isEmpty() && !m.name().toLowerCase(Locale.ROOT).contains(f)
                        || out.stream().anyMatch(p -> p.name().equalsIgnoreCase(m.name()))) {
                    continue;
                }

                boolean nowhere = m.dimension().equals(AtlasPartyFeed.Member.NOWHERE);
                out.add(new Person(m.name(), m.id(), nowhere ? null : m.pos(), nowhere ? Level.OVERWORLD : m.dimension(),
                        m.status().isEmpty() ? AiWords.t("ai.goto.not_loaded", "Not in loaded chunks") : m.status(), false));
            }
        }

        return out;
    }

    /** Recent trips to spots that aren't saved places, newest first. */
    static List<JobSpec.GoTo> recent(int n) {
        List<JobSpec.GoTo> out = new ArrayList<>();
        List<JobRecord> history = JelloAi.get().history();
        List<AiPlaces.Place> places = AiPlaces.all();
        for (int i = history.size() - 1; i >= 0 && out.size() < n; i--) {
            if (history.get(i).spec() instanceof JobSpec.GoTo g
                    && places.stream().noneMatch(p -> p.dim().equals(g.dimension()) && p.pos().distManhattan(g.pos()) <= 3)
                    && out.stream().noneMatch(o -> o.pos().equals(g.pos()))) {
                out.add(g);
            }
        }

        return out;
    }

    static List<String> blocks(String filter) {
        String f = filter.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String id : BLOCKS) {
            if (f.isEmpty() ? out.size() < 9 : AiKit.itemName(id).toLowerCase(Locale.ROOT).contains(f)) {
                out.add(id);
            }
        }

        return out;
    }

    static String knownWords(Known k) {
        if (k.count() <= 0) {
            return AiWords.t("ai.goto.searching", "searching");
        }

        if (k.count() >= 64) {
            return AiWords.t("ai.goto.lots", "lots");
        }

        return k.seenOnly() ? AiWords.t("ai.goto.n_seen", "{0} seen", k.count()) : AiWords.t("ai.goto.n_known", "{0} known", k.count());
    }

    /** "2 leaves", "1 stone", "3 blocks". */
    static String breakWords(List<BlockPos> blocks) {
        Minecraft mc = Minecraft.getInstance();
        if (blocks.isEmpty()) {
            return "0";
        }

        String name = null;
        if (mc.level != null) {
            for (BlockPos p : blocks) {
                var state = mc.level.getBlockState(p);
                if (state.isAir()) {
                    name = null;
                    break;
                }

                String n = state.getBlock().getName().getString();
                if (name == null) {
                    name = n;
                } else if (!name.equals(n)) {
                    name = null;
                    break;
                }
            }
        }

        int n = blocks.size();
        if (name == null || name.isEmpty()) {
            return AiWords.t("ai.goto.n_blocks", "{0} blocks", n);
        }

        String word = name.replaceAll("^Oak |^Birch |^Spruce |^Jungle |^Acacia |^Dark Oak |^Cherry |^Mangrove ", "");
        return n + " " + (n == 1 || word.endsWith("s") || word.equals("Snow") ? word : AiWords.plural(word)).toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------------------------------------ on the map

    /** The other places as small pins; the target's own pin is drawn by the screen. */
    static List<AiTerrainMap.Pin> pins(AiGoToScreen s) {
        List<AiTerrainMap.Pin> out = new ArrayList<>();
        if (s.source == AiGoToScreen.Source.PLACE || s.source == AiGoToScreen.Source.FLY) {
            for (AiPlaces.Place p : AiPlaces.all()) {
                if (s.target == null || !p.pos().equals(s.target.pos())) {
                    out.add(new AiTerrainMap.Pin(p.pos(), p.color(), p.name(), null, false, false));
                }
            }
        }

        return out;
    }

    /** What a source shows on the map besides the route: players' heads, the bearing. */
    static void overlay(AiGoToScreen s, Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        Minecraft mc = Minecraft.getInstance();
        c.push();
        c.clip(x, y, AiGoToScreen.W, AiGoToScreen.H);
        if (s.source == AiGoToScreen.Source.PLAYER) {
            for (Person p : players(s.field.text().strip())) {
                if (p.pos() != null && p.id() != null && mc.level != null && p.dim().equals(mc.level.dimension())) {
                    float px = s.map.sx(p.pos().getX() + 0.5);
                    float py = s.map.sy(p.pos().getZ() + 0.5);
                    c.shadow(px - 16.0F, py - 16.0F, 32.0F, 32.0F, 16.0F, AiLook.cardShadow());
                    c.circle(px, py, 16.0F, 0xFFFFFFFF);
                    Heads.draw(c, p.id(), px - 11.0F, py - 11.0F, 22.0F, 4.0F, p.inSight() ? 0xFFFFFFFF : 0xB3FFFFFF);
                }
            }
        } else if (s.source == AiGoToScreen.Source.DIRECTION && s.sources.howFar != 0 && mc.player != null) {
            float px = s.map.sx(mc.player.getX());
            float py = s.map.sy(mc.player.getZ());
            double r = Math.toRadians(s.sources.bearing);
            float len = 2400.0F;
            float ex = px + (float) Math.sin(r) * len;
            float ey = py - (float) Math.cos(r) * len;
            float wx = (float) Math.sin(r + 0.18) * len;
            float wy = (float) -Math.cos(r + 0.18) * len;
            float vx = (float) Math.sin(r - 0.18) * len;
            float vy = (float) -Math.cos(r - 0.18) * len;
            c.triangle(px, py, px + wx, py + wy, px + vx, py + vy, 0.0F, 0x223B99FD);
            c.polyline(new float[]{px, py, ex, ey}, 9.0F, 0.0F, 0.0F, 0xF2FFFFFF);
            c.polyline(new float[]{px, py, ex, ey}, 3.0F, 5.0F, 6.0F, AiLook.accent());
        }

        c.pop();
    }

    // ------------------------------------------------------------------------------------------------ the panel

    static void panel(AiGoToScreen s, Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        float r = six ? 18.0F : 6.0F;
        c.shadow(x, y, AiGoToScreen.PW, AiGoToScreen.PH, r, AiLook.cardShadow());
        c.roundRect(x, y, AiGoToScreen.PW, AiGoToScreen.PH, r, six ? 0xF0F5F7FA : 0xF5F4F5F6);
        field(s, ui, x + IN, y + 20.0F);
        chips(s, ui, x + IN, y + 86.0F);
        float top = y + 220.0F;
        switch (s.source) {
            case PLACE -> placeList(s, ui, x, top, false);
            case FLY -> placeList(s, ui, x, top, true);
            case COORDS -> coords(s, ui, x + IN, top);
            case LOOK -> look(s, ui, x + IN, top);
            case PLAYER -> people(s, ui, x, top);
            case BLOCK -> blockGrid(s, ui, x + IN, top);
            case DIRECTION -> direction(s, ui, x + IN, top);
            case MAP -> mapSource(s, ui, x + IN, top);
        }
    }

    private static void field(AiGoToScreen s, Ui6Context ui, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        float h = 52.0F;
        boolean focused = FIELD.equals(ui.input.focus());
        if (six) {
            c.roundRect(x, y, IW, h, h / 2.0F, 0xFFFFFFFF);
            c.roundRect(x - 1.0F, y - 1.0F, IW + 2.0F, h + 2.0F, h / 2.0F + 1.0F, 0, 2.0F, focused ? AiLook.accent(0.45F) : 0x14000000);
        } else {
            c.rect(x, y, IW, h, 0xFFFFFFFF);
            c.roundRect(x, y, IW, h, 1.0F, 0, 1.5F, focused ? AiLook.accent(0.55F) : 0x24000000);
        }

        AiIcon.SEARCH.draw(c, x + 18.0F, y + 16.0F, 20.0F, AiLook.muted());
        float kw = AiKit.keycapWidth(ui, "/");
        AiKit.keycap(ui, "/", x + IW - 16.0F - kw, y + 13.0F);
        float tx = x + 48.0F;
        float tw = IW - 48.0F - kw - 22.0F;
        Ui6TextField.Bare look = new Ui6TextField.Bare(AiLook.ui(), 17.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        Ui6TextField.bareInput(ui, FIELD, s.field, tx, y, tw, h, look);
        if (!readTokens(s, ui, tx, y, tw, h, focused)) {
            Ui6TextField.bareDraw(ui, FIELD, s.field, tx, y, tw, h, placeholder(s.source), look);
        }
    }

    /**
     * Coordinates (r2-g5): what was read, as X, Y and Z tokens in the field in place of the text, the caret after them.
     * The text shows instead while editing inside it or selecting, or when the tokens don't fit. Returns true when drawn.
     */
    private static boolean readTokens(AiGoToScreen s, Ui6Context ui, float x, float y, float w, float h, boolean focused) {
        GoToParse.Coords parsed = s.source == AiGoToScreen.Source.COORDS && s.field.caretAtEnd() && s.field.selectedText().isEmpty()
                ? GoToParse.coords(s.field.text()) : null;
        if (parsed == null) {
            return false;
        }

        String[][] read = parsed.y() == null
                ? new String[][]{{"X", Integer.toString(parsed.x())}, {"Z", Integer.toString(parsed.z())}}
                : new String[][]{{"X", Integer.toString(parsed.x())}, {"Y", Integer.toString(parsed.y())}, {"Z", Integer.toString(parsed.z())}};
        float all = 0.0F;
        for (String[] t : read) {
            all += tokenWidth(ui, t[0], t[1]) + 8.0F;
        }

        if (all + 4.0F > w) {
            return false;
        }

        float at = x - 4.0F;
        for (String[] t : read) {
            at += token(ui, t[0], t[1], at, y + (h - 30.0F) / 2.0F) + 8.0F;
        }

        if (focused) {
            boolean bright = ui.millis() % 1000L >= 500L;
            ui.canvas().rect(at, y + 15.0F, 1.5F, h - 30.0F, Ui6Color.withAlpha(AiLook.accent(), bright ? 0.9F : 0.1F));
        }

        return true;
    }

    private static String placeholder(AiGoToScreen.Source source) {
        return switch (source) {
            case COORDS -> AiWords.t("ai.goto.ph_coords", "x y z, or x z");
            case LOOK -> AiWords.t("ai.goto.look", "What I look at");
            case PLAYER -> AiWords.t("ai.goto.ph_player", "A player’s name");
            case BLOCK -> AiWords.t("ai.goto.ph_block", "A block: diamond, chest…");
            case DIRECTION -> AiWords.t("ai.goto.ph_direction", "A direction: north-west, 322");
            case MAP -> AiWords.t("ai.goto.ph_map", "Click the map, or type x z");
            case FLY -> AiWords.t("ai.goto.ph_fly", "Where to fly? Place or x y z");
            default -> AiWords.t("ai.goto.ph_place", "Where to? Place, x y z, player, block");
        };
    }

    /** The chips in the boards' rows: Places to What I look at, Player to Map, then Fly there. */
    private static void chips(AiGoToScreen s, Ui6Context ui, float x, float y) {
        float at = x;
        float row = y;
        for (AiGoToScreen.Source source : AiGoToScreen.Source.values()) {
            if (source == AiGoToScreen.Source.FLY && !AiGoToScreen.flyReady()) {
                continue;
            }

            String label = chipLabel(source);
            float w = chipWidth(ui, label);
            if (source == AiGoToScreen.Source.PLAYER || source == AiGoToScreen.Source.FLY || at + w > x + IW + 0.5F) {
                at = x;
                row += 42.0F;
            }

            if (sourceChip(ui, source, label, at, row, source == s.source)) {
                s.select(source);
            }

            at += w + 10.0F;
        }
    }

    static String chipLabel(AiGoToScreen.Source source) {
        return switch (source) {
            case PLACE -> AiWords.t("ai.goto.places", "Places");
            case COORDS -> AiWords.t("ai.goto.coordinates", "Coordinates");
            case LOOK -> AiWords.t("ai.goto.look", "What I look at");
            case PLAYER -> AiWords.t("ai.goto.player", "Player");
            case BLOCK -> AiWords.t("ai.goto.block", "Block");
            case DIRECTION -> AiWords.t("ai.goto.direction", "Direction");
            case MAP -> AiWords.t("ai.goto.map", "Map");
            case FLY -> AiWords.t("ai.goto.fly_there", "Fly there");
        };
    }

    static float chipWidth(Ui6Context ui, String label) {
        return 14.0F + 16.0F + 8.0F + ui.textWidth(AiLook.medium(), label, 14.0F) + 14.0F;
    }

    /** A source chip: white, or accent when picked; Fly there is violet. Returns true when clicked. */
    static boolean sourceChip(Ui6Context ui, AiGoToScreen.Source source, String label, float x, float y, boolean on) {
        Ui6Canvas c = ui.canvas();
        boolean six = AiLook.six();
        float w = chipWidth(ui, label);
        float h = 34.0F;
        float r = six ? h / 2.0F : 3.0F;
        Ui6Input.State st = ui.input.widget(AiKit.part("source", source.ordinal()), x, y, w, h, true);
        if (st.hovered() && !on) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        boolean fly = source == AiGoToScreen.Source.FLY;
        int tint = on ? (fly ? VIOLET : AiLook.accent()) : 0;
        if (on) {
            c.roundRect(x, y, w, h, r, tint);
        } else if (fly) {
            c.roundRect(x, y, w, h, r, st.hovered() ? 0xFFE9E2FF : 0xFFF2EEFF);
            c.roundRect(x, y, w, h, r, 0, 1.5F, VIOLET);
        } else {
            c.roundRect(x, y, w, h, r, st.hovered() ? 0xFFF0F2F5 : six ? 0xFFFFFFFF : 0x99FFFFFF);
        }

        int ink = on ? 0xFFFFFFFF : AiLook.ink();
        float ix = x + 14.0F;
        float iy = y + 9.0F;
        switch (source) {
            case PLACE -> AiIcon.PIN.draw(c, ix, iy, 16.0F, on ? ink : AiLook.muted());
            case COORDS -> AiIcon.CROSSHAIR.draw(c, ix, iy, 16.0F, on ? ink : AiLook.muted());
            case LOOK -> AiIcon.EYE.draw(c, ix, iy, 16.0F, on ? ink : AiLook.muted());
            case DIRECTION -> AiIcon.NAV.draw(c, ix, iy, 16.0F, on ? ink : AiLook.muted());
            case MAP -> AiIcon.MAP.draw(c, ix, iy, 16.0F, on ? ink : AiLook.muted());
            case PLAYER -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    Heads.draw(c, mc.player.getUUID(), ix, iy, 16.0F, 2.0F, 0xFFFFFFFF);
                } else {
                    AiKit.item(ui, "minecraft:player_head", ix, iy, 16.0F);
                }
            }
            case BLOCK -> AiKit.item(ui, "minecraft:stone", ix, iy, 16.0F);
            case FLY -> AiKit.item(ui, "minecraft:elytra", ix, iy, 16.0F);
        }

        ui.textMiddle(AiLook.medium(), label, ix + 24.0F, y + h / 2.0F, 14.0F, fly && !on ? 0xFF4B2FB0 : ink);
        return st.clicked();
    }

    // ------------------------------------------------------------------------------------------------ places

    private static void placeList(AiGoToScreen s, Ui6Context ui, float x, float top, boolean fly) {
        Ui6Canvas c = ui.canvas();
        String filter = s.field.text().strip();
        List<AiPlaces.Place> shown = places(GoToParse.coords(filter) != null ? "" : filter);
        List<JobSpec.GoTo> recent = fly || !filter.isEmpty() ? List.of() : recent(2);
        if (fly) {
            int rockets = 0;
            for (AiPlaces.Place p : shown) {
                rockets = Math.max(rockets, ElytraFlight.get().estimate(p.pos(), p.yKnown(), p.dim()).rockets());
            }

            AiKit.sect(ui, AiWords.t("ai.goto.fly_to", "Fly to · elytra worn, {0} rockets", rockets), x + IN + 4.0F, top);
        } else {
            AiKit.sect(ui, AiWords.t("ai.goto.nearest_first", "Places · nearest first"), x + IN + 4.0F, top);
        }

        float listTop = top + 22.0F;
        float bottom = y0(s) + AiGoToScreen.PH - 12.0F - (recent.isEmpty() ? 0.0F : 36.0F + recent.size() * ROW);
        if (shown.isEmpty()) {
            String empty = AiPlaces.all().isEmpty()
                    ? AiWords.t("ai.goto.no_places", "No places here yet. Add one in the Atlas, type x y z, or click the map.")
                    : AiWords.t("ai.goto.no_match", "No place matches.");
            AiKit.para(ui, empty, x + IN + 4.0F, listTop + 8.0F, IW - 8.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 3, AiLook.ui());
        } else {
            Ui6Scroll scroll = Ui6Scroll.of(ui, "goto_places");
            float h = bottom - listTop;
            float off = scroll.begin(ui, "goto_places", x + IN, listTop, IW, h, shown.size() * ROW);
            for (int i = 0; i < shown.size(); i++) {
                AiPlaces.Place p = shown.get(i);
                float ry = listTop + i * ROW - off;
                if (ry + ROW < listTop || ry > listTop + h) {
                    continue;
                }

                boolean on = s.target != null && p.pos().equals(s.target.pos()) && p.name().equals(s.target.label());
                boolean here = !W2Services.inWorld() || p.dim().equals(W2Services.playerDimension());
                String sub;
                if (fly) {
                    if (!here) {
                        sub = AiWords.t("ai.goto.fly_off", "{0}: flying there is off", AiWords.dimension(p.dim()));
                    } else {
                        FlightEstimate e = ElytraFlight.get().estimate(p.pos(), p.yKnown(), p.dim());
                        sub = e.canFly() ? AiWords.t("ai.goto.fly_row", "{0} in the air · {1} rockets", AiWords.clock(e.airSeconds() * 1000L),
                                e.rocketsNeeded()) : e.refusal() != null ? e.refusal() : "";
                    }
                } else {
                    sub = AiWords.dimension(p.dim()) + " · " + AiWords.coords(p.pos(), p.yKnown());
                }

                if (row(ui, AiKit.part("place", i), x + IN, ry, p.color(), p.name(), sub,
                        AiWords.distance(W2Services.distanceTo(p.pos(), p.dim(), p.yKnown())), on, !fly || here)) {
                    s.target = place(p);
                }
            }

            scroll.end(ui);
        }

        if (!recent.isEmpty()) {
            float ry = bottom + 12.0F;
            AiKit.sect(ui, AiWords.t("ai.goto.recent", "Recent"), x + IN + 4.0F, ry);
            ry += 24.0F;
            for (int i = 0; i < recent.size(); i++) {
                JobSpec.GoTo g = recent.get(i);
                String words = AiWords.coords(g.pos(), g.yKnown());
                boolean on = s.target != null && g.pos().equals(s.target.pos());
                String when = "";
                for (JobRecord rec : JelloAi.get().history()) {
                    if (rec.spec().equals(g)) {
                        when = " · " + AiWords.when(rec.endedAtMs());
                    }
                }

                if (row(ui, AiKit.part("recent", i), x + IN, ry, 0, words,
                        AiWords.t("ai.goto.coordinates", "Coordinates") + when,
                        AiWords.distance(W2Services.distanceTo(g.pos(), g.dimension(), g.yKnown())), on, true)) {
                    s.target = new AiGoToScreen.Target(words, g.pos(), g.dimension(), g.yKnown(), AiLook.accent(),
                            AiWords.t("ai.goto.coordinates", "Coordinates") + " · " + AiWords.dimension(g.dimension()), null);
                }

                ry += ROW;
            }
        }
    }

    private static float y0(AiGoToScreen s) {
        return s.oy() + AiGoToScreen.PY;
    }

    /** A list row: a dot ({@code color}, or a clock when 0), the name over small words, the distance on the right. */
    private static boolean row(Ui6Context ui, Object id, float x, float y, int color, String name, String sub, String right,
                               boolean on, boolean enabled) {
        Ui6Canvas c = ui.canvas();
        Ui6Input.State st = ui.input.widget(id, x, y, IW, ROW - 2.0F, enabled);
        float r = AiLook.six() ? 10.0F : 0.0F;
        if (on) {
            c.roundRect(x, y, IW, ROW - 2.0F, r, AiLook.six() ? 0xFFE6F0FD : 0xFFE2EDF9);
        } else if (st.hovered() && enabled) {
            c.roundRect(x, y, IW, ROW - 2.0F, r, 0x0C000000);
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        float cy = y + (ROW - 2.0F) / 2.0F;
        if (color == 0) {
            AiIcon.CLOCK.draw(c, x + 12.0F, cy - 8.0F, 16.0F, AiLook.muted());
        } else {
            c.circle(x + 18.0F, cy, 5.5F, enabled ? color : 0xFFB8BEC5);
        }

        float dw = ui.textMiddle(AiLook.ui(), right, x + IW - 12.0F, cy, 14.0F, on ? AiLook.ink() : AiLook.muted(), Ui6Canvas.Align.RIGHT);
        float tw = IW - 36.0F - dw - 24.0F;
        AiKit.textFit(ui, AiLook.ui(), name, x + 36.0F, y + 7.0F, 16.0F, enabled ? AiLook.ink() : AiLook.muted(), tw);
        AiKit.textFit(ui, AiLook.ui(), sub, x + 36.0F, y + 28.0F, 12.5F, AiLook.muted(), tw);
        return enabled && st.clicked();
    }

    // ------------------------------------------------------------------------------------------------ coordinates

    private static void coords(AiGoToScreen s, Ui6Context ui, float x, float top) {
        State st = s.sources;
        AiKit.sect(ui, AiWords.t("ai.goto.read_as", "Read as"), x + 4.0F, top + 8.0F);
        float at = top + 30.0F;
        GoToParse.Coords parsed = GoToParse.coords(s.field.text());
        // what was read shows in the field as tokens (r2-g5); here, the forms it reads
        at += AiKit.para(ui, AiWords.t("ai.goto.read_help", "Type or paste any of: 120 64 -340 · 120, -340 · x120 z-340 · an F3 line"),
                x + 4.0F, at, IW - 8.0F, 13.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui()) + 12.0F;

        AiKit.Flow flow = new AiKit.Flow(x, at, 10.0F);
        if (flow.button(ui, "stand", Btn.SEC, AiWords.t("ai.goto.where_stand", "Where I stand"), AiIcon.PIN, true, true)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                BlockPos p = mc.player.blockPosition();
                s.field.setText(p.getX() + " " + p.getY() + " " + p.getZ());
                st.world = mc.player.level().dimension();
            }
        }

        if (flow.button(ui, "paste", Btn.SEC, AiWords.t("ai.goto.paste", "Paste"), null, true, true)) {
            s.field.setText(Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("[\\r\\n\\t]+", " ").strip());
        }

        at += 56.0F;
        AiKit.sect(ui, AiWords.t("ai.goto.world", "World"), x + 4.0F, at);
        at += 22.0F;
        String[] worlds = {AiWords.t("ai.goto.overworld", "Overworld"), AiWords.t("ai.goto.nether", "Nether"), AiWords.t("ai.goto.end", "End")};
        ResourceKey<Level> dim = dimension(st);
        int on = dim.equals(Level.NETHER) ? 1 : dim.equals(Level.END) ? 2 : 0;
        int picked = AiKit.seg(ui, "world", x, at, worlds, on, 14.0F, true);
        if (picked != on) {
            st.world = picked == 1 ? Level.NETHER : picked == 2 ? Level.END : Level.OVERWORLD;
        }

        at += 44.0F;
        ResourceKey<Level> mine = W2Services.inWorld() ? W2Services.playerDimension() : Level.OVERWORLD;
        if (parsed != null && !dim.equals(mine) && !dim.equals(Level.END) && !mine.equals(Level.END)) {
            boolean toNether = mine.equals(Level.NETHER);
            int px = toNether ? Math.floorDiv(parsed.x(), 8) : parsed.x() * 8;
            int pz = toNether ? Math.floorDiv(parsed.z(), 8) : parsed.z() * 8;
            String here = px + " " + (parsed.y() == null ? "" : parsed.y() + " ") + pz;
            at += AiKit.para(ui, AiWords.t("ai.goto.portal_note", "In the {0} this is {1} ({2}). Jello uses the portal you came through.",
                            AiWords.dimension(mine), here.replace("-", "−"), toNether ? "÷8" : "×8"),
                    x + 4.0F, at, IW - 8.0F, 13.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui()) + 14.0F;
        } else {
            at += 10.0F;
        }

        AiKit.sect(ui, AiWords.t("ai.goto.how_close", "How close"), x + 4.0F, at);
        at += 22.0F;
        String[] how = {AiWords.t("ai.goto.exact", "Exact"), AiWords.t("ai.goto.near", "Near"), AiWords.t("ai.goto.column", "Column")};
        boolean yKnown = parsed == null || parsed.y() != null;
        int was = yKnown ? s.precision.ordinal() : 2;
        int now = AiKit.seg(ui, "precision_panel", x, at, how, was, 14.0F, yKnown);
        if (now != was) {
            s.precision = JobSpec.Precision.values()[now];
        }

        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.no_y", "No Y? Column: any height at that X Z."), x + 4.0F, at + 48.0F, 13.0F, AiLook.muted());
    }

    private static float tokenWidth(Ui6Context ui, String axis, String value) {
        return 12.0F + ui.textWidth(AiLook.ui(), axis, 13.0F) + 6.0F + ui.textWidth(AiLook.ui(), value.replace("-", "−"), 17.0F) + 12.0F;
    }

    /** A read coordinate: the axis small, the number. Returns its width. */
    private static float token(Ui6Context ui, String axis, String value, float x, float y) {
        Ui6Canvas c = ui.canvas();
        String v = value.replace("-", "−");
        float w = tokenWidth(ui, axis, value);
        c.roundRect(x, y, w, 30.0F, AiLook.six() ? 8.0F : 3.0F, AiLook.accentSoft());
        float ax = x + 12.0F + ui.textMiddle(AiLook.ui(), axis, x + 12.0F, y + 15.0F, 13.0F, AiLook.muted()) + 6.0F;
        ui.textMiddle(AiLook.ui(), v, ax, y + 15.0F, 17.0F, AiLook.ink());
        return w;
    }

    // ------------------------------------------------------------------------------------------------ what I look at

    private static void look(AiGoToScreen s, Ui6Context ui, float x, float top) {
        Ui6Canvas c = ui.canvas();
        State st = s.sources;
        LookTarget look = st.look;
        float r = AiLook.six() ? 14.0F : 4.0F;
        c.roundRect(x, top, IW, 76.0F, r, 0xFFFFFFFF);
        if (look == null) {
            AiIcon.CROSSHAIR.draw(c, x + 18.0F, top + 24.0F, 28.0F, AiLook.faint());
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.look_none", "Nothing in sight"), x + 66.0F, top + 14.0F, 18.0F, AiLook.ink());
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.look_none_sub", "Look at a block, up to 256 blocks away, then open Go to."),
                    x + 66.0F, top + 42.0F, 13.0F, AiLook.muted(), IW - 80.0F);
        } else {
            AiKit.item(ui, look.blockId(), x + 14.0F, top + 16.0F, 44.0F);
            AiKit.textFit(ui, AiLook.ui(), AiKit.itemName(look.blockId()), x + 72.0F, top + 14.0F, 18.0F, AiLook.ink(), IW - 86.0F);
            AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.look_sub", "{0} away · {1}", AiWords.distance(look.distance()),
                    AiWords.coords(look.block())), x + 72.0F, top + 42.0F, 13.0F, AiLook.muted(), IW - 86.0F);
        }

        float at = top + 96.0F;
        AiKit.sect(ui, AiWords.t("ai.goto.stop", "Stop"), x + 4.0F, at);
        at += 22.0F;
        String[] stops = {AiWords.t("ai.goto.on_it", "On it"), AiWords.t("ai.goto.next_to", "Next to it"), AiWords.t("ai.goto.facing", "Facing it")};
        st.stop = AiKit.seg(ui, "stop", x, at, stops, st.stop, 14.0F, look != null);
        at += 52.0F;
        at += AiKit.para(ui, AiWords.t("ai.goto.look_note", "Looking at nothing near? Jello takes the point where your look meets the ground, up to 256 blocks."),
                x + 4.0F, at, IW - 8.0F, 13.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui()) + 16.0F;
        c.roundRect(x, at, IW, 50.0F, r, 0xFFFFFFFF);
        float kw = AiKit.keycap(ui, "H", x + 14.0F, at + 12.0F);
        AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.goto.h_note", "In game, H does this without opening anything."),
                x + 26.0F + kw, at + 16.0F, 13.0F, AiLook.ink(), IW - 40.0F - kw);
    }

    // ------------------------------------------------------------------------------------------------ players

    private static void people(AiGoToScreen s, Ui6Context ui, float x, float top) {
        State st = s.sources;
        Ui6Canvas c = ui.canvas();
        AiKit.sect(ui, AiWords.t("ai.goto.players", "Players"), x + IN + 4.0F, top);
        List<Person> list = players(s.field.text().strip());
        float at = top + 22.0F;
        if (list.isEmpty()) {
            at += AiKit.para(ui, AiWords.t("ai.goto.no_players", "Nobody in sight. Party members show here when you’re in a party."),
                    x + IN + 4.0F, at + 6.0F, IW - 8.0F, 14.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui()) + 14.0F;
        }

        int max = Math.min(list.size(), 5);
        for (int i = 0; i < max; i++) {
            Person p = list.get(i);
            boolean on = p.name().equals(st.player);
            Ui6Input.State w = ui.input.widget(AiKit.part("person", i), x + IN, at, IW, ROW - 2.0F, true);
            float r = AiLook.six() ? 10.0F : 0.0F;
            if (on) {
                c.roundRect(x + IN, at, IW, ROW - 2.0F, r, AiLook.six() ? 0xFFE6F0FD : 0xFFE2EDF9);
            } else if (w.hovered()) {
                c.roundRect(x + IN, at, IW, ROW - 2.0F, r, 0x0C000000);
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            if (p.id() != null) {
                Heads.draw(c, p.id(), x + IN + 10.0F, at + 11.0F, 32.0F, 4.0F, p.inSight() ? 0xFFFFFFFF : 0xB3FFFFFF);
            }

            String dist = p.pos() == null ? "—" : (p.inSight() ? "" : "~")
                    + AiWords.distance(W2Services.distanceTo(p.pos(), p.dim(), true));
            float dw = ui.textMiddle(AiLook.ui(), dist, x + IN + IW - 12.0F, at + 27.0F, 14.0F, on ? AiLook.ink() : AiLook.muted(),
                    Ui6Canvas.Align.RIGHT);
            float tw = IW - 54.0F - dw - 24.0F;
            AiKit.textFit(ui, AiLook.ui(), p.name(), x + IN + 54.0F, at + 7.0F, 16.0F, AiLook.ink(), tw);
            AiKit.textFit(ui, AiLook.ui(), p.sub(), x + IN + 54.0F, at + 28.0F, 12.5F, AiLook.muted(), tw);
            if (w.clicked()) {
                st.player = p.name();
            }

            at += ROW;
        }

        at += 14.0F;
        AiKit.sect(ui, AiWords.t("ai.goto.then", "Then"), x + IN + 4.0F, at);
        at += 22.0F;
        String[] then = {AiWords.t("ai.goto.go_to_them", "Go to them"), AiWords.t("ai.goto.follow", "Follow")};
        st.follow = AiKit.seg(ui, "then", x + IN, at, then, st.follow ? 1 : 0, 14.0F, true) == 1;
        at += 48.0F;
        float kx = x + IN + 4.0F;
        kx += AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.keep", "Keep"), kx, at + 9.0F, 14.0F, AiLook.muted()) + 12.0F;
        st.keep = AiKit.stepper(ui, "keep", kx, at, st.keep, 1, 16, st.keep + " m");
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.keep_after", "away while following"), kx + 162.0F, at + 9.0F, 14.0F, AiLook.muted());
    }

    // ------------------------------------------------------------------------------------------------ blocks

    private static void blockGrid(AiGoToScreen s, Ui6Context ui, float x, float top) {
        State st = s.sources;
        Ui6Canvas c = ui.canvas();
        JelloAi ai = JelloAi.get();
        AiKit.sect(ui, AiWords.t("ai.goto.blocks", "Blocks · known or seen near you"), x + 4.0F, top);
        List<String> ids = blocks(s.field.text().strip());
        if (st.block == null && !ids.isEmpty() && !s.field.text().isBlank()) {
            st.block = ids.getFirst();
        }

        float tw = (IW - 20.0F) / 3.0F;
        float th = 102.0F;
        float at = top + 22.0F;
        int max = Math.min(ids.size(), 9);
        float r = AiLook.six() ? 14.0F : 4.0F;
        for (int i = 0; i < max; i++) {
            String id = ids.get(i);
            float bx = x + (i % 3) * (tw + 10.0F);
            float by = at + (i / 3) * (th + 10.0F);
            boolean on = id.equals(st.block);
            Ui6Input.State w = ui.input.widget(AiKit.part("block", i), bx, by, tw, th, true);
            c.roundRect(bx, by, tw, th, r, on ? 0xFFEFF6FF : w.hovered() ? 0xFFF6F8FA : 0xFFFFFFFF);
            if (on) {
                c.roundRect(bx, by, tw, th, r, 0, 2.0F, AiLook.accent());
            } else if (w.hovered()) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            String item = id.equals("minecraft:water") ? "minecraft:water_bucket" : id.equals("minecraft:lava") ? "minecraft:lava_bucket" : id;
            AiKit.item(ui, item, bx + tw / 2.0F - 20.0F, by + 12.0F, 40.0F);
            ui.textMiddle(AiLook.ui(), AiKit.itemName(id), bx + tw / 2.0F, by + 64.0F, 13.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
            ui.textMiddle(AiLook.ui(), knownWords(ai.known(id)), bx + tw / 2.0F, by + 82.0F, 11.5F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            if (w.clicked()) {
                st.block = id;
            }
        }

        if (ids.isEmpty()) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.no_block", "No block by that name."), x + 4.0F, at + 6.0F, 14.0F, AiLook.muted());
        }

        float below = at + ((max + 2) / 3) * (th + 10.0F) + 6.0F;
        AiKit.para(ui, AiWords.t("ai.goto.known_note", "Known: Jello saw it. Otherwise it searches as it walks (shown as “searching”)."),
                x + 4.0F, below, IW - 8.0F, 13.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
    }

    // ------------------------------------------------------------------------------------------------ direction

    private static void direction(AiGoToScreen s, Ui6Context ui, float x, float top) {
        State st = s.sources;
        Ui6Canvas c = ui.canvas();
        float cx = x + 90.0F;
        float cy = top + 90.0F;
        float rad = 78.0F;
        Ui6Input.State w = ui.input.widget("dial", cx - rad, cy - rad, rad * 2.0F, rad * 2.0F, true);
        if (w.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        if (w.pressed() || w.held() || w.pressedNow()) {
            float dx = ui.input.pointerX() - cx;
            float dy = ui.input.pointerY() - cy;
            if (dx * dx + dy * dy > 16.0F) {
                st.bearing = (float) ((Math.toDegrees(Math.atan2(dx, -dy)) % 360.0 + 360.0) % 360.0);
            }
        }

        c.shadow(cx - rad, cy - rad, rad * 2.0F, rad * 2.0F, rad, AiLook.cardShadow());
        c.circle(cx, cy, rad, 0xFFFFFFFF);
        for (int i = 0; i < 60; i++) {
            double a = Math.toRadians(i * 6.0);
            float in = i % 15 == 0 ? rad - 12.0F : rad - 7.0F;
            c.line(cx + (float) Math.sin(a) * in, cy - (float) Math.cos(a) * in, cx + (float) Math.sin(a) * (rad - 3.0F),
                    cy - (float) Math.cos(a) * (rad - 3.0F), 1.0F, 0x33000000);
        }

        String[] letters = {"N", "E", "S", "W"};
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 90.0);
            ui.textMiddle(AiLook.medium(), letters[i], cx + (float) Math.sin(a) * (rad - 26.0F), cy - (float) Math.cos(a) * (rad - 26.0F),
                    14.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
        }

        double b = Math.toRadians(st.bearing);
        float hx = cx + (float) Math.sin(b) * (rad - 10.0F);
        float hy = cy - (float) Math.cos(b) * (rad - 10.0F);
        c.triangle(cx, cy, cx + (float) Math.sin(b - 0.22) * (rad - 4.0F), cy - (float) Math.cos(b - 0.22) * (rad - 4.0F),
                cx + (float) Math.sin(b + 0.22) * (rad - 4.0F), cy - (float) Math.cos(b + 0.22) * (rad - 4.0F), 0.0F, AiLook.accent(0.16F));
        c.line(cx, cy, hx, hy, 3.0F, AiLook.accent());
        c.circle(cx, cy, 5.0F, AiLook.accent());
        c.circle(hx, hy, 10.0F, 0xFFFFFFFF);
        c.ring(hx, hy, 10.0F, 2.5F, AiLook.accent());
        float tx = x + 198.0F;
        AiKit.text(ui, AiLook.ui(), Math.round(st.bearing) % 360 + "°", tx, top + 28.0F, 30.0F, AiLook.ink());
        AiKit.para(ui, AiWords.t("ai.goto.dial_sub", "{0} · drag or use the arrow keys", GoToParse.compass(st.bearing).toLowerCase(Locale.ROOT)),
                tx, top + 70.0F, IW - 198.0F, 13.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        if (AiKit.button(ui, "face", tx, top + 112.0F, Btn.SEC, AiWords.t("ai.goto.where_face", "Where I face"), null, true, true)) {
            st.bearing = faceBearing();
        }

        float at = top + 196.0F;
        AiKit.sect(ui, AiWords.t("ai.goto.how_far", "How far"), x + 4.0F, at);
        at += 22.0F;
        String[] far = {AiWords.t("ai.goto.a_distance", "A distance"), AiWords.t("ai.goto.until_stopped", "Until I stop it"),
                AiWords.t("ai.goto.to_new_chunks", "To new chunks")};
        st.howFar = AiKit.seg(ui, "far", x, at, far, st.howFar, 14.0F, true);
        at += 48.0F;
        if (st.howFar == 0) {
            AiKit.field(ui, "distance", st.distance, x, at, 120.0F, 38.0F, "500", null);
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.blocks_then_stop", "blocks, then stop"), x + 132.0F, at + 10.0F, 14.0F, AiLook.muted());
        }
    }

    /** Arrow keys turn the dial 5° (Shift: 1°). */
    static void turn(AiGoToScreen s, int degrees) {
        s.sources.bearing = ((s.sources.bearing + degrees) % 360.0F + 360.0F) % 360.0F;
    }

    // ------------------------------------------------------------------------------------------------ map

    private static void mapSource(AiGoToScreen s, Ui6Context ui, float x, float top) {
        State st = s.sources;
        Ui6Canvas c = ui.canvas();
        float r = AiLook.six() ? 14.0F : 4.0F;
        c.roundRect(x, top, IW, 100.0F, r, 0xFFFFFFFF);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.goto.drop_pin", "Click the map to drop a pin"), x + 16.0F, top + 14.0F, 18.0F, AiLook.ink());
        String height = st.pin == null ? "" : st.pinKnown ? " (Y " + st.pin.getY() + ")" : "";
        AiKit.para(ui, AiWords.t("ai.goto.drop_pin_sub", "Drag the pin to move it; scroll to zoom. The height is filled from the map{0} and the pin can be saved as a place.",
                height), x + 16.0F, top + 44.0F, IW - 32.0F, 13.0F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
        AiKit.Flow flow = new AiKit.Flow(x, top + 116.0F, 10.0F);
        boolean has = st.pin != null;
        if (flow.button(ui, "save_pin", Btn.SEC, st.saved ? AiWords.t("ai.goto.saved", "Saved") : AiWords.t("ai.goto.save_place", "Save as place"),
                st.saved ? AiIcon.CHECK : AiIcon.PIN, true, has && !st.saved) && st.pin != null) {
            ResourceKey<Level> dim = dimension(st);
            String name = AiWords.t("ai.goto.pin_name", "Pin {0} {1}", st.pin.getX(), st.pin.getZ());
            W2Services.waypoints().add(Waypoint.create(name, st.pin, dim, AiLook.accent(), WaypointIcons.PIN, Waypoint.Type.MANUAL));
            st.saved = true;
        }

        if (flow.button(ui, "clear_pin", Btn.SEC, AiWords.t("ai.goto.clear_pin", "Clear pin"), null, true, has)) {
            st.pin = null;
            st.saved = false;
            s.field.setText("");
            st.typed = "";
            s.target = null;
        }
    }
}
