package com.mentalfrostbyte.jello.cosmetics;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The game's own cosmetic models for the launcher's Wardrobe preview ({@code launcher/crates/jello-launcher/src/
 * cosmetic_mesh.rs} reads them): every wing, halo, hat and pet as the quads {@link Mesh} writes, in the launcher's axes
 * (model pixels, y up, the player facing +z), each around its own origin as the game places it (wings and hats from the
 * neck, halos and pets from their own centre). The quads sample {@link CosmeticAtlas}, written beside them as a PNG.
 * <p>
 * Format, little-endian: {@code "JCM1"}, u16 entries; each entry u8 id length, the id (ASCII), u8 sections; each
 * section u8 pose (0 always, 1 folded on the ground, 2 open in the air), u8 blend (0 cut-out, 1 see-through, 2 glow),
 * u8 full bright (0/1), u32 quads, then four 18-byte vertices per quad: i16 x, y, z in 1/64 pixel, u16 u, v in
 * 1/65535, i8 normal x, y, z in 1/127, a zero byte, and the colour as r, g, b, a.
 */
final class CosmeticExport {
    static final String MODELS = "launcher/crates/jello-launcher/assets/cosmetics/models.bin";
    static final String ATLAS = "launcher/crates/jello-launcher/assets/cosmetics/atlas.png";
    static final int VERTEX_BYTES = 18;
    /** Where the open wings are caught in their slow beat, as the game's preview holds them in the air. */
    static final float AIR_FLAP = 0.12F;
    static final float AIR_LAG = 0.06F;
    static final float TIME = 0.8F;

    private CosmeticExport() {
    }

    /** One run of quads with one pose, blend and lighting. */
    static final class Section implements Mesh.Sink {
        final int pose;
        final int blend;
        final boolean bright;
        final List<float[]> vertices = new ArrayList<>();

        Section(int pose, int blend, boolean bright) {
            this.pose = pose;
            this.blend = blend;
            this.bright = bright;
        }

        @Override
        public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
            // the game's model space (y down, facing -z) to the launcher's (y up, facing +z): a half turn about x
            this.vertices.add(new float[]{x, -y, -z, u, v, nx, -ny, -nz, Float.intBitsToFloat(argb)});
        }
    }

    static List<Section> sections(Cosmetic cosmetic) {
        List<Section> out = new ArrayList<>();
        switch (cosmetic.category()) {
            case WINGS -> {
                boolean bright = WingRig.glows(cosmetic);
                for (int pose = 1; pose <= 2; pose++) {
                    WingPose p = new WingPose().set(pose == 2 ? 1.0F : 0.0F, pose == 2 ? AIR_FLAP : 0.0F);
                    p.lag = pose == 2 ? AIR_LAG : 0.0F;
                    p.time = TIME;
                    for (CosmeticPass pass : CosmeticPass.values()) {
                        Section s = new Section(pose, pass.ordinal(), bright || pass == CosmeticPass.GLOW);
                        WingRig.draw(new Mesh(s), cosmetic, p, false, pass);
                        out.add(s);
                    }
                }
            }
            case HALOS -> {
                Section ring = new Section(0, CosmeticPass.CUTOUT.ordinal(), true);
                HaloModel.draw(new Mesh(ring), cosmetic, false, CosmeticPass.CUTOUT, 1.0F);
                Section glow = new Section(0, CosmeticPass.GLOW.ordinal(), true);
                HaloModel.draw(new Mesh(glow), cosmetic, false, CosmeticPass.GLOW, 0.85F);
                out.add(ring);
                out.add(glow);
            }
            case HATS -> {
                Section s = new Section(0, CosmeticPass.CUTOUT.ordinal(), false);
                CosmeticModels.hat(new Mesh(s), cosmetic);
                out.add(s);
            }
            case PETS -> {
                Section body = new Section(0, CosmeticPass.CUTOUT.ordinal(), false);
                CosmeticModels.pet(new Mesh(body), cosmetic, 0.6F, 0.0F);
                Section clear = new Section(0, CosmeticPass.TRANSLUCENT.ordinal(), false);
                CosmeticModels.petTranslucent(new Mesh(clear), cosmetic, 0.6F);
                out.add(body);
                out.add(clear);
            }
            default -> {
            }
        }
        out.removeIf(s -> s.vertices.isEmpty());
        return out;
    }

    /** Everything with a model (capes are a texture on the launcher's own cape box). */
    static List<Cosmetic> exported() {
        List<Cosmetic> all = new ArrayList<>();
        for (CosmeticCategory category : CosmeticCategory.values()) {
            if (category != CosmeticCategory.CAPES && category != CosmeticCategory.EMOTES) {
                all.addAll(Cosmetic.of(category));
            }
        }
        return all;
    }

    static byte[] models() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Cosmetic> all = exported();
        ByteBuffer head = ByteBuffer.allocate(6).order(ByteOrder.LITTLE_ENDIAN);
        head.put("JCM1".getBytes(StandardCharsets.US_ASCII)).putShort((short) all.size());
        out.writeBytes(head.array());
        for (Cosmetic cosmetic : all) {
            byte[] id = cosmetic.id().getBytes(StandardCharsets.US_ASCII);
            List<Section> sections = sections(cosmetic);
            out.write(id.length);
            out.writeBytes(id);
            out.write(sections.size());
            for (Section s : sections) {
                int quads = s.vertices.size() / 4;
                ByteBuffer b = ByteBuffer.allocate(7 + quads * 4 * VERTEX_BYTES).order(ByteOrder.LITTLE_ENDIAN);
                b.put((byte) s.pose).put((byte) s.blend).put((byte) (s.bright ? 1 : 0)).putInt(quads);
                for (int i = 0; i < quads * 4; i++) {
                    float[] v = s.vertices.get(i);
                    b.putShort(fixed(v[0], 64.0F)).putShort(fixed(v[1], 64.0F)).putShort(fixed(v[2], 64.0F));
                    b.putShort((short) Math.round(clamp(v[3]) * 65535.0F)).putShort((short) Math.round(clamp(v[4]) * 65535.0F));
                    b.put(unit(v[5])).put(unit(v[6])).put(unit(v[7])).put((byte) 0);
                    int argb = Float.floatToRawIntBits(v[8]);
                    b.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
                }
                out.writeBytes(b.array());
            }
        }
        return out.toByteArray();
    }

    private static short fixed(float v, float scale) {
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * scale)));
    }

    private static float clamp(float v) {
        return Math.max(0.0F, Math.min(1.0F, v));
    }

    private static byte unit(float v) {
        return (byte) Math.round(Math.max(-1.0F, Math.min(1.0F, v)) * 127.0F);
    }
}
