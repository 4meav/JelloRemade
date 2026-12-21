package com.mentalfrostbyte.jello.ui6.gfx;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Ui6WorldTest {
    /** Checksum of {@link #draw} on the canvas before its arrays were pooled; the assembled vertices must not change. */
    private static final long GOLDEN = 2752360506616994038L;

    private static Ui6World canvas() {
        Matrix4f view = new Matrix4f().rotateX(0.35F).rotateY(-0.8F);
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 1920.0F / 1080.0F, 0.05F, 512.0F).mul(view);
        return Ui6World.forTest(projection, view, 1920, 1080);
    }

    /** Lines in front of, across and behind the camera, fills, a mask and the state switches. */
    private static void draw(Ui6World world) {
        for (int i = 0; i < 40; i++) {
            double x = (i % 7) * 1.7 - 5.0, y = (i % 3) - 1.5, z = (i / 7) * 2.3 - 4.0;
            world.lineWidth(1 + i % 4).wireBox(new AABB(x, y, z, x + 0.9, y + 1.8, z + 0.6), 0xFF000000 | i * 0x050A0F);
        }

        world.wireBox(new AABB(-1, -1, -1, 1, 1, 1), 0x80FF8040);
        world.mask(() -> world.box(new AABB(2, 0, -5, 3, 2, -4), -1));
        world.clip(Ui6World.Clip.OUTSIDE_MASK).lineWidth(3).wireBox(new AABB(2, 0, -5, 3, 2, -4), 0xFF00FF00);
        world.clip(Ui6World.Clip.NONE).depth(true).box(new AABB(-3, -2, -6, -2, -1, -5), 0x6633AAFF);
        world.additive(true).circle(0, -1, 0, 4.5, 0xFFFFFFFF);
        world.disc(1, -1, 2, 2.0, 0x40FF0000);
        world.additive(false).depth(false).line(-10, 0, -10, 10, 0, 10, 0xFF123456);
        world.line(0, 0, -0.01, 0, 0, -50, 0xFFABCDEF);
        world.start(Ui6World.Mode.TRIANGLE_STRIP);
        for (int i = 0; i < 9; i++) {
            world.vertex(i * 0.5 - 2, (i & 1) * 0.7, 3 + i * 0.1, 0xFF000000 | i * 0x111111);
        }

        world.end();
    }

    private static long checksum(Ui6World world) {
        long hash = world.count;
        for (int i = 0; i < world.count * 7; i++) {
            hash = hash * 31 + Float.floatToRawIntBits(world.data[i]);
        }

        for (int i = 0; i < world.count; i++) {
            hash = hash * 31 + world.colors[i];
        }

        hash = hash * 31 + world.batchShape().hashCode();
        return hash;
    }

    @Test
    void assemblesTheSameVerticesAsBefore() {
        Ui6World world = canvas();
        draw(world);
        assertEquals(GOLDEN, checksum(world));
        world.release();
    }

    @Test
    void aReusedCanvasAssemblesTheSameAsAFreshOne() {
        Ui6World first = canvas();
        draw(first);
        long fresh = checksum(first);
        first.release();
        for (int round = 0; round < 3; round++) {
            // a canvas that grows the pooled arrays, then one that gets them back
            Ui6World big = canvas();
            for (int i = 0; i < 400; i++) {
                big.wireBox(new AABB(i * 0.1, 0, -6, i * 0.1 + 1, 1, -5), -1);
            }

            big.release();
            Ui6World again = canvas();
            draw(again);
            assertEquals(fresh, checksum(again));
            again.release();
        }
    }
}
