package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.KeybindSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Marker (render wave, no upstream code): box and sphere guides for building, in block units. Place one with the
 * "Place key" on the block you look at (Shape and Size below), or with {@code .marker} (corners, a radius, coordinates;
 * see {@code command.impl.MarkerCommand}). Markers belong to the dimension they were placed in and last until removed
 * or the game closes.
 * <p>Look follows the other world modules. A box is its blocks' outline: an α .06 fill and a .6 wire. A sphere is the
 * outer surface of the blocks a builder would place (every block whose centre is within Radius + ½ of the centre's),
 * filled at α .14, with three .6 rings around its middle so the shape reads at a glance. Through walls unless
 * "Depth" is on.
 */
public class Marker extends Module {
    public static final String BOX = "Box";
    public static final String SPHERE = "Sphere";
    public static final int MAX_RADIUS = 32;
    public static final int MAX_BOX = 256;

    /** Every marker placed this session, oldest first. Client thread only. */
    private static final List<Mark> MARKS = new ArrayList<>();

    private final ModeSetting shape;
    private final NumberSetting<Float> size;
    private final KeybindSetting placeKey;
    private final BooleanSetting depth;
    private final ColorSetting color;

    /** A box from {@code min} to {@code max} (blocks, inclusive) or a sphere of {@code radius} around {@code min}. */
    public record Mark(boolean sphere, BlockPos min, BlockPos max, int radius, ResourceKey<Level> dimension, List<int[]> faces) {
        public static Mark box(BlockPos a, BlockPos b, ResourceKey<Level> dimension) {
            BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
            BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
            return new Mark(false, min, max, 0, dimension, List.of());
        }

        public static Mark sphere(BlockPos center, int radius, ResourceKey<Level> dimension) {
            return new Mark(true, center, center, radius, dimension, sphereFaces(radius));
        }

        public String describe() {
            return this.sphere
                    ? JelloText.t("modtext.marker.describeSphere", "sphere r{0} at {1}", this.radius, this.min.toShortString())
                    : JelloText.t("modtext.marker.describeBox", "box {0} to {1}", this.min.toShortString(), this.max.toShortString());
        }
    }

    public Marker() {
        super(ModuleCategory.RENDER, "Marker", "Box and sphere guides for building");
        this.registerSetting(this.shape = new ModeSetting("Shape", "What the Place key puts down", 0, BOX, SPHERE));
        this.registerSetting(this.size = new NumberSetting<>("Size", "Box width, or sphere radius, in blocks", 5.0F, 1.0F, MAX_RADIUS, 1.0F));
        this.registerSetting(this.placeKey = new KeybindSetting("Place key", "Places a marker on the block you look at"));
        this.registerSetting(this.depth = new BooleanSetting("Depth", "Hides markers behind blocks", false));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", 0xFF3BC8FF));
    }

    /** The markers, oldest first (read only). */
    public static List<Mark> marks() {
        return Collections.unmodifiableList(MARKS);
    }

    public static void add(Mark mark) {
        MARKS.add(mark);
    }

    /** Removes the marker at {@code index} (0 is the oldest); false if there is none. */
    public static boolean remove(int index) {
        if (index < 0 || index >= MARKS.size()) {
            return false;
        }

        MARKS.remove(index);
        return true;
    }

    public static void clear() {
        MARKS.clear();
    }

    /** The block you look at, or the one you stand in. */
    public static BlockPos target() {
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            return block.getBlockPos();
        }

        return mc.player.blockPosition();
    }

    @EventTarget
    public void onKey(EventKeyPress event) {
        if (event.isPressed() || mc.player == null || mc.level == null || !this.placeKey.isBound()
                || this.placeKey.getKey().getValue() != event.getKey()) {
            return;
        }

        BlockPos at = target();
        int n = Math.round(this.size.getCurrentValue());
        if (SPHERE.equals(this.shape.getCurrentValue())) {
            add(Mark.sphere(at, n, mc.level.dimension()));
        } else {
            // An n-wide cube standing on the block you look at, centred on it.
            BlockPos min = at.offset(-(n - 1) / 2, 1, -(n - 1) / 2);
            add(Mark.box(min, min.offset(n - 1, n - 1, n - 1), mc.level.dimension()));
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        if (MARKS.isEmpty() || mc.level == null) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue();
        ResourceKey<Level> dimension = mc.level.dimension();
        try (Ui6World world = Ui6World.begin()) {
            world.depth(this.depth.getCurrentValue()).lineWidth(2.0F);
            for (Mark mark : MARKS) {
                if (mark.dimension() != dimension) {
                    continue;
                }

                if (mark.sphere()) {
                    drawSphere(world, mark, cam, base);
                } else {
                    AABB box = new AABB(mark.min().getX(), mark.min().getY(), mark.min().getZ(),
                            mark.max().getX() + 1.0, mark.max().getY() + 1.0, mark.max().getZ() + 1.0).move(-cam.x, -cam.y, -cam.z);
                    world.box(box, RenderUtil.applyAlpha(base, 0.06F));
                    world.wireBox(box, RenderUtil.applyAlpha(base, 0.6F));
                }
            }
        }
    }

    private static void drawSphere(Ui6World world, Mark mark, Vec3 cam, int base) {
        double cx = mark.min().getX() + 0.5 - cam.x;
        double cy = mark.min().getY() + 0.5 - cam.y;
        double cz = mark.min().getZ() + 0.5 - cam.z;
        int fill = RenderUtil.applyAlpha(base, 0.14F);
        world.start(Ui6World.Mode.QUADS);
        for (int[] face : mark.faces()) {
            double x = cx - 0.5 + face[0], y = cy - 0.5 + face[1], z = cz - 0.5 + face[2];
            Direction side = Direction.from3DDataValue(face[3]);
            quad(world, side, x, y, z, fill);
        }
        world.end();

        // Three rings through the middle: horizontal, and two upright ones.
        int wire = RenderUtil.applyAlpha(base, 0.6F);
        double r = mark.radius() + 0.5;
        world.circle(cx, cy, cz, r, wire);
        for (int axis = 0; axis < 2; axis++) {
            world.start(Ui6World.Mode.LINE_LOOP);
            for (int i = 0; i < 72; i++) {
                double a = Math.PI * 2.0 * i / 72.0;
                double u = Math.cos(a) * r, v = Math.sin(a) * r;
                if (axis == 0) {
                    world.vertex(cx + u, cy + v, cz, wire);
                } else {
                    world.vertex(cx, cy + v, cz + u, wire);
                }
            }
            world.end();
        }
    }

    /** The face of the unit block at {@code (x, y, z)} on {@code side}, as four corners. */
    private static void quad(Ui6World world, Direction side, double x, double y, double z, int color) {
        double x1 = x + 1.0, y1 = y + 1.0, z1 = z + 1.0;
        switch (side) {
            case DOWN -> corners(world, color, x, y, z, x1, y, z, x1, y, z1, x, y, z1);
            case UP -> corners(world, color, x, y1, z, x, y1, z1, x1, y1, z1, x1, y1, z);
            case NORTH -> corners(world, color, x, y, z, x, y1, z, x1, y1, z, x1, y, z);
            case SOUTH -> corners(world, color, x, y, z1, x1, y, z1, x1, y1, z1, x, y1, z1);
            case WEST -> corners(world, color, x, y, z, x, y, z1, x, y1, z1, x, y1, z);
            case EAST -> corners(world, color, x1, y, z, x1, y1, z, x1, y1, z1, x1, y, z1);
        }
    }

    private static void corners(Ui6World world, int color, double... v) {
        for (int i = 0; i < 12; i += 3) {
            world.vertex(v[i], v[i + 1], v[i + 2], color);
        }
    }

    /**
     * The outer faces of a block sphere of {@code radius}: offsets from the centre block plus the side
     * ({@link Direction#get3DDataValue}) of each face whose neighbour is outside the sphere.
     */
    static List<int[]> sphereFaces(int radius) {
        double limit = (radius + 0.5) * (radius + 0.5);
        Set<Long> inside = new HashSet<>();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    if (x * x + y * y + z * z <= limit) {
                        inside.add(BlockPos.asLong(x, y, z));
                    }
                }
            }
        }

        List<int[]> faces = new ArrayList<>();
        for (long packed : inside) {
            int x = BlockPos.getX(packed), y = BlockPos.getY(packed), z = BlockPos.getZ(packed);
            for (Direction side : Direction.values()) {
                if (!inside.contains(BlockPos.asLong(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ()))) {
                    faces.add(new int[]{x, y, z, side.get3DDataValue()});
                }
            }
        }

        return List.copyOf(faces);
    }
}
