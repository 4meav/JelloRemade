package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;

/**
 * Capture scenarios' {@code elytra ...} lines (tests/visual, singleplayer only): Fly there's take-off choice and preview
 * through {@link ElytraFlight}, as Go to calls them. The walk to a take-off spot is Jello AI's; here a teleport stands in.
 * <ul>
 *   <li>{@code elytra preview <x> <z> [high]}: Preview in world.</li>
 *   <li>{@code elytra spot <x> <z>}: logs the take-off spot and both estimates.</li>
 *   <li>{@code elytra to-spot <x> <z>}: teleports onto the take-off spot, facing the place.</li>
 *   <li>{@code elytra fly <x> <z> [quiet]}: Fly there; {@code quiet} as Jello AI's Fly job starts it.</li>
 *   <li>{@code elytra ending}: logs how the last flight ended.</li>
 * </ul>
 */
public final class ElytraCaptureDev {
    private ElytraCaptureDev() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+");
        LocalPlayer player = mc.player;
        if (player == null || a.length == 0) {
            return;
        }
        ElytraFlight flight = ElytraFlight.get();
        if (a[0].equals("ending")) {
            log("ending " + flight.lastEnding() + " flight number " + flight.flightNumber());
            return;
        }
        BlockPos pos = new BlockPos(Integer.parseInt(a[1]), 64, Integer.parseInt(a[2]));
        String label = a[1] + " " + a[2];
        ElytraFlight.TakeOff takeOff = a.length > 3 && a[3].equals("high") ? ElytraFlight.TakeOff.HIGH_SPOT_FIRST : ElytraFlight.TakeOff.FROM_HERE;
        var dim = player.level().dimension();
        switch (a[0]) {
            case "preview" -> log("preview " + takeOff + " " + flight.preview(pos, false, dim, label, takeOff) + " previewing " + flight.previewing());
            case "spot" -> {
                BlockPos spot = flight.takeOffSpot(pos, dim);
                FlightEstimate here = flight.estimate(pos, false, dim, ElytraFlight.TakeOff.FROM_HERE);
                FlightEstimate high = flight.estimate(pos, false, dim, ElytraFlight.TakeOff.HIGH_SPOT_FIRST);
                log("spot " + spot + " from " + player.blockPosition() + " | here: " + numbers(here) + " | high: " + numbers(high));
            }
            case "to-spot" -> {
                BlockPos spot = flight.takeOffSpot(pos, dim);
                if (spot != null) {
                    server(mc, "tp @p " + (spot.getX() + 0.5) + " " + spot.getY() + " " + (spot.getZ() + 0.5) + " facing "
                            + (pos.getX() + 0.5) + " " + (spot.getY() + 20) + " " + (pos.getZ() + 0.5));
                }
                log("to-spot " + spot);
            }
            case "fly" -> log("fly " + flight.flyTo(pos, false, dim, label, a.length > 3 && a[3].equals("quiet"))
                    + " previewing " + flight.previewing() + " flight number " + flight.flightNumber());
            default -> log("unknown " + arg);
        }
    }

    private static String numbers(FlightEstimate e) {
        return "cruise Y " + e.cruiseY() + ", " + e.airSeconds() + " s, ~" + e.rocketsNeeded() + " rockets"
                + (e.refusal() == null ? "" : ", refused: " + e.refusal());
    }

    private static void log(String line) {
        System.out.println("[elytra-dev] " + line);
    }

    private static void server(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
        }
    }
}
