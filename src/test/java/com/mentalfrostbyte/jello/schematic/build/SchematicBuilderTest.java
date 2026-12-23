package com.mentalfrostbyte.jello.schematic.build;

import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Build with Baritone" on CR-SCHEM-1: what {@link SchematicBuilder} asks of {@link PathingService}. */
class SchematicBuilderTest {
    private static final BlockPos ORIGIN = new BlockPos(10, 64, 20);
    private static final BuildProgress HALF = new BuildProgress(4L, 2L, 2L, 0L, 0L, 0L, true);
    private static final BuildProgress ALL = new BuildProgress(4L, 4L, 0L, 0L, 0L, 0L, true);

    private final SchematicBuilder builder = SchematicBuilder.get();
    private StubPathing pathing;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void install() {
        this.pathing = new StubPathing();
        PathingService.install(this.pathing.proxy());
        this.builder.stop();
        this.builder.clearFinished();
        this.pathing.calls.clear();
    }

    @AfterEach
    void uninstall() {
        this.builder.stop();
        this.builder.clearFinished();
        PathingService.install(null);
    }

    private static PlacementView view() {
        Schematic schematic = new Schematic.Builder("hut", SchematicFormat.SPONGE, 0, 0, 0, 3, 2, 2)
                .set(0, 0, 0, Blocks.STONE.defaultBlockState())
                .set(2, 1, 1, Blocks.GLASS.defaultBlockState())
                .build();
        Placement placement = new Placement(UUID.randomUUID(), "hut.schem", "local:test|minecraft:overworld", ORIGIN);
        placement.setRotation(Rotation.CLOCKWISE_90);
        return new PlacementView(schematic, placement);
    }

    @Test
    void placementViewIsTheBuildSpec() {
        PlacementView view = view();
        BlockPos min = view.min();
        BlockPos max = view.max();
        assertEquals(new Vec3i(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1), view.size());
        assertEquals(new Vec3i(2, 2, 3), view.size(), "rotated 90 degrees: x and z swap");
        assertSame(Blocks.STONE.defaultBlockState(), view.desiredAt(ORIGIN.getX(), ORIGIN.getY(), ORIGIN.getZ()));
    }

    @Test
    void buildPauseResumeStop() {
        PlacementView view = view();
        assertTrue(this.builder.start(view, true));
        assertEquals(List.of("buildSchematic hut clearAir=true", "resume owner"), this.pathing.calls);
        assertSame(view, this.pathing.spec);
        assertSame(SchematicBuilder.State.BUILDING, this.builder.state());
        assertSame(view, this.builder.building());

        this.pathing.calls.clear();
        this.builder.pause();
        assertSame(SchematicBuilder.State.PAUSED, this.builder.state());
        assertTrue(this.pathing.owners.contains(this.builder), "the pause is owned by the builder");
        this.builder.tick(HALF);
        assertSame(SchematicBuilder.State.PAUSED, this.builder.state());

        this.builder.resume();
        assertSame(SchematicBuilder.State.BUILDING, this.builder.state());
        assertTrue(this.pathing.owners.isEmpty());

        this.pathing.calls.clear();
        this.builder.stop();
        assertEquals(List.of("stop"), this.pathing.calls);
        assertSame(SchematicBuilder.State.STOPPED, this.builder.state());
        assertNull(this.builder.building());
    }

    @Test
    void otherOwnersKeepTheirPause() {
        Object killAura = new Object();
        this.builder.start(view(), false);
        PathingService.get().pause(killAura);
        this.builder.tick(HALF);
        assertSame(SchematicBuilder.State.BUILDING, this.builder.state(), "only the builder's own pause shows as PAUSED");
        this.builder.pause();
        this.builder.resume();
        assertEquals(Set.of(killAura), this.pathing.owners);
    }

    @Test
    void hubResumeIsNoticed() {
        this.builder.start(view(), false);
        this.builder.pause();
        this.pathing.owners.clear();
        this.builder.tick(HALF);
        assertSame(SchematicBuilder.State.BUILDING, this.builder.state());
    }

    @Test
    void endIsNoticedAfterTheGrace() {
        this.builder.start(view(), false);
        this.pathing.building = false;
        for (int i = 0; i < 40; i++) {
            this.builder.tick(ALL);
        }
        assertSame(SchematicBuilder.State.BUILDING, this.builder.state(), "Baritone gets 40 ticks to pick the build up");
        this.builder.tick(ALL);
        assertSame(SchematicBuilder.State.DONE, this.builder.state());

        this.builder.start(view(), false);
        this.builder.pause();
        this.pathing.building = false;
        for (int i = 0; i < 41; i++) {
            this.builder.tick(HALF);
        }
        assertSame(SchematicBuilder.State.STOPPED, this.builder.state());
        assertTrue(this.pathing.owners.isEmpty(), "a build that ended while paused lets go of its pause");
    }

    @Test
    void unavailable() {
        this.pathing.available = false;
        assertFalse(this.builder.isAvailable());
        assertEquals("No Baritone", this.builder.unavailableReason());
        assertEquals("None", this.builder.backendName());
        assertFalse(this.builder.start(view(), false));
        assertSame(SchematicBuilder.State.IDLE, this.builder.state());
        assertTrue(this.pathing.calls.isEmpty());

        this.pathing.available = true;
        assertNull(this.builder.unavailableReason());
        assertEquals("Baritone 1.20.0", this.builder.backendName());
    }

    /** The parts of SigmaPathingService the builder uses: per-owner pause, stop drops every pause. */
    private static final class StubPathing {
        final List<String> calls = new ArrayList<>();
        final Set<Object> owners = new LinkedHashSet<>();
        boolean available = true;
        boolean building;
        BuildSpec spec;

        PathingService proxy() {
            return (PathingService) Proxy.newProxyInstance(PathingService.class.getClassLoader(), new Class<?>[]{PathingService.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "isAvailable" -> this.available;
                        case "unavailableReason" -> this.available ? null : "No Baritone";
                        case "buildEngineName" -> this.available ? "Baritone 1.20.0" : "Guide";
                        case "buildSchematic" -> {
                            this.calls.add("buildSchematic " + args[0] + " clearAir=" + args[2]);
                            this.spec = (BuildSpec) args[1];
                            this.building = true;
                            yield true;
                        }
                        case "isBuilding" -> this.building;
                        case "isPaused" -> !this.owners.isEmpty();
                        case "pause" -> {
                            this.owners.add(args[0]);
                            yield null;
                        }
                        case "resume" -> {
                            this.calls.add("resume owner");
                            this.owners.remove(args[0]);
                            yield null;
                        }
                        case "stop" -> {
                            this.calls.add("stop");
                            this.owners.clear();
                            this.building = false;
                            yield null;
                        }
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }
}
