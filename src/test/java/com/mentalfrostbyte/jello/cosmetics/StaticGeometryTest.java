package com.mentalfrostbyte.jello.cosmetics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The recorded hats and halo rings replay exactly what the model code sends, vertex for vertex, bit for bit. */
class StaticGeometryTest {
    private static final class Recorder implements Mesh.Sink {
        final List<Integer> bits = new ArrayList<>();

        @Override
        public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
            for (float f : new float[]{x, y, z, u, v, nx, ny, nz}) {
                this.bits.add(Float.floatToRawIntBits(f));
            }
            this.bits.add(argb);
        }
    }

    @Test
    void hatsReplayTheirModel() {
        for (Cosmetic hat : Cosmetic.of(CosmeticCategory.HATS)) {
            Recorder direct = new Recorder();
            CosmeticModels.hat(new Mesh(direct), hat);
            Recorder replayed = new Recorder();
            StaticGeometry.hat(hat).replay(replayed);
            assertTrue(direct.bits.size() > 0, hat.id());
            assertEquals(direct.bits, replayed.bits, hat.id());
        }
    }

    @Test
    void haloRingsReplayTheirModel() {
        for (Cosmetic halo : Cosmetic.of(CosmeticCategory.HALOS)) {
            for (boolean far : new boolean[]{false, true}) {
                Recorder direct = new Recorder();
                HaloModel.draw(new Mesh(direct), halo, far, CosmeticPass.CUTOUT, 0.0F);
                Recorder replayed = new Recorder();
                StaticGeometry.ring(halo, far).replay(replayed);
                assertTrue(direct.bits.size() > 0, halo.id());
                assertEquals(direct.bits, replayed.bits, halo.id() + (far ? " far" : ""));
            }
        }
    }
}
