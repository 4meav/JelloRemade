package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.ElytraSettings;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.command.impl.b5elytra.FlyCommand;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.gui.impl.others.ChatUtil;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.ElytraReplace;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.movement.ElytraFly;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ButtonSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Elytra Autopilot (Jello only): flies you with your elytra to coordinates or a waypoint and lands you there without
 * fall damage. It uses only what a player has: where you look, jump to open the wings, and plain rockets from the
 * offhand or hotbar. {@link FlightPilot} decides, from the chunks your client has loaded ({@link WorldTerrain}); this
 * module feeds it the game each tick and does what it says.
 *
 * <p>Start it by turning it on (the Target setting) or with {@code .fly}. Sneak to take over. ElytraFly is paused for
 * the trip and comes back on after; ElytraReplace is left to do its job.
 */
public class ElytraAutopilot extends Module {
    public static final String NAME = "Elytra Autopilot";
    /** Swap a spare in this many uses before the landing threshold. */
    private static final int SWAP_MARGIN = 10;
    /** Closer than this the trip isn't worth a flight. */
    private static final int ALREADY_THERE = 16;
    /** The Nether roof's top, where flying "above the roof" starts. */
    private static final int NETHER_ROOF = 128;
    /** The Nether mode that flies under the roof too ({@link ElytraSettings.Nether#INSIDE_TOO}). */
    private static final String INSIDE_TOO = "Inside too";
    /** How long the view takes to level out after touchdown. */
    private static final long LEVEL_MS = 500L;
    /** Out of the water this long (not just bobbing clear of it at the surface) ends keeping you afloat. */
    private static final int DRY_TICKS = 20;
    /** After a touchdown on land, a slide into water this soon after still keeps you afloat. */
    private static final int WATCH_TICKS = 100;

    private final InputSetting target;
    private final NumberSetting<Float> cruiseHeight;
    private final BooleanSetting fireworks;
    private final NumberSetting<Float> keepSpare;
    private final BooleanSetting swapSpare;
    private final NumberSetting<Float> landBelow;
    private final ModeSetting nether;
    private final PanelSettings settings;

    /** Where {@link #start} asked to go; used by the next {@link #onEnable()} instead of the Target setting. */
    private @Nullable Destination pending;
    private @Nullable Flight flight;
    /** After touchdown: the view levels out, and after a water landing the player is kept at the surface. */
    private @Nullable Settle settle;
    /** The flight for drawing, rebuilt each tick ({@link ElytraFlight#view()}). */
    private FlightView view = FlightView.NONE;
    /** The sky ribbon's course for {@link #view}, made once a tick; null when nothing flies. */
    private SkyRibbon.@Nullable Plan ribbon;

    /**
     * Where to fly: the column {@code (x, z)}, named {@code label} for messages. {@code y}, when known, picks the floor
     * under the Nether roof; under open sky the landing finds the ground.
     */
    public record Destination(double x, double y, double z, String label) {
        public Destination(double x, double z, String label) {
            this(x, Double.NaN, z, label);
        }
    }

    /** One trip. */
    private static final class Flight {
        final FlightPilot pilot;
        final TerrainView terrain;
        /** Under the Nether roof: the blocks {@link CavePilot} flies between; else null. */
        final @Nullable CaveWorld cave;
        final Destination to;
        /** The world the trip started in: another one (a dimension change, a new server) ends it. */
        final ClientLevel level;
        final boolean pausedElytraFly;
        /** The look the pilot asked for this tick and the last, for the per-frame turn in between. */
        float yaw;
        float pitch;
        float lastYaw;
        float lastPitch;
        boolean jump;
        FlightPilot.Note shownNote = FlightPilot.Note.NONE;
        boolean toldOutOfRockets;
        final RoughRockets.Tracker rough = new RoughRockets.Tracker();
        boolean toldWaiting;
        /** Someone else (Jello AI) says how this flight ended: no notification or chat line for it here. */
        boolean quietEnding;
        /** Stopped mid-air: landing at the nearest safe spot, then the module turns off. */
        boolean stopping;

        Flight(FlightPilot pilot, @Nullable CaveWorld cave, ClientLevel level, Destination to, boolean pausedElytraFly, float yaw, float pitch) {
            this.pilot = pilot;
            this.cave = cave;
            this.terrain = cave != null ? cave : new WorldTerrain(level);
            this.level = level;
            this.to = to;
            this.pausedElytraFly = pausedElytraFly;
            this.yaw = this.lastYaw = yaw;
            this.pitch = this.lastPitch = pitch;
        }
    }

    /**
     * The moments after touchdown, with the module still on: the view eases from the landing pitch to level (a mouse
     * turn cancels it), and in water jump is held so you stay at the surface until you press a movement key, jump or
     * sneak. The module turns off when both are over.
     */
    private static final class Settle {
        final ClientLevel level;
        boolean afloat;
        /** Ticks in a row out of the water. */
        int dryTicks;
        boolean levelling = true;
        /** Landed on land and not yet at rest: a slide or fall into water turns {@link #afloat} on. */
        boolean watching;
        int ticks;
        final float fromPitch;
        final long start = Util.getMillis();
        /** The look this module set last, to tell a mouse turn from its own. */
        float setPitch;
        float setYaw;

        Settle(ClientLevel level, boolean afloat, float pitch, float yaw) {
            this.level = level;
            this.afloat = afloat;
            this.watching = !afloat;
            this.fromPitch = this.setPitch = pitch;
            this.setYaw = yaw;
        }
    }

    public ElytraAutopilot() {
        super(ModuleCategory.MOVEMENT, NAME, JelloText.t("elytra.desc", "Flies you to a place with your elytra and lands you safely"));
        this.registerSetting(this.target = new InputSetting("Target",
                JelloText.t("elytra.setting.target", "Where to fly: x z, x y z or a waypoint name"), ""));
        this.registerSetting(new ButtonSetting("Pick waypoint",
                JelloText.t("elytra.setting.pick", "Puts the next waypoint of this dimension in Target"),
                JelloText.t("elytra.setting.pick.button", "Next waypoint"), this::pickWaypoint));
        this.registerSetting(this.cruiseHeight = new NumberSetting<>("Cruise height",
                JelloText.t("elytra.setting.cruise", "Blocks above the highest ground ahead"), ElytraSettings.CRUISE_HEIGHT.byDefault(),
                ElytraSettings.CRUISE_HEIGHT.min(), ElytraSettings.CRUISE_HEIGHT.max(), ElytraSettings.CRUISE_HEIGHT.step()));
        this.registerSetting(this.fireworks = new BooleanSetting("Allow fireworks",
                JelloText.t("elytra.setting.fireworks", "Climb and keep speed with plain rockets from your offhand or hotbar"),
                ElytraSettings.ALLOW_FIREWORKS));
        this.registerSetting(this.keepSpare = new NumberSetting<>("Keep spare",
                JelloText.t("elytra.setting.spare", "Rockets kept back for pulling up and emergencies"), ElytraSettings.KEEP_SPARE.byDefault(),
                ElytraSettings.KEEP_SPARE.min(), ElytraSettings.KEEP_SPARE.max(), ElytraSettings.KEEP_SPARE.step()));
        this.registerSetting(this.swapSpare = new BooleanSetting("Swap spare elytra",
                JelloText.t("elytra.setting.swap", "Puts on a fresher elytra from your inventory before landing for wear"),
                ElytraSettings.SWAP_SPARE_ELYTRA));
        this.registerSetting(this.landBelow = new NumberSetting<>("Land below",
                JelloText.t("elytra.setting.land", "Lands when the elytra has this many seconds of gliding left"), ElytraSettings.LAND_BELOW.byDefault(),
                ElytraSettings.LAND_BELOW.min(), ElytraSettings.LAND_BELOW.max(), ElytraSettings.LAND_BELOW.step()));
        this.registerSetting(this.nether = new ModeSetting("Nether",
                JelloText.t("elytra.setting.nether", "Under the Nether roof there is no open sky to fly in"), ElytraSettings.NETHER.ordinal(),
                "Refuse", "Above roof only", INSIDE_TOO));
        // the same six for the Elytra section of Jello AI Settings (the modes above are ElytraSettings.Nether's, in order)
        this.settings = new PanelSettings(this.cruiseHeight, this.fireworks, this.keepSpare, this.swapSpare, this.landBelow,
                this.nether);
        registerCommand();
        HudRegistry.register(new FlightCard(this));
        SkyRibbon.install(this);
        // "Fly there" on Jello AI's Go to; the adapter finds this module on each call, so one install is enough
        ElytraFlight.install(AutopilotFlight.INSTANCE);
    }

    /** {@code .fly} lives with this module, registered once per session from here (CommandManager stays untouched). */
    private static void registerCommand() {
        CommandManager commands = Client.getInstance().commandManager;
        if (commands != null && commands.commands.stream().noneMatch(command -> command instanceof FlyCommand)) {
            commands.register(new FlyCommand());
        }
    }

    /** The six flight settings for {@link ElytraFlight#settings()}. */
    ElytraSettings settings() {
        return this.settings;
    }

    // ---- starting and stopping ------------------------------------------------------------------------------------

    /**
     * Flies to {@code to}: turns the module on (or changes course mid-flight). Returns the reason when it can't go;
     * that reason has been shown already.
     */
    public @Nullable String start(Destination to) {
        return this.start(to, false);
    }

    /** {@link #start(Destination)}; {@code quietEnding}: don't announce how the flight ended (see {@link Flight#quietEnding}). */
    public @Nullable String start(Destination to, boolean quietEnding) {
        this.quietNext = quietEnding;
        try {
            return this.startFlight(to);
        } finally {
            this.quietNext = false;
        }
    }

    /** The quiet-ending choice for the flight {@link #begin} makes next; false unless {@link #start} set it. */
    private boolean quietNext;

    private @Nullable String startFlight(Destination to) {
        Flight current = this.flight;
        LocalPlayer player = mc.player;
        if (current != null && player != null) {
            // a new course mid-flight
            String why = this.preflight(player, to);
            if (why != null) {
                this.tell(why);
                return why;
            }
            this.begin(player, to, current.pausedElytraFly);
            return null;
        }
        if (this.settle != null) {
            // still levelling out or afloat from the last trip: that ends, the new trip starts from scratch
            this.setState(false);
        }
        this.pending = to;
        this.setEnabled(true);
        String why = this.lastRefusal;
        return this.isEnabled() ? null : why != null ? why : JelloText.t("elytra.refuse.other", "Elytra Autopilot didn't start");
    }

    private @Nullable String lastRefusal;
    /** How the last flight ended; null while one flies. */
    private ElytraFlight.@Nullable Ending lastEnding;
    /** Flights started this session: {@link ElytraFlight#flightNumber()}. */
    private long flights;

    long flightNumber() {
        return this.flights;
    }

    /** How the last flight ended, for {@link ElytraFlight#lastEnding()}. */
    ElytraFlight.@Nullable Ending lastEnding() {
        return this.flight == null || this.flight.stopping ? this.lastEnding : null;
    }

    /** Records how the flight now ending ended, unless a reason was recorded already. */
    private void ending(ElytraFlight.Ending.Outcome outcome, String message) {
        Flight flight = this.flight;
        if (flight != null && this.lastEnding == null) {
            LocalPlayer player = mc.player;
            double left = player != null && mc.level == flight.level
                    ? Math.hypot(flight.to.x() - player.getX(), flight.to.z() - player.getZ())
                    : this.view.distanceLeft();
            this.lastEnding = new ElytraFlight.Ending(this.flights, outcome, message, left);
        }
    }

    @Override
    public void onEnable() {
        Destination to = this.pending;
        this.pending = null;
        this.lastRefusal = null;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            // switched on with no world (a saved config): nothing to fly
            this.setState(false);
            return;
        }
        if (to == null) {
            try {
                to = parse(this.target.getCurrentValue(), player.level().dimension());
            } catch (IllegalArgumentException e) {
                this.refuse(e.getMessage());
                return;
            }
        }
        String why = this.preflight(player, to);
        if (why != null) {
            this.refuse(why);
            return;
        }
        this.begin(player, to, false);
    }

    @Override
    public void onDisable() {
        // switched off mid-air: on again until down (a module this server locks lets go, as it can't come back on)
        if (!ServerLocks.locked(this) && this.landFirst()) {
            this.setEnabledBasic(true);
            return;
        }
        this.stopFlight(true);
        this.settle = null;
    }

    /**
     * Stops the flight (Jello AI's Stop, {@code .fly stop}): mid-air it lands first and the module turns off once down;
     * otherwise off now. True when it lands first.
     */
    public boolean stop() {
        if (this.landFirst()) {
            return true;
        }
        if (this.isEnabled()) {
            this.setEnabled(false);
        }
        return false;
    }

    /**
     * Asked to stop: mid-air, lands at the nearest safe spot (as at a trip's end) instead of letting go, with the STOPPED
     * ending recorded now. False on the ground, taking off, in water or with no flight: then it stops at once.
     */
    private boolean landFirst() {
        Flight flight = this.flight;
        LocalPlayer player = mc.player;
        if (flight == null || player == null || mc.level != flight.level || !player.isAlive() || player.isPassenger()
                || player.onGround() || player.isInWater() || player.isInLava()) {
            return false;
        }
        if (flight.stopping) {
            return true;
        }
        FlightPilot.Phase phase = flight.pilot.phase();
        if (phase == FlightPilot.Phase.TAKE_OFF || phase == FlightPilot.Phase.DONE) {
            return false;
        }
        this.ending(ElytraFlight.Ending.Outcome.STOPPED, JelloText.t("elytra.stop.off", "Autopilot off"));
        flight.stopping = true;
        flight.pilot.stopHere(flight.terrain, this.input(player, flight));
        this.tellEnding(flight, JelloText.t("elytra.stop.landing", "Stopping: landing first. Sneak to take over now"));
        return true;
    }

    private void refuse(String why) {
        this.lastRefusal = why;
        this.tell(why);
        this.setState(false);
    }

    /** Why the trip can't start, or null. */
    private @Nullable String preflight(LocalPlayer player, Destination to) {
        return this.preflight(player, to, true);
    }

    /** Flights from {@code y} go under the Nether roof, between the rocks. */
    boolean inside(LocalPlayer player, double y) {
        return player.level().dimension() == Level.NETHER && y < NETHER_ROOF && INSIDE_TOO.equals(this.nether.getCurrentValue());
    }

    /** {@code fromHere}: the take-off is where you stand, so you need open sky above you. */
    private @Nullable String preflight(LocalPlayer player, Destination to, boolean fromHere) {
        if (player.isPassenger()) {
            return JelloText.t("elytra.refuse.riding", "Get off what you're riding first");
        }
        if (!ItemModuleUtil.isUsableElytra(player.getItemBySlot(EquipmentSlot.CHEST))) {
            return JelloText.t("elytra.refuse.noElytra", "Wear an elytra first");
        }
        if (player.isInWater() || player.isInLava()) {
            return JelloText.t("elytra.refuse.fluid", "Get out of the water or lava first");
        }
        if (player.level().dimension() == Level.NETHER) {
            if ("Refuse".equals(this.nether.getCurrentValue())) {
                return JelloText.t("elytra.refuse.nether", "Nether flights are off (setting Nether)");
            }
            if (player.getY() < NETHER_ROOF && !this.inside(player, player.getY())) {
                return JelloText.t("elytra.refuse.netherRoof", "No safe cruise height under the Nether roof");
            }
        }
        double distance = Math.hypot(to.x() - player.getX(), to.z() - player.getZ());
        if (distance < ALREADY_THERE) {
            return JelloText.t("elytra.refuse.there", "You're already there");
        }
        if (!player.isFallFlying()) {
            WorldTerrain terrain = new WorldTerrain(mc.level);
            int above = terrain.ground((int) Math.floor(player.getX()), (int) Math.floor(player.getZ()));
            if (this.inside(player, player.getY())) {
                if (fromHere && player.onGround() && !CavePilot.canTakeOff(new CaveWorld(player.getY()), player.getX(), player.getY(),
                        player.getZ(), to.x(), to.z())) {
                    return JelloText.t("elytra.refuse.tight", "Too tight to take off here: find a more open spot");
                }
            } else if (fromHere && TerrainView.known(above) && above > player.getY() + 0.5) {
                return JelloText.t("elytra.refuse.roof", "Need open sky to take off");
            }
            int spare = this.keepSpare.getCurrentValue().intValue();
            if (player.onGround() && (!this.fireworks.getCurrentValue() || ElytraGear.handyRockets(player) <= spare)) {
                return spare > 0 && this.fireworks.getCurrentValue()
                        ? JelloText.t("elytra.refuse.rocketsSpare", "Need more than {0} rockets in your hotbar to take off (Keep spare)", spare)
                        : JelloText.t("elytra.refuse.rockets", "Need rockets in your hotbar to take off from the ground");
            }
        }
        return null;
    }

    private void begin(LocalPlayer player, Destination to, boolean alreadyPaused) {
        boolean paused = alreadyPaused;
        ElytraFly elytraFly = module(ElytraFly.class);
        if (elytraFly != null && elytraFly.isEnabled()) {
            elytraFly.setState(false);
            paused = true;
        }
        FlightPilot.Config config = new FlightPilot.Config(this.cruiseHeight.getCurrentValue().intValue(), this.fireworks.getCurrentValue(),
                this.keepSpare.getCurrentValue().intValue(), this.landBelow.getCurrentValue().intValue());
        if (this.flight == null) {
            // a new course mid-flight is the same flight
            this.flights++;
        }
        CaveWorld cave = this.inside(player, player.getY()) ? new CaveWorld(player.getY()) : null;
        FlightPilot pilot = cave != null ? new CavePilot(config, to.x(), to.y(), to.z(), cave) : new FlightPilot(config, to.x(), to.z());
        this.flight = new Flight(pilot, cave, mc.level, to, paused, player.getYRot(), player.getXRot());
        this.flight.quietEnding = this.quietNext;
        this.lastEnding = null;
        FlightPreview.clear();
        TerrainView terrain = this.flight.terrain;

        int distance = (int) Math.round(Math.hypot(to.x() - player.getX(), to.z() - player.getZ()));
        this.tell(JelloText.t("elytra.start", "Flying to {0}, {1} blocks", to.label(), distance));
        // warnings, not refusals: the pilot lands in time either way
        int ground = terrain.ground((int) Math.floor(player.getX()), (int) Math.floor(player.getZ()));
        double cruiseY = Math.max(player.getY(), (TerrainView.known(ground) ? ground : player.getY()) + config.cruiseHeight());
        TripEstimate trip = TripEstimate.of(distance, player.getY(), cruiseY, TerrainView.UNKNOWN);
        int uses = ElytraGear.elytraUses(player) + (this.swapSpare.getCurrentValue() ? ElytraGear.spareUses(player) : 0);
        if (uses < trip.usesNeeded()) {
            ChatUtil.printMessage(CommandManager.CHAT_PREFIX + " " + JelloText.t("elytra.warn.wear",
                    "Your elytra has about {0} s of gliding left and the trip takes about {1} s: it will land when it runs low", uses, trip.seconds()));
        }
        int rockets = config.rockets() ? ElytraGear.allRockets(player) - config.keepSpare() : 0;
        if (!player.onGround() && rockets < trip.rockets()) {
            ChatUtil.printMessage(CommandManager.CHAT_PREFIX + " " + JelloText.t("elytra.warn.rockets",
                    "Might run short of rockets: it glides as far as it can and lands short if it must"));
        }
    }

    /** Ends the trip: ElytraFly back on if it was paused, and the module off. {@code fromDisable}: already turning off. */
    private void stopFlight(boolean fromDisable) {
        this.ending(ElytraFlight.Ending.Outcome.STOPPED, JelloText.t("elytra.stop.off", "Autopilot off"));
        Flight flight = this.flight;
        this.flight = null;
        this.view = FlightView.NONE;
        this.ribbon = null;
        if (flight != null && flight.pausedElytraFly) {
            ElytraFly elytraFly = module(ElytraFly.class);
            if (elytraFly != null && !elytraFly.isEnabled()) {
                elytraFly.setState(true);
            }
        }
        if (!fromDisable && flight != null && this.isEnabled() && this.pending == null && this.settle == null) {
            this.setState(false);
        }
    }

    /** Stops without a word: death, a world or dimension change, a disconnect. */
    private void stopQuietly() {
        this.stopFlight(false);
        if (this.isEnabled()) {
            this.setState(false);
        }
    }

    // ---- each tick ------------------------------------------------------------------------------------------------

    @EventTarget
    public void onUpdate(EventUpdate event) {
        Flight flight = this.flight;
        LocalPlayer player = mc.player;
        if (flight == null) {
            this.settleTick(player);
            return;
        }
        if (player == null || mc.level != flight.level || !player.isAlive() || player.isPassenger()) {
            this.ending(ElytraFlight.Ending.Outcome.FAILED, player == null || mc.level != flight.level
                    ? JelloText.t("elytra.end.world", "The flight ended with the world")
                    : player.isAlive() ? JelloText.t("elytra.end.riding", "The flight ended: you're riding")
                    : JelloText.t("elytra.end.died", "The flight ended: you died"));
            this.stopQuietly();
            return;
        }
        if (mc.options.keyShift.isDown()) {
            // the player takes over
            String why = player.isFallFlying()
                    ? JelloText.t("elytra.stop.flying", "Autopilot off: you're flying")
                    : JelloText.t("elytra.stop.off", "Autopilot off");
            this.tellEnding(flight, why);
            this.ending(ElytraFlight.Ending.Outcome.STOPPED, why);
            this.stopQuietly();
            return;
        }
        ElytraFly elytraFly = module(ElytraFly.class);
        if (elytraFly != null && elytraFly.isEnabled()) {
            elytraFly.setState(false);
            this.tell(JelloText.t("elytra.elytraFly", "ElytraFly stays off while the autopilot flies"));
        }

        FlightPilot.Input in = this.input(player, flight);
        if (flight.cave != null) {
            flight.cave.refresh(player.getY());
            ((CavePilot) flight.pilot).rocketPower(ElytraGear.rocketPower(player));
        }
        FlightPilot.Output out = flight.pilot.tick(in, flight.terrain);
        flight.lastYaw = flight.yaw;
        flight.lastPitch = flight.pitch;
        flight.yaw = out.yaw();
        flight.pitch = out.pitch();
        flight.jump = out.jump();
        if (flight.pilot.phase() != FlightPilot.Phase.DONE) {
            player.setYRot(out.yaw());
            player.setXRot(out.pitch());
            player.setYHeadRot(out.yaw());
        }
        if (out.fireRocket()) {
            ElytraGear.fireRocket(mc);
        }
        this.view = FlightViews.of(flight.pilot, flight.terrain, player.getX(), player.getY(), player.getZ(), flight.to.label(),
                ElytraGear.allRockets(player), this.rocketsKept(), this.elytraSeconds(player), flight.rough);
        this.ribbon = flight.cave != null
                ? SkyRibbon.plan(this.view, player.getX(), player.getY(), player.getZ(), ((CavePilot) flight.pilot).ahead())
                : SkyRibbon.plan(this.view, player.getX(), player.getY(), player.getZ());
        this.showNote(flight);
        if (flight.pilot.phase() == FlightPilot.Phase.DONE) {
            this.finish(player, flight);
        }
    }

    /** After touchdown: ends the settle when it is over or the world changed, and the module with it. */
    private void settleTick(@Nullable LocalPlayer player) {
        Settle settle = this.settle;
        if (settle == null) {
            return;
        }
        if (settle.levelling && Util.getMillis() - settle.start > 2 * LEVEL_MS) {
            // levelling runs in frames; with none drawn (a minimized window) it ends here
            settle.levelling = false;
        }
        if (player == null || mc.level != settle.level || !player.isAlive() || player.isPassenger()) {
            settle.afloat = false;
            settle.levelling = false;
            settle.watching = false;
        } else if (settle.watching) {
            // landed at the water's edge: the run-out can carry you in, and nobody is at the keys to swim
            settle.ticks++;
            if (player.isInWater()) {
                settle.watching = false;
                settle.afloat = true;
                settle.dryTicks = 0;
                this.tell(JelloText.t("elytra.done.slid", "In the water: keeping you afloat until you move"));
            } else if (settle.ticks > WATCH_TICKS || player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) {
                settle.watching = false;
            }
        } else if (settle.afloat) {
            // jump held at the surface bobs you clear of the water now and then; ashore is on dry ground, or out for a while
            settle.dryTicks = player.isInWater() ? 0 : settle.dryTicks + 1;
            if (!player.isInWater() && player.onGround() || settle.dryTicks > DRY_TICKS) {
                settle.afloat = false;
            }
        }
        if (!settle.afloat && !settle.levelling && !settle.watching) {
            this.settle = null;
            this.setState(false);
        }
    }

    private FlightPilot.Input input(LocalPlayer player, Flight flight) {
        int uses = ElytraGear.elytraUses(player);
        int threshold = this.landBelow.getCurrentValue().intValue() + SWAP_MARGIN;
        ElytraReplace replace = module(ElytraReplace.class);
        if (replace != null && replace.isEnabled()) {
            // ElytraReplace swaps in time when it can click now: count its spare as worn
            if (ItemModuleUtil.canUseInventory(replace.getStringSettingValueByName("Inv Mode"))) {
                uses = Math.max(uses, ElytraGear.spareUses(player));
            }
        } else if (this.swapSpare.getCurrentValue() && uses <= threshold && ElytraGear.spareUses(player) > uses
                && ElytraGear.swapSpare(player)) {
            this.tell(JelloText.t("elytra.swapped", "Put on a fresher elytra"));
            uses = ElytraGear.elytraUses(player);
        }
        Vec3 motion = player.getDeltaMovement();
        return new FlightPilot.Input(player.getX(), player.getY(), player.getZ(), motion.x, motion.y, motion.z,
                flight.yaw, flight.pitch, player.onGround(), player.isFallFlying(), player.isInWater() || player.isInLava(),
                ElytraGear.rocketAttached(player), ElytraGear.handyRockets(player), uses);
    }

    @EventTarget
    public void onMoveInput(EventMoveInput event) {
        Flight flight = this.flight;
        Settle settle = this.settle;
        if (flight == null) {
            if (settle != null && settle.watching && (event.forward != 0.0F || event.strafe != 0.0F || event.jumping || event.sneaking)) {
                // the player moves after a touchdown on land: they are at the keys
                settle.watching = false;
            }
            if (settle != null && settle.afloat) {
                if (event.forward != 0.0F || event.strafe != 0.0F || event.jumping || event.sneaking) {
                    // the player moves: they swim from here
                    settle.afloat = false;
                } else {
                    // jump held in water keeps you at the surface
                    event.jumping = true;
                }
            }
            return;
        }
        event.forward = 0.0F;
        event.strafe = 0.0F;
        event.jumping = flight.jump;
    }

    /**
     * Turns the view smoothly between ticks: the look changes once a tick, so each frame carries on at the turn rate the
     * pilot is using; the next tick sets the exact look again before the game moves you.
     */
    @EventTarget
    public void onFrame(EventRender3D event) {
        Flight flight = this.flight;
        LocalPlayer player = mc.player;
        if (flight == null && player != null) {
            this.levelFrame(player);
            return;
        }
        if (flight == null || player == null || flight.pilot.phase() == FlightPilot.Phase.DONE) {
            return;
        }
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float yawStep = GlideModel.angleDiff(flight.lastYaw, flight.yaw);
        player.setYRot(flight.yaw + yawStep * partial);
        player.setXRot(Math.max(-90.0F, Math.min(90.0F, flight.pitch + (flight.pitch - flight.lastPitch) * partial)));
    }

    /** Eases the view level after touchdown (ease-out over {@link #LEVEL_MS}); a mouse turn stops it where it is. */
    private void levelFrame(LocalPlayer player) {
        Settle settle = this.settle;
        if (settle == null || !settle.levelling) {
            return;
        }
        if (Math.abs(player.getXRot() - settle.setPitch) > 0.01F || Math.abs(GlideModel.angleDiff(settle.setYaw, player.getYRot())) > 0.01F) {
            settle.levelling = false;
            return;
        }
        float t = Math.min(1.0F, (Util.getMillis() - settle.start) / (float) LEVEL_MS);
        float left = 1.0F - t;
        float pitch = settle.fromPitch * left * left * left;
        player.setXRot(pitch);
        settle.setPitch = pitch;
        if (t >= 1.0F) {
            settle.levelling = false;
        }
    }

    private void showNote(Flight flight) {
        FlightPilot.Note note = flight.pilot.note();
        if (note == flight.shownNote) {
            return;
        }
        flight.shownNote = note;
        switch (note) {
            case ELYTRA_LOW -> this.tell(JelloText.t("elytra.note.low", "Elytra low: landing now"));
            case NO_PROGRESS -> this.tell(JelloText.t("elytra.note.stuck", "Couldn't make progress: landing"));
            case LANDING_SHORT -> this.tell(JelloText.t("elytra.note.short", "Can't reach the target: landing short"));
            case NO_GOOD_SPOT -> this.tell(JelloText.t("elytra.note.wide", "No flat spot near the target: looking wider"));
            case OUT_OF_ROCKETS -> {
                if (!flight.toldOutOfRockets) {
                    flight.toldOutOfRockets = true;
                    this.tell(JelloText.t("elytra.note.rockets", "Out of rockets: gliding"));
                }
            }
            case WAITING_FOR_CHUNKS -> {
                if (!flight.toldWaiting) {
                    flight.toldWaiting = true;
                    this.tell(JelloText.t("elytra.note.chunks", "Circling while the chunks ahead load"));
                }
            }
            default -> {
            }
        }
    }

    private void finish(LocalPlayer player, Flight flight) {
        switch (flight.pilot.result()) {
            case LANDED -> {
                int off = (int) Math.round(Math.hypot(flight.to.x() - player.getX(), flight.to.z() - player.getZ()));
                boolean water = player.isInWater();
                this.settle = new Settle(flight.level, water, player.getXRot(), player.getYRot());
                // no land near the target: kept at the surface until you move
                String landed = flight.stopping
                        ? water
                        ? JelloText.t("elytra.stop.water", "Landed in water: keeping you afloat until you move")
                        : JelloText.t("elytra.stop.landed", "Landed: autopilot off")
                        : water
                        ? off <= 2
                        ? JelloText.t("elytra.done.water", "Landed in water at {0}: keeping you afloat until you move", flight.to.label())
                        : JelloText.t("elytra.done.waterNear", "Landed in water {0} blocks from {1}: keeping you afloat until you move", off, flight.to.label())
                        : off <= 2
                        ? JelloText.t("elytra.done.there", "Landed at {0}", flight.to.label())
                        : JelloText.t("elytra.done.near", "Landed {0} blocks from {1}", off, flight.to.label());
                this.tellEnding(flight, landed);
                this.ending(ElytraFlight.Ending.Outcome.LANDED, landed);
            }
            case CANT_OPEN_WINGS -> {
                String why = JelloText.t("elytra.done.wings", "Couldn't open the elytra");
                this.tellEnding(flight, why);
                this.ending(ElytraFlight.Ending.Outcome.FAILED, why);
            }
            case NO_LANDING -> {
                String why = JelloText.t("elytra.done.noSpot", "No safe place to land nearby: you're flying");
                this.tellEnding(flight, why);
                this.ending(ElytraFlight.Ending.Outcome.FAILED, why);
            }
            default -> {
            }
        }
        this.stopFlight(false);
    }

    // ---- what the card and .fly show ------------------------------------------------------------------------------

    public boolean flying() {
        return this.flight != null;
    }

    /** The flight for drawing; {@link FlightView#NONE} when not flying. */
    /** The sky ribbon's course, or null when nothing flies. */
    SkyRibbon.@Nullable Plan ribbon() {
        return this.ribbon;
    }

    /** The sky ribbon's words in the world ("Not loaded past here", "Finding a spot"). */
    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        SkyRibbon.labels();
    }

    public FlightView view() {
        return this.view;
    }

    /**
     * What a trip to {@code (x, z)} would take from here, before take-off; {@link FlightEstimate#UNAVAILABLE} with no
     * world. Not cached: {@link AutopilotFlight#estimate} keeps one per place.
     *
     * @param knownY the place's height when known, else {@link FlightView#UNKNOWN}
     */
    public FlightEstimate estimate(double x, double z, int knownY, String label) {
        LocalPlayer player = mc.player;
        return player == null ? FlightEstimate.UNAVAILABLE : this.estimate(player.getX(), player.getY(), player.getZ(), true, x, z, knownY, label);
    }

    /**
     * {@link #estimate(double, double, int, String)} for a take-off from {@code (sx, sy, sz)}; {@code fromHere} when that
     * is where you stand (else open sky above you doesn't matter).
     */
    FlightEstimate estimate(double sx, double sy, double sz, boolean fromHere, double x, double z, int knownY, String label) {
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return FlightEstimate.UNAVAILABLE;
        }
        // under the roof Jello AI walks to a spot with room first, so none here is no refusal
        String refusal = this.preflight(player, new Destination(x, z, label), fromHere && !this.inside(player, player.getY()));
        boolean inside = this.inside(player, sy);
        return FlightViews.estimate(inside ? new CaveWorld(sy) : new WorldTerrain(level), sx, sy, sz, x, z, knownY,
                inside ? CavePilot.OVER_GROUND : this.cruiseHeight.getCurrentValue().intValue(), ElytraGear.allRockets(player), this.rocketsKept(),
                this.elytraSeconds(player), refusal);
    }

    /** The rockets kept back: Keep spare, or none when it may not fire any. */
    private int rocketsKept() {
        return this.fireworks.getCurrentValue() ? this.keepSpare.getCurrentValue().intValue() : 0;
    }

    /** Gliding seconds left: the worn elytra, and a spare that Swap spare or ElytraReplace will put on. */
    private int elytraSeconds(LocalPlayer player) {
        int worn = ElytraGear.elytraUses(player);
        ElytraReplace replace = module(ElytraReplace.class);
        boolean swaps = replace != null && replace.isEnabled()
                ? ItemModuleUtil.canUseInventory(replace.getStringSettingValueByName("Inv Mode"))
                : this.swapSpare.getCurrentValue();
        return worn + (swaps ? ElytraGear.spareUses(player) : 0);
    }

    /** One line about the trip, for {@code .fly}. */
    public String status() {
        Flight flight = this.flight;
        LocalPlayer player = mc.player;
        if (flight == null || player == null) {
            return JelloText.t("elytra.status.off", "Elytra Autopilot is off. Start it with .fly <x> <z> or .fly <waypoint>");
        }
        int distance = (int) Math.round(flight.pilot.distance(player.getX(), player.getZ()));
        int landY = flight.pilot.landY(flight.terrain);
        TripEstimate trip = TripEstimate.of(distance, player.getY(), player.getY(), landY);
        return JelloText.t("elytra.status.on", "Flying to {0}: {1} blocks, {2} rockets, about {3} s ({4})", flight.to.label(),
                distance, ElytraGear.allRockets(player), trip.seconds(), flight.pilot.phase().name().toLowerCase(Locale.ROOT));
    }

    // ---- targets --------------------------------------------------------------------------------------------------

    /**
     * Reads a target: {@code x z}, {@code x y z} (y is only a hint, the landing finds the ground) or a waypoint name in
     * {@code dimension}.
     *
     * @throws IllegalArgumentException with the reason to show
     */
    public static Destination parse(String raw, ResourceKey<Level> dimension) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(JelloText.t("elytra.target.empty", "Set a target: x z, x y z or a waypoint name"));
        }
        String[] parts = text.replace(',', ' ').trim().split("\\s+");
        if ((parts.length == 2 || parts.length == 3) && allNumbers(parts)) {
            double x = Double.parseDouble(parts[0]);
            double z = Double.parseDouble(parts[parts.length - 1]);
            String label = (long) Math.floor(x) + " " + (long) Math.floor(z);
            double y = parts.length == 3 ? Double.parseDouble(parts[1]) : Double.NaN;
            return new Destination(Math.floor(x) + 0.5, y, Math.floor(z) + 0.5, label);
        }
        Waypoint other = null;
        for (Waypoint waypoint : WaypointStore.current().all()) {
            if (waypoint.name().equalsIgnoreCase(text)) {
                if (waypoint.dim().equals(dimension)) {
                    return new Destination(waypoint.pos().getX() + 0.5, waypoint.pos().getY(), waypoint.pos().getZ() + 0.5, waypoint.name());
                }
                other = waypoint;
            }
        }
        if (other != null) {
            throw new IllegalArgumentException(JelloText.t("elytra.target.otherDim", "{0} is in {1}", other.name(), dimensionName(other.dim())));
        }
        throw new IllegalArgumentException(JelloText.t("elytra.target.unknown", "No waypoint called {0}; or give x z", text));
    }

    private static boolean allNumbers(String[] parts) {
        for (String part : parts) {
            try {
                double value = Double.parseDouble(part);
                if (!Double.isFinite(value) || Math.abs(value) > 30_000_000) {
                    return false;
                }
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    private static String dimensionName(ResourceKey<Level> dimension) {
        if (dimension == Level.NETHER) {
            return JelloText.t("elytra.dim.nether", "the Nether");
        }
        if (dimension == Level.END) {
            return JelloText.t("elytra.dim.end", "the End");
        }
        if (dimension == Level.OVERWORLD) {
            return JelloText.t("elytra.dim.overworld", "the Overworld");
        }
        return dimension.identifier().getPath();
    }

    /** The Pick waypoint button: the next waypoint of this dimension, by name, into Target. */
    private void pickWaypoint() {
        if (mc.player == null) {
            return;
        }
        List<Waypoint> here = WaypointStore.current().inDimension(mc.player.level().dimension()).stream()
                .sorted(Comparator.comparing(waypoint -> waypoint.name().toLowerCase(Locale.ROOT))).toList();
        if (here.isEmpty()) {
            this.tell(JelloText.t("elytra.pick.none", "No waypoints in this dimension"));
            return;
        }
        String current = this.target.getCurrentValue().trim();
        int next = 0;
        for (int i = 0; i < here.size(); i++) {
            if (here.get(i).name().equalsIgnoreCase(current)) {
                next = (i + 1) % here.size();
                break;
            }
        }
        this.target.setCurrentValue(here.get(next).name());
    }

    // ---- helpers --------------------------------------------------------------------------------------------------

    /** How {@code flight} ended, unless Jello AI says it instead. */
    private void tellEnding(Flight flight, String message) {
        if (!flight.quietEnding) {
            this.tell(message);
        }
    }

    private void tell(String message) {
        Client client = Client.getInstance();
        if (client.notificationManager != null) {
            client.notificationManager.send(NAME, message);
        }
        if (mc.player != null) {
            ChatUtil.printMessage(CommandManager.CHAT_PREFIX + " " + message);
        }
    }

    private static <T extends Module> @Nullable T module(Class<T> type) {
        ModuleManager manager = Client.getInstance().moduleManager;
        return manager == null ? null : manager.getModuleByClass(type);
    }
}
