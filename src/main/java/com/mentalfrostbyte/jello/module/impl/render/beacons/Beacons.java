package com.mentalfrostbyte.jello.module.impl.render.beacons;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DCustom;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Beacons: a thin beam of light above each waypoint in the world, in the waypoint's colour, with a small glass tag
 * (name and distance) partway up. Looking at a beam for {@value #LOOK_MS} ms opens a card with the coordinates, a
 * walking estimate, "Go here" (Enter; guide mode in Jello Legit, where the pathing service runs guide only) and
 * "Hide beam" (Backspace or Delete). Off-screen waypoints can get an arrow tag at the screen edge.
 * <p>Waypoints come from W1's {@link WaypointStore}, read only: the waypoint's own "visible" flag hides it here too,
 * and "Hide beam" adds it to this module's "Hidden beams" list (remove a row there to show it again). The four type
 * filters are the Maps screen's layers. Beams closer than "Hide within" (horizontally) are hidden, so they never block
 * the view, and beams past "Max distance" (or the render distance, with "Render distance only") are not drawn.
 * <p>Drawing: {@link BeaconWorld} draws every beam in one batched world-pass draw (depth tested, so terrain hides
 * them like a beacon's beam) and projects the tag anchors; {@link BeaconHud} draws the tags, card and edge arrows
 * under the vanilla HUD. Both reuse their buffers, so a frame allocates nothing in this module.
 */
public class Beacons extends Module {
    /** How long you look at a beam before its card opens. */
    static final long LOOK_MS = 300;
    /** After looking away, the card stays this long (hand jitter). */
    private static final long LOOK_GRACE_MS = 250;
    private static final long MESSAGE_MS = 2500;

    private static boolean worldPassRegistered;
    private static @Nullable Beacons active;

    private final StringListSetting hiddenSetting;
    private final Set<UUID> hidden = new HashSet<>();
    private boolean hiddenDirty = true;

    /** This tick's beams, {@code beams[0..count)}; slots are reused. */
    Beam[] beams = new Beam[16];
    int count;

    // look card
    private @Nullable UUID lookedId;
    private long lookSince;
    private long lostSince;
    private long lastFrame;
    float cardAlpha;
    @Nullable Beam cardBeam;
    @Nullable String message;
    boolean messageError;
    long messageUntil;

    // counted by the HUD each frame (the dev harness reads them)
    int tagsShown;
    int arrowsShown;

    public Beacons() {
        super(ModuleCategory.RENDER, "Beacons", "A beam of light above each waypoint, with a card when you look at it");
        this.registerSetting(new BooleanSetting("Waypoints", "Beams for your waypoints", true));
        this.registerSetting(new BooleanSetting("Deaths", "Beams for death waypoints", true));
        this.registerSetting(new BooleanSetting("Portals", "Beams for portal waypoints", true));
        this.registerSetting(new BooleanSetting("Logouts", "Beams for logout waypoints", true));
        this.registerSetting(new NumberSetting<>("Hide within", "Beams closer than this (blocks) are hidden", 8.0F, 0.0F, 32.0F, 1.0F));
        this.registerSetting(new NumberSetting<>("Max distance", "Beams farther than this (blocks) are hidden", 2000.0F, 64.0F, 10000.0F, 64.0F));
        this.registerSetting(new BooleanSetting("Render distance only", "Only beams within your render distance", false));
        this.registerSetting(new BooleanSetting("Fade far tags", "Tags of far beams fade out toward Max distance", true));
        this.registerSetting(new BooleanSetting("Edge arrows", "Off-screen waypoints get an arrow at the screen edge", false));
        this.registerSetting(this.hiddenSetting = new StringListSetting("Hidden beams", "Beams you hid; remove a row to show it again"));
        this.hiddenSetting.addObserver(changed -> this.hiddenDirty = true);
        // Jello Atlas's markers (jello.atlas.hud) draw the beacons from this module's options, so drawWorld and
        // onRender2D below are not hooked up; they stay until they are removed.
    }

    @Override
    public void onDisable() {
        this.count = 0;
        this.lookedId = null;
        this.cardBeam = null;
        this.cardAlpha = 0.0F;
        this.message = null;
    }

    // ---- tick: this tick's beams ----

    @EventTarget
    public void onTick(EventUpdate event) {
        if (!this.isEnabled() || mc.player == null || mc.level == null) {
            this.count = 0;
            return;
        }
        active = this;
        if (this.hiddenDirty) {
            this.refreshHidden();
        }
        boolean manual = this.getBooleanValueFromSettingName("Waypoints");
        boolean deaths = this.getBooleanValueFromSettingName("Deaths");
        boolean portals = this.getBooleanValueFromSettingName("Portals");
        boolean logouts = this.getBooleanValueFromSettingName("Logouts");
        ResourceKey<Level> dimension = mc.level.dimension();
        List<Waypoint> all = WaypointStore.current().all();
        int n = 0;
        for (int i = 0; i < all.size(); i++) {
            Waypoint waypoint = all.get(i);
            boolean typeShown = switch (waypoint.type()) {
                case DEATH -> deaths;
                case PORTAL -> portals;
                case LOGOUT -> logouts;
                case MANUAL, STASH -> manual;
            };
            if (!typeShown || !waypoint.visible() || !waypoint.dim().equals(dimension) || this.hidden.contains(waypoint.id())) {
                continue;
            }
            if (n == this.beams.length) {
                this.beams = Arrays.copyOf(this.beams, n * 2);
            }
            Beam beam = this.beams[n];
            if (beam == null) {
                this.beams[n] = beam = new Beam();
            }
            beam.set(waypoint, waypoint.yKnown() ? waypoint.pos().getY() : surfaceY(waypoint.pos()));
            n++;
        }
        this.count = n;
    }

    /** Where an X/Z-only waypoint's beam starts: the surface when its chunk is loaded, else the legacy Y. */
    private static int surfaceY(BlockPos pos) {
        if (mc.level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false) == null) {
            return WaypointStore.LEGACY_Y;
        }
        return mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
    }

    private void refreshHidden() {
        this.hiddenDirty = false;
        this.hidden.clear();
        for (String entry : this.hiddenSetting.getCurrentValue()) {
            UUID id = hiddenId(entry);
            if (id != null) {
                this.hidden.add(id);
            }
        }
    }

    /** A "Hidden beams" row is "name #uuid"; the name is only there to read. */
    private static @Nullable UUID hiddenId(String entry) {
        try {
            return UUID.fromString(entry.substring(entry.lastIndexOf('#') + 1).trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---- drawing ----

    private static void drawWorld() {
        Beacons module = active;
        if (module == null || !module.isEnabled()) {
            return;
        }
        if (module.count > 0) {
            BeaconWorld.draw(module);
        } else {
            module.updateLook(null);
        }
    }

    public void onRender2D(EventRender2DCustom event) {
        // the HUD keeps drawing under open screens; tags and edge arrows would show through see-through panels (Jello Maps)
        if (this.isEnabled() && (mc.gui.screen() == null || mc.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen)) {
            BeaconHud.draw(this);
        }
    }

    float hideWithin() {
        return this.getNumberValueBySettingName("Hide within");
    }

    float maxDistance() {
        return this.getNumberValueBySettingName("Max distance");
    }

    boolean renderDistanceOnly() {
        return this.getBooleanValueFromSettingName("Render distance only");
    }

    boolean fadeFarTags() {
        return this.getBooleanValueFromSettingName("Fade far tags");
    }

    boolean edgeArrows() {
        return this.getBooleanValueFromSettingName("Edge arrows");
    }

    // ---- look card ----

    /**
     * From the world pass, with this frame's look: {@code looked} is the beam within a few degrees of the crosshair
     * (null for none). The card opens after {@link #LOOK_MS} on the same beam and fades in and out.
     */
    void updateLook(@Nullable Beam looked) {
        long now = SigmaClock.millis();
        if (looked != null) {
            if (!looked.waypoint.id().equals(this.lookedId)) {
                this.lookedId = looked.waypoint.id();
                this.lookSince = now;
            }
            this.lostSince = 0L;
        } else if (this.lookedId != null) {
            if (this.lostSince == 0L) {
                this.lostSince = now;
            } else if (now - this.lostSince > LOOK_GRACE_MS) {
                this.lookedId = null;
            }
        }
        Beam beam = this.lookedId == null ? null : this.beamOf(this.lookedId);
        boolean open = beam != null && now - this.lookSince >= LOOK_MS;
        if (open) {
            this.cardBeam = beam;
        }
        float step = this.lastFrame == 0L ? 0.0F : Math.min(100L, now - this.lastFrame) / 140.0F;
        this.lastFrame = now;
        this.cardAlpha = Math.max(0.0F, Math.min(1.0F, this.cardAlpha + (open ? step : -step)));
        if (this.cardAlpha <= 0.0F || (this.cardBeam != null && this.beamOf(this.cardBeam.waypoint.id()) == null)) {
            this.cardBeam = null;
            this.cardAlpha = 0.0F;
        }
    }

    /** The slot drawing {@code id} this tick, or null. */
    private @Nullable Beam beamOf(UUID id) {
        for (int i = 0; i < this.count; i++) {
            if (this.beams[i].waypoint.id().equals(id) && this.beams[i].alpha > 0.0F) {
                return this.beams[i];
            }
        }
        return null;
    }

    /** The card's action label: Stop while it is the goal, "Go back" for a death, else Go here (Guide me here without Baritone). */
    static String goLabel(Waypoint waypoint) {
        if (W2Services.isActiveGoal(waypoint)) {
            return JelloText.t("modtext.beacons.stop", "Stop");
        }
        if (waypoint.type() == Waypoint.Type.DEATH) {
            return JelloText.t("modtext.beacons.goBack", "Go back");
        }
        return W2Services.hasBaritone() ? JelloText.t("modtext.beacons.goHere", "Go here") : JelloText.t("modtext.beacons.guideHere", "Guide me here");
    }

    /** Enter: Go here (or Stop); Backspace or Delete: Hide beam. Only while the card is open and no screen is. */
    @EventTarget
    public void onKey(EventKeyPress event) {
        Beam beam = this.cardBeam;
        if (!this.isEnabled() || beam == null || this.cardAlpha < 0.6F || event.isPressed() || event.getBlockPos() != null
                || mc.gui.screen() != null) {
            return;
        }
        int key = event.getKey();
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            this.goTo(beam.waypoint);
            event.setCancelled(true);
        } else if (key == GLFW.GLFW_KEY_BACKSPACE || key == GLFW.GLFW_KEY_DELETE) {
            this.hide(beam.waypoint);
            event.setCancelled(true);
        }
    }

    /** W2's Goto (PathingService.goTo; W1's Go back for a death), or Stop when it is already the goal. */
    private void goTo(Waypoint waypoint) {
        boolean wasGoal = W2Services.isActiveGoal(waypoint);
        String failure = W2Services.gotoOrStop(waypoint);
        this.messageError = failure != null;
        this.message = failure != null ? failure
                : wasGoal ? JelloText.t("modtext.beacons.stopped", "Stopped")
                : W2Services.hasBaritone() ? JelloText.t("modtext.beacons.goingTo", "Going to {0}", waypoint.name()) : JelloText.t("modtext.beacons.followArrow", "Follow the arrow to {0}", waypoint.name());
        this.messageUntil = SigmaClock.millis() + MESSAGE_MS;
    }

    /** Adds the waypoint to "Hidden beams"; its beam and card go at once. */
    private void hide(Waypoint waypoint) {
        List<String> rows = new ArrayList<>(this.hiddenSetting.getCurrentValue());
        rows.add(waypoint.name().replace('#', ' ') + " #" + waypoint.id());
        this.hiddenSetting.setCurrentValue(rows);
        this.hidden.add(waypoint.id());
        this.lookedId = null;
        this.cardBeam = null;
        this.cardAlpha = 0.0F;
        // drop its slot now (the next tick would anyway), keeping the slot object for reuse
        for (int i = 0; i < this.count; i++) {
            if (this.beams[i].waypoint.id().equals(waypoint.id())) {
                Beam gone = this.beams[i];
                System.arraycopy(this.beams, i + 1, this.beams, i, this.count - i - 1);
                this.beams[--this.count] = gone;
                break;
            }
        }
    }

    /** "Hide beam" from the Atlas look card. */
    public void hideBeam(Waypoint waypoint) {
        this.hide(waypoint);
    }

    // ---- for the dev harness ----

    /** The open card's waypoint name, or null. */
    public @Nullable String cardName() {
        return this.cardBeam == null || this.cardAlpha < 1.0F ? null : this.cardBeam.waypoint.name();
    }

    public int tagsShown() {
        return this.tagsShown;
    }

    public int arrowsShown() {
        return this.arrowsShown;
    }

    public boolean isHidden(UUID id) {
        return this.hidden.contains(id);
    }

    public @Nullable String message() {
        return this.message != null && SigmaClock.millis() < this.messageUntil ? this.message : null;
    }
}
