package com.mentalfrostbyte.jello.cosmetics;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The wing and halo models stay cheap and well formed, the Wardrobe thumbnails are pictures of them, and the wings move
 * as they should. With the environment variable {@code COSMETICS_BAKE=1} the thumbnails are rendered into the
 * resources instead of checked: {@code COSMETICS_BAKE=1 ./gradlew test --tests '*CosmeticModelsTest*'}.
 */
class CosmeticModelsTest {
    private static final String THUMBNAILS = "src/main/resources/assets/sigma/gui/jello/cosmetics";

    private static List<Cosmetic> thumbnailed() {
        List<Cosmetic> all = new ArrayList<>();
        for (CosmeticCategory category : CosmeticCategory.values()) {
            all.addAll(Cosmetic.of(category));
        }
        return all;
    }

    @Test
    void thumbnailsArePicturesOfTheModels() throws IOException {
        boolean bake = "1".equals(System.getenv("COSMETICS_BAKE"));
        for (Cosmetic cosmetic : thumbnailed()) {
            int size = CosmeticThumbnails.SIZE;
            int[] rendered = CosmeticThumbnails.render(cosmetic);
            if (bake) {
                BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                image.setRGB(0, 0, size, size, rendered, 0, size);
                File file = new File(THUMBNAILS, cosmetic.id() + ".png");
                file.getParentFile().mkdirs();
                ImageIO.write(image, "png", file);
                continue;
            }
            try (InputStream in = CosmeticModelsTest.class.getResourceAsStream("/assets/sigma/gui/jello/cosmetics/" + cosmetic.id() + ".png")) {
                assertNotNull(in, "no thumbnail for " + cosmetic.id() + " (bake them: COSMETICS_BAKE=1)");
                BufferedImage image = ImageIO.read(in);
                assertEquals(size, image.getWidth());
                int[] baked = image.getRGB(0, 0, size, size, null, 0, size);
                // the same picture, give or take rounding in the maths
                long total = 0;
                int off = 0;
                for (int i = 0; i < baked.length; i++) {
                    int d = 0;
                    for (int shift = 0; shift < 32; shift += 8) {
                        d = Math.max(d, Math.abs((baked[i] >>> shift & 255) - (rendered[i] >>> shift & 255)));
                    }
                    total += d;
                    if (d > 24) {
                        off++;
                    }
                }
                assertTrue(total / (double) baked.length < 1.5 && off < baked.length / 100,
                        cosmetic.id() + "'s thumbnail is out of date (bake them again: COSMETICS_BAKE=1)");
            }
        }
    }

    /**
     * The launcher's Wardrobe draws these same models ({@link CosmeticExport}); with {@code COSMETICS_EXPORT=1} they are
     * written into the launcher instead of checked: {@code COSMETICS_EXPORT=1 ./gradlew test --tests '*CosmeticModelsTest*'}.
     */
    @Test
    void theLauncherHasTheGameModels() throws IOException {
        byte[] models = CosmeticExport.models();
        int size = CosmeticAtlas.SIZE;
        int[] atlas = CosmeticAtlas.pixels();
        File modelsFile = new File(CosmeticExport.MODELS);
        File atlasFile = new File(CosmeticExport.ATLAS);
        if ("1".equals(System.getenv("COSMETICS_EXPORT"))) {
            modelsFile.getParentFile().mkdirs();
            Files.write(modelsFile.toPath(), models);
            BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, size, size, atlas, 0, size);
            ImageIO.write(image, "png", atlasFile);
            return;
        }
        String stale = " is out of date (export again: COSMETICS_EXPORT=1)";
        assertTrue(modelsFile.isFile() && atlasFile.isFile(), "the launcher has no cosmetic models" + stale);
        byte[] baked = Files.readAllBytes(modelsFile.toPath());
        assertEquals(models.length, baked.length, CosmeticExport.MODELS + stale);
        // the same models, give or take rounding in the maths
        int differ = 0;
        for (int i = 0; i < models.length; i++) {
            if (models[i] != baked[i]) {
                differ++;
            }
        }
        assertTrue(differ < models.length / 200, CosmeticExport.MODELS + stale);
        BufferedImage image = ImageIO.read(atlasFile);
        int[] bakedAtlas = image.getRGB(0, 0, size, size, null, 0, size);
        int off = 0;
        for (int i = 0; i < atlas.length; i++) {
            for (int shift = 0; shift < 32; shift += 8) {
                if (Math.abs((atlas[i] >>> shift & 255) - (bakedAtlas[i] >>> shift & 255)) > 2) {
                    off++;
                    break;
                }
            }
        }
        assertTrue(off < atlas.length / 500, CosmeticExport.ATLAS + stale);
    }

    @Test
    void modelsAreCheapAndLitFromTheRightSide() {
        CosmeticRaster raster = new CosmeticRaster();
        Mesh mesh = new Mesh(raster);
        WingPose pose = new WingPose();
        for (Cosmetic wings : Cosmetic.of(CosmeticCategory.WINGS)) {
            for (float spread : new float[]{0.0F, 0.5F, 1.0F}) {
                int near = 0;
                for (boolean far : new boolean[]{false, true}) {
                    raster.reset();
                    pose.set(spread, 0.2F);
                    for (CosmeticPass pass : CosmeticPass.values()) {
                        WingRig.draw(mesh, wings, pose, far, pass);
                    }
                    int count = raster.vertexCount();
                    assertTrue(count > 0, wings.id());
                    assertEquals(0, raster.windingMismatches(), wings.id() + " has faces wound against their normals");
                    if (far) {
                        assertTrue(count < near, wings.id() + " draws no less far away");
                    } else {
                        near = count;
                        assertTrue(count <= 640, wings.id() + " has " + count + " vertices");
                    }
                }
            }
        }
        for (Cosmetic halo : Cosmetic.of(CosmeticCategory.HALOS)) {
            raster.reset();
            HaloModel.draw(mesh, halo, false, CosmeticPass.CUTOUT, 1.0F);
            int ring = raster.vertexCount();
            assertEquals(0, raster.windingMismatches(), halo.id());
            HaloModel.draw(mesh, halo, false, CosmeticPass.GLOW, 1.0F);
            int glow = raster.vertexCount() - ring;
            assertTrue(ring <= 800 && glow <= 400, halo.id() + " has " + ring + " + " + glow + " vertices");
        }
        for (Cosmetic hat : Cosmetic.of(CosmeticCategory.HATS)) {
            raster.reset();
            CosmeticModels.hat(mesh, hat);
            assertEquals(0, raster.windingMismatches(), hat.id());
        }
    }

    @Test
    void drawingAllocatesNothing() {
        Mesh mesh = new Mesh((x, y, z, argb, u, v, nx, ny, nz) -> {
        });
        WingPose pose = new WingPose().set(0.7F, 0.3F);
        // the loop's own lists and arrays made up front, so only the drawing is measured
        Cosmetic[] wings = Cosmetic.of(CosmeticCategory.WINGS).toArray(new Cosmetic[0]);
        Cosmetic[] halos = Cosmetic.of(CosmeticCategory.HALOS).toArray(new Cosmetic[0]);
        CosmeticPass[] passes = CosmeticPass.values();
        Runnable frame = () -> {
            for (int w = 0; w < wings.length; w++) {
                for (int p = 0; p < passes.length; p++) {
                    WingRig.draw(mesh, wings[w], pose, false, passes[p]);
                }
            }
            for (int h = 0; h < halos.length; h++) {
                for (int p = 0; p < passes.length; p++) {
                    HaloModel.draw(mesh, halos[h], false, passes[p], 1.0F);
                }
            }
        };
        for (int i = 0; i < 200; i++) {
            frame.run();
        }
        if (!(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean threads) || !threads.isThreadAllocatedMemorySupported()) {
            return;
        }
        long id = Thread.currentThread().threadId();
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < 100; i++) {
            frame.run();
        }
        long allocated = threads.getThreadAllocatedBytes(id) - before;
        assertTrue(allocated < 4096, "drawing 100 frames of wings and halos allocated " + allocated + " bytes");
    }

    @Test
    void wingsFoldOnTheGroundAndOpenInTheAir() {
        WingMotion motion = new WingMotion();
        step(motion, 1.0F, false, false, false, false, 0.0F, true);
        assertTrue(motion.pose.spread < 0.01F, "folded while walking");
        step(motion, 0.05F, true, false, false, false, 0.4F, true);
        step(motion, 0.5F, true, false, false, false, -0.3F, true);
        assertTrue(motion.pose.spread > 0.99F, "open when falling");
        step(motion, 1.0F, false, false, false, false, 0.0F, true);
        assertTrue(motion.pose.spread < 0.01F, "folded again on landing");

        step(motion, 1.0F, false, false, true, false, 0.0F, true);
        assertTrue(motion.pose.sweep > 0.99F, "swept back while sprinting");
        step(motion, 1.0F, false, false, false, true, 0.0F, true);
        assertTrue(motion.pose.tuck > 0.99F && motion.pose.sweep < 0.01F, "tucked while sneaking");
    }

    @Test
    void jumpingBeatsDownAndFlyingFlaps() {
        WingMotion motion = new WingMotion();
        step(motion, 0.5F, false, false, false, false, 0.0F, false);
        motion.update(0.016F, 0.0F, true, false, false, false, false, 0.42F, false);
        float start = motion.pose.flap;
        step(motion, WingMotion.JUMP_SECONDS - 0.05F, true, false, false, false, 0.2F, false);
        assertTrue(start > 0.0F && motion.pose.flap < start, "the jump's beat goes down");

        float low = Float.MAX_VALUE, high = -Float.MAX_VALUE;
        for (int i = 0; i < 200; i++) {
            motion.update(0.016F, i * 0.016F, true, true, false, false, false, 0.0F, true);
            low = Math.min(low, motion.pose.flap);
            high = Math.max(high, motion.pose.flap);
        }
        assertTrue(high > 0.3F && low < -0.3F, "flying flaps: " + low + " .. " + high);
        // the downstroke is quicker than the upstroke
        assertTrue(WingMotion.stroke(0.2F) < WingMotion.stroke(0.1F) && WingMotion.stroke(0.7F) > WingMotion.stroke(0.6F));
        assertEquals(1.0F, WingMotion.stroke(0.0F), 1.0E-4F);
        assertEquals(-1.0F, WingMotion.stroke(0.4F), 1.0E-4F);
    }

    @Test
    void standingStillStretchesNowAndThen() {
        WingMotion motion = new WingMotion();
        float most = 0.0F;
        for (int i = 0; i < 60 * 12; i++) {
            motion.update(1.0F / 60.0F, i / 60.0F, false, false, false, false, false, 0.0F, false);
            most = Math.max(most, motion.pose.spread);
        }
        assertTrue(most > 0.15F && most < 0.6F, "a stretch opens the wings part way: " + most);
    }

    private static void step(WingMotion motion, float seconds, boolean air, boolean flying, boolean sprint, boolean sneak, float vy, boolean moving) {
        for (float t = 0.0F; t < seconds; t += 0.016F) {
            motion.update(0.016F, t, air, flying, false, sprint, sneak, vy, moving);
        }
    }
}
