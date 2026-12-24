package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.ElytraSettings;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;

/**
 * {@link ElytraFlight} for Jello AI's "Fly there": Elytra Autopilot behind the facade. The module is looked up on each
 * call, so a mode switch (Jello Legit has no autopilot) is seen at once.
 */
final class AutopilotFlight implements ElytraFlight {
    static final AutopilotFlight INSTANCE = new AutopilotFlight();

    private AutopilotFlight() {
    }

    private static @Nullable ElytraAutopilot module() {
        ModuleManager manager = Client.getInstance().moduleManager;
        return manager == null ? null : manager.getModuleByClass(ElytraAutopilot.class);
    }

    @Override
    public boolean ready() {
        return this.unavailableReason() == null;
    }

    @Override
    public @Nullable String unavailableReason() {
        ElytraAutopilot autopilot = module();
        if (autopilot == null) {
            return JelloText.t("ai.elytra.notInstalled", "Elytra Autopilot is a Jello module");
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return JelloText.t("elytra.command.noWorld", "Join a world first");
        }
        if (!ItemModuleUtil.isUsableElytra(player.getItemBySlot(EquipmentSlot.CHEST))) {
            return JelloText.t("elytra.refuse.noElytra", "Wear an elytra first");
        }
        return null;
    }

    @Override
    public StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
        return this.flyTo(pos, yKnown, dim, label, false);
    }

    @Override
    public StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label, boolean quietEnding) {
        String why = this.unavailableReason();
        if (why != null) {
            return StartResult.refused(why);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && !player.level().dimension().equals(dim)) {
            return StartResult.refused(JelloText.t("elytra.refuse.otherDim", "{0} is in another dimension", label));
        }
        why = module().start(new ElytraAutopilot.Destination(pos.getX() + 0.5, yKnown ? pos.getY() : Double.NaN, pos.getZ() + 0.5,
                label), quietEnding);
        return why == null ? new StartResult(StartResult.Outcome.STARTED, 0, null, null) : StartResult.refused(why);
    }

    @Override
    public ElytraSettings settings() {
        ElytraAutopilot autopilot = module();
        return autopilot == null ? ElytraSettings.NONE : autopilot.settings();
    }

    @Override
    public boolean flying() {
        ElytraAutopilot autopilot = module();
        return autopilot != null && autopilot.flying();
    }

    /** One estimate per place, kept this long (the Go to list asks every frame for every row). */
    private static final long KEEP_MS = 1000L;
    private static final int KEEP_MAX = 256;

    /** {@code high}: from the take-off spot of {@link TakeOff#HIGH_SPOT_FIRST}. */
    private record Place(int x, int y, int z, boolean yKnown, ResourceKey<Level> dim, boolean high) {
    }

    private record Kept(long at, FlightEstimate estimate) {
    }

    private final Map<Place, Kept> kept = new HashMap<>();
    /** The world {@link #kept} belongs to; weak, so a world left behind isn't held. */
    private WeakReference<ClientLevel> keptLevel = new WeakReference<>(null);

    @Override
    public FlightEstimate estimate(BlockPos pos, boolean yKnown, ResourceKey<Level> dim) {
        ElytraAutopilot autopilot = module();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (autopilot == null || player == null || level == null || !player.level().dimension().equals(dim)) {
            return FlightEstimate.UNAVAILABLE;
        }
        if (this.keptLevel.get() != level || this.kept.size() >= KEEP_MAX) {
            this.kept.clear();
            this.spotted.clear();
            this.keptLevel = new WeakReference<>(level);
        }
        Place place = new Place(pos.getX(), yKnown ? pos.getY() : 0, pos.getZ(), yKnown, dim, false);
        long now = Util.getMillis();
        Kept k = this.kept.get(place);
        if (k == null || now - k.at() >= KEEP_MS) {
            k = new Kept(now, autopilot.estimate(pos.getX() + 0.5, pos.getZ() + 0.5, yKnown ? pos.getY() : FlightView.UNKNOWN,
                    pos.getX() + " " + pos.getZ()));
            this.kept.put(place, k);
        }
        return k.estimate();
    }

    private record Spotted(long at, TakeOffFinder.@Nullable Spot spot) {
    }

    /** Take-off spots per place, kept like {@link #kept}. */
    private final Map<Place, Spotted> spotted = new HashMap<>();

    /** Where {@link TakeOff#HIGH_SPOT_FIRST} walks to for {@code pos}, or null; kept for {@link #KEEP_MS}. */
    private TakeOffFinder.@Nullable Spot spot(BlockPos pos, ResourceKey<Level> dim) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (module() == null || player == null || level == null || !player.level().dimension().equals(dim)
                || dim == Level.NETHER || !player.onGround()) {
            return null;
        }
        if (this.keptLevel.get() != level || this.spotted.size() >= KEEP_MAX) {
            this.kept.clear();
            this.spotted.clear();
            this.keptLevel = new WeakReference<>(level);
        }
        Place place = new Place(pos.getX(), 0, pos.getZ(), false, dim, true);
        long now = Util.getMillis();
        Spotted s = this.spotted.get(place);
        if (s == null || now - s.at() >= KEEP_MS) {
            s = new Spotted(now, TakeOffFinder.find(new WorldTerrain(level), player.getX(), player.getY(), player.getZ(),
                    pos.getX() + 0.5, pos.getZ() + 0.5));
            this.spotted.put(place, s);
        }
        return s.spot();
    }

    /** The last look for room under the Nether's roof: a screen asks every frame, and it takes a while. */
    private @Nullable BlockPos caveFor;
    private @Nullable BlockPos caveFrom;
    private int caveAt;
    private LandingFinder.@Nullable Spot caveSpot;

    @Override
    public boolean roomToTakeOff(BlockPos pos, ResourceKey<Level> dim) {
        ElytraAutopilot autopilot = module();
        LocalPlayer player = Minecraft.getInstance().player;
        return autopilot == null || player == null || !player.onGround() || !player.level().dimension().equals(dim)
                || !autopilot.inside(player, player.getY())
                || CavePilot.canTakeOff(new CaveWorld(player.getY()), player.getX(), player.getY(), player.getZ(), pos.getX() + 0.5, pos.getZ() + 0.5);
    }

    @Override
    public @Nullable BlockPos takeOffSpot(BlockPos pos, ResourceKey<Level> dim) {
        ElytraAutopilot autopilot = module();
        LocalPlayer player = Minecraft.getInstance().player;
        if (autopilot != null && player != null && player.level().dimension().equals(dim) && autopilot.inside(player, player.getY())) {
            if (!pos.equals(this.caveFor) || !player.blockPosition().equals(this.caveFrom) || player.tickCount - this.caveAt > 200
                    || player.tickCount < this.caveAt) {
                this.caveFor = pos.immutable();
                this.caveFrom = player.blockPosition();
                this.caveAt = player.tickCount;
                this.caveSpot = !player.onGround() ? null : CavePilot.takeOffSpot(new CaveWorld(player.getY()), player.getX(), player.getY(),
                        player.getZ(), pos.getX() + 0.5, pos.getZ() + 0.5, 40);
            }
            LandingFinder.Spot open = this.caveSpot;
            return open == null ? null : new BlockPos(open.x(), open.y(), open.z());
        }
        TakeOffFinder.Spot spot = this.spot(pos, dim);
        return spot == null ? null : new BlockPos(spot.x(), spot.y(), spot.z());
    }

    @Override
    public FlightEstimate estimate(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, TakeOff takeOff) {
        TakeOffFinder.Spot spot = takeOff == TakeOff.HIGH_SPOT_FIRST ? this.spot(pos, dim) : null;
        ElytraAutopilot autopilot = module();
        if (spot == null || autopilot == null) {
            return this.estimate(pos, yKnown, dim);
        }
        // spot() has checked the world and kept the map for it
        Place place = new Place(pos.getX(), yKnown ? pos.getY() : 0, pos.getZ(), yKnown, dim, true);
        long now = Util.getMillis();
        Kept k = this.kept.get(place);
        if (k == null || now - k.at() >= KEEP_MS) {
            k = new Kept(now, autopilot.estimate(spot.x() + 0.5, spot.y(), spot.z() + 0.5, false, pos.getX() + 0.5,
                    pos.getZ() + 0.5, yKnown ? pos.getY() : FlightView.UNKNOWN, pos.getX() + " " + pos.getZ()));
            this.kept.put(place, k);
        }
        return k.estimate();
    }

    @Override
    public boolean preview(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label, TakeOff takeOff) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (module() == null || player == null || level == null || !level.dimension().equals(dim)) {
            return false;
        }
        FlightPreview.show(level, pos.getX() + 0.5, pos.getZ() + 0.5, yKnown ? pos.getY() : FlightView.UNKNOWN, label,
                takeOff == TakeOff.HIGH_SPOT_FIRST ? this.spot(pos, dim) : null);
        return true;
    }

    @Override
    public boolean previewing() {
        return FlightPreview.showing();
    }

    @Override
    public void cancelPreview() {
        FlightPreview.clear();
    }

    @Override
    public @Nullable Ending lastEnding() {
        ElytraAutopilot autopilot = module();
        return autopilot == null ? null : autopilot.lastEnding();
    }

    @Override
    public long flightNumber() {
        ElytraAutopilot autopilot = module();
        return autopilot == null ? 0L : autopilot.flightNumber();
    }

    @Override
    public FlightView view() {
        ElytraAutopilot autopilot = module();
        return autopilot == null ? FlightView.NONE : autopilot.view();
    }

    @Override
    public void stop() {
        ElytraAutopilot autopilot = module();
        if (autopilot != null) {
            autopilot.stop();
        }
    }
}
