package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;

/**
 * The real engine from capture scenarios ({@code ai engine ...}; the capture profile's chat doesn't send typed lines):
 * <ul>
 *   <li>{@code exec <line>}: a {@code .ai} line, as typed in chat</li>
 *   <li>{@code b <line>}: a {@code .b} line, through the pathing service's router</li>
 *   <li>{@code goto x y z}: the pathing service's goto (the Atlas and Waypoints path)</li>
 *   <li>{@code fly x y z [high] [queue]} / {@code walk x y z [queue]}: a Fly or Go to job, started or queued</li>
 *   <li>{@code farm x y z x y z cx cy cz}: keep farming with a chosen chest; {@code pathfarm r}: the pathing service's farm</li>
 *   <li>{@code window lost|back}: the window loses or gets back the focus, with Pause on Lost Focus on</li>
 *   <li>{@code hold forward|back|left|right|jump|sneak ...}, {@code hold none}: the keyboard says the player holds those</li>
 *   <li>{@code status}: Jello AI's and the pathing service's state, and the last job in history, to the log</li>
 *   <li>{@code blocks x y z x y z}: each block state in a box (but air) counted, the player's items and what the
 *   containers in the box hold</li>
 * </ul>
 */
public final class AiEngineDev {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI dev");

    private AiEngineDev() {
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+", 2);
        String rest = a.length > 1 ? a[1] : "";
        switch (a[0]) {
            case "exec" -> LOGGER.info("exec '{}' -> {}", rest, JelloAi.get().execute(rest));
            case "b" -> LOGGER.info("b '{}' -> {}", rest, PathingService.get().executeCommand(rest));
            case "goto" -> {
                String[] c = rest.split("\\s+");
                BlockPos feet = mc.player.blockPosition();
                BlockPos pos = new BlockPos(coord(c[0], feet.getX()), coord(c[1], feet.getY()), coord(c[2], feet.getZ()));
                var handle = PathingService.get().goTo(pos, mc.level.dimension(), GotoOptions.defaults("dev goto"));
                LOGGER.info("goto {} -> accepted={} reason={}", pos, handle.accepted(), handle.failureReason());
            }
            case "fly" -> {
                // fly x y z [high] [queue]: a Fly job (Go to's Fly there), started or queued.
                String[] c = rest.split("\\s+");
                BlockPos feet = mc.player.blockPosition();
                BlockPos pos = new BlockPos(coord(c[0], feet.getX()), coord(c[1], feet.getY()), coord(c[2], feet.getZ()));
                boolean high = rest.contains("high");
                var spec = new JobSpec.Fly(pos, mc.level.dimension(), true, "dev fly",
                        high ? ElytraFlight.TakeOff.HIGH_SPOT_FIRST : ElytraFlight.TakeOff.FROM_HERE);
                var result = rest.contains("queue") ? JelloAi.get().enqueue(spec) : JelloAi.get().start(spec);
                LOGGER.info("fly {} high={} -> {} reason={} spot={}", pos, high, result.outcome(), result.reason(),
                        high ? ElytraFlight.get().takeOffSpot(pos, mc.level.dimension()) : null);
            }
            case "walk" -> {
                // walk x y z [height] [only] [dry] [queue]: a Go to job, started or queued. height: to that Y, not any;
                // only: Walk only; dry: Keep out of water.
                String[] c = rest.split("\\s+");
                BlockPos feet = mc.player.blockPosition();
                BlockPos pos = new BlockPos(coord(c[0], feet.getX()), coord(c[1], feet.getY()), coord(c[2], feet.getZ()));
                var spec = new JobSpec.GoTo(pos, mc.level.dimension(), rest.contains("height"), "dev walk",
                        rest.contains("height") ? JobSpec.Precision.EXACT : JobSpec.Precision.NEAR, 2, rest.contains("only"), rest.contains("dry"));
                var result = rest.contains("queue") ? JelloAi.get().enqueue(spec) : JelloAi.get().start(spec);
                LOGGER.info("walk {} -> {} reason={}", pos, result.outcome(), result.reason());
            }
            case "farm" -> {
                // farm x y z x y z cx cy cz: keep farming the box with the chest at cx cy cz chosen (no command picks one).
                String[] c = rest.split("\\s+");
                BlockPos feet = mc.player.blockPosition();
                BlockPos[] at = new BlockPos[3];
                for (int i = 0; i < 3; i++) {
                    at[i] = new BlockPos(coord(c[i * 3], feet.getX()), coord(c[i * 3 + 1], feet.getY()), coord(c[i * 3 + 2], feet.getZ()));
                }
                var result = JelloAi.get().start(new JobSpec.Farm(at[0], at[1], java.util.List.of(), true, at[2], false, true, "dev farm"));
                LOGGER.info("farm chest={} -> {} reason={}", at[2], result.outcome(), result.reason());
            }
            // pathfarm r: the pathing service's farm (Auto Farm's path), Jello AI's when Baritone isn't there.
            case "pathfarm" -> LOGGER.info("pathfarm {} -> {} active={}", rest, PathingService.get().farm(Integer.parseInt(rest.trim())),
                    JelloAi.get().status().job());
            // window lost|back: the focus event the system sends the game's window, with Pause on Lost Focus on.
            case "window" -> {
                mc.options.pauseOnLostFocus = true;
                try (org.lwjgl.sdl.SDL_Event event = org.lwjgl.sdl.SDL_Event.calloc()) {
                    event.window().type(rest.trim().equals("lost") ? org.lwjgl.sdl.SDLEvents.SDL_EVENT_WINDOW_FOCUS_LOST
                            : org.lwjgl.sdl.SDLEvents.SDL_EVENT_WINDOW_FOCUS_GAINED)
                            .windowID(org.lwjgl.sdl.SDLVideo.SDL_GetWindowID(mc.getWindow().handle()));
                    LOGGER.info("window {} -> {}", rest.trim(), org.lwjgl.sdl.SDLEvents.SDL_PushEvent(event));
                }
            }
            // hold wasd|jump|sneak ..., or hold none: the keyboard's own state, as if the player held those keys.
            case "hold" -> {
                var state = org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyboardState();
                var o = mc.options;
                for (var key : List.of(o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift)) {
                    state.put(((com.mentalfrostbyte.mixin.combat.KeyMappingAccessor) key).sigmaCombat$getKey().getValue(),
                            (byte) (List.of(rest.split("\\s+")).contains(key.getName().replace("key.", "")) ? 1 : 0));
                }
            }
            // set fight|around|boats on|off: the mob and boat settings.
            case "set" -> {
                boolean on = rest.trim().endsWith("on");
                if (rest.trim().startsWith("fight")) {
                    JelloAi.get().settings().setFightMobs(on);
                } else if (rest.trim().startsWith("boats")) {
                    JelloAi.get().settings().setUseBoats(on);
                } else {
                    JelloAi.get().settings().setGoAroundMobs(on);
                }
            }
            // banned on|off: this world counts as a server whose rules ban bots.
            case "banned" -> {
                ((com.mentalfrostbyte.jello.ai.jobs.JelloAiEngine) JelloAi.get()).devBanned(rest.trim().equals("on"));
                LOGGER.info("banned {}: walk {} mine {} farm {}", rest.trim(), JelloAi.get().permission(com.mentalfrostbyte.jello.ai.api.Permission.Activity.WALK).value(),
                        JelloAi.get().permission(com.mentalfrostbyte.jello.ai.api.Permission.Activity.MINE).value(),
                        JelloAi.get().permission(com.mentalfrostbyte.jello.ai.api.Permission.Activity.FARM).value());
            }
            case "guide" -> guide(mc);
            // mobs n: the mobs around the player, now and n times half a second apart. boat n: the same for a crossing, until the job ends.
            case "mobs", "boat" -> {
                Runnable look = a[0].equals("boat") ? () -> boat(mc) : () -> mobs(mc);
                int times = rest.isBlank() ? 1 : Integer.parseInt(rest.trim());
                Thread.ofVirtual().start(() -> {
                    try {
                        for (int i = 0; i < times; i++) {
                            mc.execute(look);
                            Thread.sleep(500);
                            if (a[0].equals("boat") && !JelloAi.get().status().active()) {
                                break;
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            // respawn: the death screen's button.
            case "respawn" -> mc.player.respawn();
            case "status" -> status(mc);
            case "choose" -> {
                // choose <choice>: answers a safety stop or a stuck job (skip_them, take_from_chest, leave_bare, retry, stop…).
                AiChoice choice = AiChoice.valueOf(rest.trim().toUpperCase(java.util.Locale.ROOT));
                var offered = JelloAi.get().status().choices();
                LOGGER.info("choose {} -> {} (offered {})", choice, JelloAi.get().choose(choice), offered);
            }
            case "blocks" -> {
                // blocks x y z x y z: counts of each block state in a box but air, and the player's items (a farm check).
                String[] c = rest.split("\\s+");
                BlockPos feet = mc.player.blockPosition();
                BlockPos from = new BlockPos(coord(c[0], feet.getX()), coord(c[1], feet.getY()), coord(c[2], feet.getZ()));
                BlockPos to = new BlockPos(coord(c[3], feet.getX()), coord(c[4], feet.getY()), coord(c[5], feet.getZ()));
                java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
                for (BlockPos p : BlockPos.betweenClosed(from, to)) {
                    var state = mc.level.getBlockState(p);
                    if (!state.isAir()) {
                        String name = state.toString().replace("Block{minecraft:", "").replace("}", "");
                        counts.merge(name.replaceAll("moisture=\\d,?|,?distance=\\d", "").replace("[]", ""), 1, Integer::sum);
                    }
                }
                LOGGER.info("blocks {}..{}: {}", from, to, counts);
                if (counts.values().stream().mapToInt(Integer::intValue).sum() <= 8) {
                    for (BlockPos p : BlockPos.betweenClosed(from, to)) {
                        if (!mc.level.getBlockState(p).isAir()) {
                            LOGGER.info("block {} {}", p.toShortString(), mc.level.getBlockState(p).getBlock());
                        }
                    }
                }
                java.util.Map<String, Integer> items = new java.util.TreeMap<>();
                for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                    var stack = mc.player.getInventory().getItem(i);
                    if (!stack.isEmpty()) {
                        items.merge(stack.getItem().toString(), stack.getCount(), Integer::sum);
                    }
                }
                LOGGER.info("items: {}", items);
                var server = mc.getSingleplayerServer();
                var dim = mc.level.dimension();
                if (server != null) {
                    server.execute(() -> {
                        var level = server.getLevel(dim);
                        for (BlockPos p : BlockPos.betweenClosed(from, to)) {
                            if (level != null && level.getBlockEntity(p) instanceof net.minecraft.world.Container box) {
                                java.util.Map<String, Integer> in = new java.util.TreeMap<>();
                                for (int i = 0; i < box.getContainerSize(); i++) {
                                    var stack = box.getItem(i);
                                    if (!stack.isEmpty()) {
                                        in.merge(stack.getItem().toString(), stack.getCount(), Integer::sum);
                                    }
                                }
                                LOGGER.info("container {}: {}", p, in);
                            }
                        }
                    });
                }
            }
            default -> throw new UnsupportedOperationException("ai engine " + a[0]);
        }
    }

    /** A number, or "~" / "~n" from the player's own coordinate. */
    private static int coord(String s, int base) {
        return s.startsWith("~") ? base + (s.length() > 1 ? Integer.parseInt(s.substring(1)) : 0) : Integer.parseInt(s);
    }

    /** A guided farm: its counts and marks, and whether anything touched the player's keys, view, hands or place. */
    private static void guide(Minecraft mc) {
        AiStatus s = JelloAi.get().status();
        var route = JelloAi.get().route();
        var f = s.farming();
        List<String> keys = java.util.Arrays.stream(mc.options.keyMappings).filter(net.minecraft.client.KeyMapping::isDown)
                .map(net.minecraft.client.KeyMapping::getName).toList();
        LOGGER.info("guide: {} farm={} row={} toBreak={} toPlace={}", s.phase(), f == null ? null : f.stage() + " cut " + f.harvested()
                        + " planted " + f.replanted() + " of " + f.ripeFound() + " round " + f.round() + " " + f.crop(),
                route.path().isEmpty() ? "none" : route.path().getFirst().toShortString() + " to " + route.path().getLast().toShortString(),
                route.toBreak().size(), route.toPlace().stream().map(BlockPos::toShortString).toList());
        LOGGER.info("guide player: {} yaw={} pitch={} slot={} swinging={} keys={}", mc.player.position(), mc.player.getYRot(),
                mc.player.getXRot(), mc.player.getInventory().getSelectedSlot(), mc.player.isSwinging(), keys);
    }

    /** The mobs within 24 blocks, how far and how hurt they are, and the player's own health. */
    private static void mobs(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        List<String> near = mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(24),
                        e -> e instanceof net.minecraft.world.entity.Mob).stream()
                .map(e -> String.format("%s %.1fm %.0fhp", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(),
                        e.distanceTo(mc.player), ((net.minecraft.world.entity.Mob) e).getHealth())).toList();
        AiStatus s = JelloAi.get().status();
        LOGGER.info("mobs: at {} health={} held={} {} msg={} near={}", mc.player.blockPosition().toShortString(), mc.player.getHealth(),
                mc.player.getMainHandItem().getItem(), s.phase(), s.message(), near);
    }

    /** Where the player is, what they sit in, and the boats they carry and left around. */
    private static void boat(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        int carried = 0;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            var stack = mc.player.getInventory().getItem(i);
            carried += stack.is(net.minecraft.tags.ItemTags.BOATS) ? stack.getCount() : 0;
        }
        int around = mc.level.getEntitiesOfClass(net.minecraft.world.entity.vehicle.boat.AbstractBoat.class,
                mc.player.getBoundingBox().inflate(40)).size();
        AiStatus s = JelloAi.get().status();
        LOGGER.info("boat: at {} in={} yaw={} carried={} around={} held={} {} {}/{} eta={} msg={}",
                String.format("%.1f %.1f %.1f", mc.player.getX(), mc.player.getY(), mc.player.getZ()), mc.player.isPassenger(),
                Math.round(mc.player.getVehicle() == null ? mc.player.getYRot() : mc.player.getVehicle().getYRot()), carried, around,
                mc.player.getMainHandItem().getItem(), s.phase(), s.step(), s.steps(), Math.round(s.etaTicks()), s.message());
    }

    private static void status(Minecraft mc) {
        AiStatus s = JelloAi.get().status();
        LOGGER.info("jello: phase={} job={} msg={} step={}/{} eta={} left={} safety={} stuck={} engine={}", s.phase(),
                s.job() == null ? null : s.job().label(), s.message(), s.step(), s.steps(), Math.round(s.etaTicks()),
                Math.round(s.distanceLeft()), s.safetyStop(), s.stuck() == null ? null : s.stuck().reason(), s.engine());
        if (mc.player != null) {
            LOGGER.info("world: paused={} focused={} screen={} menu={} pos={} food={} held={}", mc.isPaused(), mc.getWindow().isFocused(),
                    mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName(), mc.player.containerMenu.containerId,
                    mc.player.blockPosition().toShortString(), mc.player.getFoodData().getFoodLevel(), mc.player.getMainHandItem());
        }
        if (com.mentalfrostbyte.jello.visuals.VisualsHooks.camera != null) {
            LOGGER.info("camera: {} captures={}", com.mentalfrostbyte.jello.visuals.VisualsHooks.camera.position(1),
                    com.mentalfrostbyte.jello.visuals.VisualsHooks.camera.capturesMovement());
        }
        if (s.mining() != null) {
            LOGGER.info("jello mining: {}", s.mining());
        }
        if (s.goal() != null) {
            s.goal().log().forEach(l -> LOGGER.info("jello goal: {} {}{}", l.kind(), l.text(), l.why() == null ? "" : " (" + l.why() + ")"));
        }
        if (s.farming() != null) {
            var f = s.farming();
            LOGGER.info("jello farming: {} harvested={} replanted={} ripeFound={} replantsLeft={} crop={} round={} wait={}s ({}) chest={} {}m byCrop={} marks={}/{}",
                    f.stage(), f.harvested(), f.replanted(), f.ripeFound(), f.replantsLeft(), f.crop(), f.round(),
                    Math.round(f.waitTicks() / 20), f.waitCrop(), f.chest(), Math.round(f.chestDistance()), f.byCrop(),
                    JelloAi.get().route().toBreak().size(), JelloAi.get().route().toPlace().size());
        }
        List<JobRecord> history = JelloAi.get().history();
        for (JobRecord r : history.subList(0, Math.min(3, history.size()))) {
            LOGGER.info("jello last: {} {} reason={} walked={} loot={} took={}s", r.spec().label(), r.outcome(), r.reason(),
                    Math.round(r.walked()), r.loot(), (r.endedAtMs() - r.startedAtMs()) / 1000);
        }
        PathStatus p = PathingService.get().status();
        LOGGER.info("pathing: {} available={} state={} process={} goal={} msg={}", PathingService.get().backendName(),
                PathingService.get().isAvailable(), p.state(), p.process(), p.goal(), p.message());
        if (mc.player != null) {
            ElytraFlight flight = ElytraFlight.get();
            LOGGER.info("elytra: ready={} why={} flying={} ending={} phase={} left={} eta={}", flight.ready(),
                    flight.unavailableReason(), flight.flying(), flight.lastEnding(), flight.view().phase(),
                    (int) flight.view().distanceLeft(), flight.view().etaSeconds());
            LOGGER.info("player: at {} health={} food={} air={} inWater={} underWater={} xyz={} swimming={} sprinting={}",
                    mc.player.blockPosition(), mc.player.getHealth(), mc.player.getFoodData().getFoodLevel(),
                    mc.player.getAirSupply(), mc.player.isInWater(), mc.player.isUnderWater(),
                    String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", mc.player.getX(), mc.player.getY(), mc.player.getZ()),
                    mc.player.isSwimming(), mc.player.isSprinting());
            RouteView r = JelloAi.get().route();
            StringBuilder path = new StringBuilder();
            for (int i = Math.max(0, r.index() - 2); i < Math.min(r.path().size(), r.index() + 12); i++) {
                BlockPos at = r.path().get(i);
                path.append(i == r.index() ? " [" : " ").append(at.getX()).append(',').append(at.getY()).append(',')
                        .append(at.getZ()).append(i == r.index() ? "]" : "");
            }
            LOGGER.info("route: {} {}/{}{}", r.state(), r.index(), r.path().size(), path);
        }
    }
}
