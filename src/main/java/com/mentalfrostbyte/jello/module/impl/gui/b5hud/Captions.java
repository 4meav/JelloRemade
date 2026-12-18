package com.mentalfrostbyte.jello.module.impl.gui.b5hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.gui.legit.LegitHud;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Captions (beta 5, board 01): the game's sound subtitles in the Jello 5 HUD look, bigger and clearer, a coloured dot per
 * kind of sound and filters by kind. It keeps vanilla's detail: an arrow to the left or right when the sound is out of
 * view. In Jello mode (board 01b) the arrows become a small ring with a notch toward the sound in one of 8 directions,
 * and the distance shows on the right. While it is on, vanilla's own subtitles are not drawn (mixin
 * {@code b5hud.SubtitleOverlayMixin}); the module listens to the sound manager itself, so the vanilla "Show Subtitles"
 * option is not needed.
 */
public class Captions extends Module {
    static final String PLAYERS = "Players";
    static final String COMBAT = "Combat";
    static final String BLOCKS = "Blocks";
    static final String MOBS = "Mobs";
    static final String AMBIENT = "Ambient";
    static final String OTHER = "Other";
    static final String LINES = "Lines";
    static final String BACKGROUND = "Background";

    private static final long DISPLAY_MS = 3000L;
    private static final int WIDTH = 360;
    private static final int ROW = 30;
    private static final int GAP = 3;
    private static final int HEADER = 22;

    /** What a caption is about; the dot's colour and the filter it belongs to. */
    enum Kind {
        PLAYERS(Captions.PLAYERS, 0xFFFEFEFE),
        COMBAT(Captions.COMBAT, 0xFFFF5555),
        BLOCKS(Captions.BLOCKS, 0xFF72C95C),
        MOBS(Captions.MOBS, 0xFFFFAA55),
        AMBIENT(Captions.AMBIENT, 0xFF3B99FD),
        OTHER(Captions.OTHER, 0xFFB0B0B0);

        final String setting;
        final int color;

        Kind(String setting, int color) {
            this.setting = setting;
            this.color = color;
        }
    }

    /** Which side of the view a sound is on: vanilla's arrows. */
    enum Side {
        NONE,
        LEFT,
        RIGHT
    }

    /** One caption on screen: the text, its kind, and where and when it was last heard. */
    static final class Line {
        final Component text;
        final Kind kind;
        final float range;
        final boolean looping;
        Vec3 at;
        long heardAt;

        Line(Component text, Kind kind, float range, boolean looping, Vec3 at, long heardAt) {
            this.text = text;
            this.kind = kind;
            this.range = range;
            this.looping = looping;
            this.at = at;
            this.heardAt = heardAt;
        }
    }

    private final Feed feed = new Feed();
    private boolean listening;

    public Captions() {
        super(ModuleCategory.GUI, "Captions", "Sound subtitles in the Jello look, with a colour per kind and filters");
        this.registerSetting(new BooleanSetting(PLAYERS, "Footsteps, eating, your own sounds", true));
        this.registerSetting(new BooleanSetting(COMBAT, "Hits, arrows, explosions and hostile mobs", true));
        this.registerSetting(new BooleanSetting(BLOCKS, "Doors, chests, blocks placed and broken", true));
        this.registerSetting(new BooleanSetting(MOBS, "Animals and other friendly mobs", true));
        this.registerSetting(new BooleanSetting(AMBIENT, "Water, rain, caves and weather", true));
        this.registerSetting(new BooleanSetting(OTHER, "Music, note blocks and anything else", true));
        this.registerSetting(new NumberSetting(LINES, "How many captions show at once", 6.0F, 2.0F, 12.0F, 1.0F));
        this.registerSetting(new BooleanSetting(BACKGROUND, "Draw the translucent row behind each caption", true));
        HudRegistry.register(new Panel(this));
    }

    @Override
    public void onEnable() {
        super.onEnable();
        this.listen(true);
    }

    @Override
    public void onDisable() {
        this.listen(false);
        this.feed.lines.clear();
        super.onDisable();
    }

    @EventTarget
    public void onWorld(EventLoadWorld event) {
        this.feed.lines.clear();
    }

    private void listen(boolean on) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() == null || on == this.listening) {
            return;
        }
        if (on) {
            mc.getSoundManager().addListener(this.feed);
        } else {
            mc.getSoundManager().removeListener(this.feed);
        }
        this.listening = on;
    }

    /** True while Captions draws instead of vanilla's subtitle box. */
    public static boolean replacesVanilla() {
        Client client = Client.getInstance();
        Captions captions = client == null ? null : client.getModule(Captions.class);
        return captions != null && LegitHud.live(captions);
    }

    boolean shows(Kind kind) {
        return this.getBooleanValueFromSettingName(kind.setting);
    }

    /** The kind of a sound: by its category, with weapons and hits counted as combat. */
    static Kind kindOf(SoundSource source, @Nullable Identifier id) {
        String path = id == null ? "" : id.getPath();
        if (path.contains("hurt") || path.contains("attack") || path.contains("arrow") || path.contains("crossbow")
                || path.contains("trident") || path.contains("explode") || path.contains("end_crystal")
                || path.contains("shield") || path.contains("totem") || path.contains("mace")) {
            return Kind.COMBAT;
        }
        return switch (source) {
            case PLAYERS -> Kind.PLAYERS;
            case HOSTILE -> Kind.COMBAT;
            case BLOCKS -> Kind.BLOCKS;
            case NEUTRAL -> Kind.MOBS;
            case AMBIENT, WEATHER -> Kind.AMBIENT;
            default -> Kind.OTHER;
        };
    }

    /**
     * Vanilla's rule: a sound in front of you (forward > 0.5) has no arrow; otherwise the arrow points to the side it is
     * on. {@code delta} is the unit vector from the listener to the sound.
     */
    static Side sideOf(Vec3 delta, Vec3 forward, Vec3 right) {
        if (forward.dot(delta) > 0.5) {
            return Side.NONE;
        }
        double rightness = right.dot(delta);
        return rightness > 0.0 ? Side.RIGHT : rightness < 0.0 ? Side.LEFT : Side.NONE;
    }

    /**
     * Where a sound is from where you look, in one of 8 directions: 0 ahead, 45 ahead-right, 90 right, ... 315
     * ahead-left (board 01b). {@code delta} is the vector from the listener to the sound; up and down are ignored, and a
     * sound straight above or below counts as ahead.
     */
    static int directionOf(Vec3 delta, Vec3 forward, Vec3 right) {
        double ahead = forward.dot(delta);
        double side = right.dot(delta);
        if (Math.abs(ahead) < 1.0E-6 && Math.abs(side) < 1.0E-6) {
            return 0;
        }
        double degrees = Math.toDegrees(Math.atan2(side, ahead));
        return Math.floorMod((int) Math.round(degrees / 45.0) * 45, 360);
    }

    /** True while the lines show the ring and the distance: Jello mode. Jello Legit keeps vanilla's arrows. */
    static boolean ring() {
        Client client = Client.getInstance();
        return client != null && client.clientMode == ClientMode.JELLO;
    }

    /** How bright a line is, as vanilla: full when heard, down to 30 % at the end of its time. Looping sounds hold 0.5 s. */
    static float brightness(long age, boolean looping, double timeScale) {
        long hold = looping ? 500L : 0L;
        double span = (DISPLAY_MS - hold) * timeScale;
        float t = span <= 0.0 ? 1.0F : (float) Math.max(0L, age - hold) / (float) span;
        return 1.0F - 0.7F * Math.max(0.0F, Math.min(1.0F, t));
    }

    /** The header's right side: the kinds being shown, or "All". */
    String filterSummary() {
        List<String> on = new ArrayList<>();
        int all = 0;
        for (Kind kind : Kind.values()) {
            all++;
            if (this.shows(kind)) {
                on.add(JelloText.t("b5hud.captions.kind." + kind.name().toLowerCase(Locale.ROOT), kind.setting));
            }
        }
        if (on.size() == all) {
            return JelloText.t("b5hud.captions.all", "All sounds");
        }
        if (on.size() > 3) {
            return String.join(" · ", on.subList(0, 3)) + " +" + (on.size() - 3);
        }
        return String.join(" · ", on);
    }

    /** A caption ready to draw; {@code direction} and {@code metres} are for the ring (board 01b). */
    record Shown(String text, Kind kind, Side side, int direction, int metres, float brightness) {
    }

    /** The captions to draw now, newest at the bottom, and drops the ones that have run out. */
    List<Shown> shown() {
        Minecraft mc = Minecraft.getInstance();
        List<Shown> out = new ArrayList<>();
        if (mc.getSoundManager() == null) {
            return out;
        }
        ListenerTransform listener = mc.getSoundManager().getListenerTransform();
        Vec3 position = listener.position();
        double scale = mc.options.notificationDisplayTime().get();
        long now = Util.getMillis();
        this.feed.lines.removeIf(line -> now - line.heardAt > DISPLAY_MS * scale);
        int max = (int) this.getNumberValueBySettingName(LINES);
        for (Line line : this.feed.lines) {
            if (!this.shows(line.kind) || !Float.isInfinite(line.range) && !position.closerThan(line.at, line.range)) {
                continue;
            }
            Vec3 delta = line.at.subtract(position);
            boolean here = delta.lengthSqr() < 1.0E-6;
            Side side = here ? Side.NONE : sideOf(delta.normalize(), listener.forward(), listener.right());
            int direction = here ? 0 : directionOf(delta, listener.forward(), listener.right());
            out.add(new Shown(line.text.getString(), line.kind, side, direction, (int) Math.round(delta.length()),
                    brightness(now - line.heardAt, line.looping, scale)));
        }
        if (out.size() > max) {
            out = new ArrayList<>(out.subList(out.size() - max, out.size()));
        }
        return out;
    }

    /** Collects subtitles from the sound manager, one line per text, as vanilla does. */
    private static final class Feed implements SoundEventListener {
        final List<Line> lines = new ArrayList<>();

        @Override
        public void onPlaySound(SoundInstance sound, WeighedSoundEvents events, float range, boolean unused) {
            Component text = events.getSubtitle();
            if (text == null) {
                return;
            }
            Vec3 at = new Vec3(sound.getX(), sound.getY(), sound.getZ());
            long now = Util.getMillis();
            for (Line line : this.lines) {
                if (line.text.equals(text)) {
                    line.at = at;
                    line.heardAt = now;
                    this.lines.remove(line);
                    this.lines.add(line);
                    return;
                }
            }
            this.lines.add(new Line(text, kindOf(sound.getSource(), sound.getIdentifier()), range, sound.isLooping(), at, now));
            if (this.lines.size() > 32) {
                this.lines.removeFirst();
            }
        }
    }

    private static List<Shown> sample() {
        return List.of(
            new Shown(JelloText.t("modtext.captions.sampleArrow", "Arrow shot"), Kind.COMBAT, Side.LEFT, 225, 9, 1.0F),
            new Shown(JelloText.t("modtext.captions.sampleCrystal", "End crystal hums"), Kind.COMBAT, Side.RIGHT, 90, 14, 1.0F),
            new Shown(JelloText.t("modtext.captions.sampleFootsteps", "Footsteps"), Kind.PLAYERS, Side.LEFT, 180, 3, 1.0F),
            new Shown(JelloText.t("modtext.captions.sampleChest", "Chest opens"), Kind.BLOCKS, Side.RIGHT, 45, 6, 0.75F),
            new Shown(JelloText.t("modtext.captions.sampleWater", "Water flows"), Kind.AMBIENT, Side.LEFT, 270, 11, 0.5F));
    }

    /** The panel at the bottom right: a header, then one row per caption. */
    private static final class Panel implements SigmaHudElement {
        private final Captions owner;

        Panel(Captions owner) {
            this.owner = owner;
        }

        @Override
        public String id() {
            return "b5.captions";
        }

        @Override
        public String displayName() {
            return "Captions";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_RIGHT;
        }

        @Override
        public int defaultOffsetX() {
            return 18;
        }

        /** Above the hotbar's height, where vanilla's subtitles sit, at the board's real size. */
        @Override
        public int defaultOffsetY() {
            return 268;
        }

        @Override
        public boolean isVisible() {
            return LegitHud.live(this.owner);
        }

        @Override
        public boolean hideInDebug() {
            return false;
        }

        private static int height(int rows) {
            return HEADER + rows * (ROW + GAP);
        }

        @Override
        public Size size() {
            List<Shown> shown = this.owner.shown();
            return new Size(WIDTH, height(Math.max(1, shown.isEmpty() ? sample().size() : shown.size())));
        }

        @Override
        public void render(float partialTicks) {
            List<Shown> shown = this.owner.shown();
            if (shown.isEmpty()) {
                if (LegitHud.editing()) {
                    this.draw(sample());
                }
                return;
            }
            this.draw(shown);
        }

        @Override
        public void renderPreview(float partialTicks) {
            this.draw(sample());
        }

        private void draw(List<Shown> shown) {
            Size size = this.size();
            HudUx.frame(() -> {
                // rows hang from the bottom, so a new caption pushes the older ones up
                float top = size.height() - height(shown.size());
                HudUx.text(HudUx.LIGHT14, 2, top + 2, JelloText.t("b5hud.captions.title", "Captions"), 0xBFFFFFFF);
                String filters = this.owner.filterSummary();
                HudUx.text(HudUx.LIGHT14, WIDTH - 2 - HudUx.width(HudUx.LIGHT14, filters), top + 2, filters, 0xBFFFFFFF);
                float y = top + HEADER;
                boolean background = this.owner.getBooleanValueFromSettingName(BACKGROUND);
                boolean ring = ring();
                for (Shown line : shown) {
                    y += GAP;
                    float alpha = line.brightness();
                    if (background) {
                        HudUx.rect(0, y, WIDTH, ROW, HudUx.alpha(0x6B121212, alpha));
                    }
                    int white = HudUx.alpha(0xFFFFFFFF, alpha);
                    float x = 12 + 22;
                    float textRight = WIDTH - 34;
                    if (ring) {
                        drawRing(12 + 11, y + ROW / 2.0F, line.direction(), alpha);
                        x += 6;
                        String metres = JelloText.t("b5hud.captions.metres", "{0} m", line.metres());
                        float metresY = y + (ROW - HudUx.height(HudUx.LIGHT14)) / 2.0F;
                        HudUx.text(HudUx.LIGHT14, WIDTH - 12 - HudUx.width(HudUx.LIGHT14, metres), metresY, metres,
                                HudUx.alpha(0xB8FFFFFF, alpha));
                        textRight = WIDTH - 12 - 48;
                    } else if (line.side() == Side.LEFT) {
                        HudUx.convex(new float[]{14, y + 9, 14, y + 21, 5, y + 15}, white);
                    } else if (line.side() == Side.RIGHT) {
                        HudUx.convex(new float[]{WIDTH - 14, y + 9, WIDTH - 5, y + 15, WIDTH - 14, y + 21}, white);
                    }
                    HudUx.circle(x + 4, y + ROW / 2.0F, 4, HudUx.alpha(line.kind().color, alpha));
                    x += 8 + 10;
                    float textY = y + (ROW - HudUx.height(HudUx.LIGHT18)) / 2.0F;
                    HudUx.textFit(HudUx.LIGHT18, x, textY, line.text(), (int) (textRight - x), white);
                    y += ROW;
                }
            });
        }

        /**
         * Board 01b's ring, 22 px: a thin circle of radius 8 with 8 faint marks, and a white notch pointing at
         * {@code direction} (0 up = ahead, clockwise).
         */
        private static void drawRing(float cx, float cy, int direction, float alpha) {
            float r = 8.0F;
            HudUx.arc(cx, cy, r, 1.5F, 0.0F, 360.0F, HudUx.alpha(0x8CFFFFFF, alpha));
            for (int i = 0; i < 8; i++) {
                double b = i * Math.PI / 4.0;
                HudUx.circle(cx + (float) Math.cos(b) * r, cy + (float) Math.sin(b) * r, 0.9F, HudUx.alpha(0x73FFFFFF, alpha));
            }
            double a = Math.toRadians(direction - 90);
            float tip = r + 2.5F;
            float base = r - 3.5F;
            HudUx.convex(new float[]{
                    cx + (float) (Math.cos(a) * tip), cy + (float) (Math.sin(a) * tip),
                    cx + (float) (Math.cos(a + 0.5) * base), cy + (float) (Math.sin(a + 0.5) * base),
                    cx + (float) (Math.cos(a - 0.5) * base), cy + (float) (Math.sin(a - 0.5) * base)
            }, HudUx.alpha(0xFFFFFFFF, alpha));
        }
    }
}
