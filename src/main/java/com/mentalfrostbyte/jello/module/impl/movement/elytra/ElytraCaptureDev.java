package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;

/**
 * Capture scenarios' {@code elytra ...} lines (tests/visual, singleplayer only): Fly there's take-off choice and preview
 * through {@link ElytraFlight}, as Go to calls them. The walk to a take-off spot is Jello AI's; here a teleport stands in.
 * <ul>
 *   <li>{@code elytra preview <x> <z> [high]}: Preview in world.</li>
 *   <li>{@code elytra spot <x> <z>}: logs the take-off spot and both estimates.</li>
 *   <li>{@code elytra to-spot <x> <z>}: teleports onto the take-off spot, facing the place.</li>
 *   <li>{@code elytra fly <x> <z> [quiet]}: Fly there; {@code quiet} as Jello AI's Fly job starts it.</li>
 *   <li>{@code elytra ending}: logs how the last flight ended.</li>
 *   <li>{@code elytra stop}: Jello AI's Stop ({@link ElytraFlight#stop()}); {@code elytra switch-off}: the module switch.</li>
 *   <li>{@code elytra where}: logs where the player is, what is below, and their air.</li>
 *   <li>{@code elytra over-ocean [frozen]}: puts the player on a glass block over the nearest ocean (frozen ones only
 *   with {@code frozen}), a little past where it starts (the same block again on later calls); {@code elytra fly-out
 *   [quiet]} then flies on out to sea.</li>
 * </ul>
 */
public final class ElytraCaptureDev {
    /** The glass block {@code over-ocean} made, and where {@code fly-out} flies: x, z, target x, target z. */
    private static volatile int @org.jspecify.annotations.Nullable [] ocean;

    private ElytraCaptureDev() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+");
        LocalPlayer player = mc.player;
        if (player == null || a.length == 0) {
            return;
        }
        ElytraFlight flight = ElytraFlight.get();
        switch (a[0]) {
            case "ending" -> {
                log("ending " + flight.lastEnding() + " flight number " + flight.flightNumber());
                return;
            }
            case "stop", "switch-off" -> {
                String before = where(mc, player);
                if (a[0].equals("stop")) {
                    flight.stop();
                } else {
                    ElytraAutopilot module = Client.getInstance().moduleManager.getModuleByClass(ElytraAutopilot.class);
                    module.setEnabled(false);
                    before += " | module on after the switch " + module.isEnabled();
                }
                FlightView v = flight.view();
                log(a[0] + " at " + before + " | flying " + flight.flying() + ", note " + v.note() + ", landing " + v.landing()
                        + " " + (v.landing() == null ? "" : Math.round(Math.hypot(v.landing().x() + 0.5 - player.getX(),
                        v.landing().z() + 0.5 - player.getZ())) + " blocks away") + " | ending " + flight.lastEnding());
                return;
            }
            case "over-ocean" -> {
                IntegratedServer server = mc.getSingleplayerServer();
                if (server == null) {
                    return;
                }
                BlockPos from = player.blockPosition();
                server.execute(() -> {
                    int[] o = ocean;
                    if (o == null) {
                        ServerLevel level = server.overworld();
                        boolean frozen = a.length > 1 && a[1].equals("frozen");
                        var found = level.findClosestBiome3d(b -> b.is(BiomeTags.IS_OCEAN)
                                && (frozen || !b.is(Biomes.FROZEN_OCEAN) && !b.is(Biomes.DEEP_FROZEN_OCEAN)), from, 6400, 32, 64);
                        if (found == null) {
                            log("over-ocean: none");
                            return;
                        }
                        BlockPos p = found.getFirst();
                        double dx = p.getX() - from.getX();
                        double dz = p.getZ() - from.getZ();
                        double len = Math.max(1.0, Math.hypot(dx, dz));
                        int x = (int) Math.floor(p.getX() + dx / len * 8);
                        int z = (int) Math.floor(p.getZ() + dz / len * 8);
                        level.getChunk(x >> 4, z >> 4);
                        level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.GLASS.defaultBlockState());
                        o = new int[]{x, z, (int) (x + dx / len * 2000), (int) (z + dz / len * 2000)};
                        ocean = o;
                        log("over-ocean: the ocean starts at " + p + "; glass at " + x + " 99 " + z + ", out to " + o[2] + " " + o[3]);
                    }
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                            "tp @p " + (o[0] + 0.5) + " 100 " + (o[1] + 0.5) + " facing " + o[2] + " 100 " + o[3]);
                });
                return;
            }
            case "fly-out" -> {
                int[] o = ocean;
                if (o != null) {
                    log("fly-out " + flight.flyTo(new BlockPos(o[2], 64, o[3]), false, player.level().dimension(), "out to sea",
                            a.length > 1 && a[1].equals("quiet")) + " flight number " + flight.flightNumber());
                }
                return;
            }
            case "where" -> {
                FlightView v = flight.view();
                log("where " + where(mc, player) + " | flying " + flight.flying() + (flight.flying() ? ", note " + v.note()
                        + ", landing " + v.landing() : ""));
                return;
            }
            default -> {
            }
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

    private static String where(Minecraft mc, LocalPlayer player) {
        int x = player.getBlockX();
        int z = player.getBlockZ();
        WorldTerrain terrain = new WorldTerrain(mc.level);
        return "(" + x + ", " + player.getBlockY() + ", " + z + ") over " + terrain.surface(x, z) + " at Y " + terrain.ground(x, z)
                + ", on ground " + player.onGround() + ", in water " + player.isInWater() + ", under water "
                + player.isUnderWater() + ", air " + player.getAirSupply() + ", health " + player.getHealth()
                + ", gliding " + player.isFallFlying();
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
