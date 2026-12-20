package com.mentalfrostbyte.jello.atlas.seed;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Where each biome lay in the Overworld of worlds made by 1.18 to 26.2. The ground's shape from a seed is the same from 1.18
 * on, so only this differs. The table is converted from cubiomes (MIT; the notice is beside it, older_biomes_license.txt).
 * <p>The file, gzipped: the biome names, the climate intervals, and for each version its rows: six columns of interval
 * numbers (temperature, humidity, continentalness, erosion, depth, weirdness) and one of biome numbers.
 */
final class OlderBiomes {
    private static final String FILE = "/assets/sigma/atlas/older_biomes.bin";

    private OlderBiomes() {
    }

    /** The biomes of a version's Overworld by climate, as holders of this game's {@code registry}. */
    static Climate.ParameterList<Holder<Biome>> table(SeedVersion version, Registry<Biome> registry) {
        try (InputStream file = OlderBiomes.class.getResourceAsStream(FILE)) {
            if (file == null) {
                throw new IOException(FILE + " is missing");
            }
            DataInputStream in = new DataInputStream(new GZIPInputStream(file));
            List<Holder<Biome>> biomes = new ArrayList<>();
            for (int left = in.readUnsignedByte(); left > 0; left--) {
                biomes.add(registry.getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(text(in)))));
            }
            Climate.Parameter[] intervals = new Climate.Parameter[in.readUnsignedByte()];
            for (int i = 0; i < intervals.length; i++) {
                intervals[i] = new Climate.Parameter(in.readShort(), in.readShort());
            }
            for (int left = in.readUnsignedByte(); left > 0; left--) {
                boolean wanted = text(in).equals(version.first());
                int count = in.readUnsignedShort();
                byte[] rows = in.readNBytes(count * 7);
                if (!wanted) {
                    continue;
                }
                List<Pair<Climate.ParameterPoint, Holder<Biome>>> out = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    out.add(Pair.of(new Climate.ParameterPoint(intervals[rows[i] & 0xFF], intervals[rows[i + count] & 0xFF],
                            intervals[rows[i + count * 2] & 0xFF], intervals[rows[i + count * 3] & 0xFF], intervals[rows[i + count * 4] & 0xFF],
                            intervals[rows[i + count * 5] & 0xFF], 0), biomes.get(rows[i + count * 6] & 0xFF)));
                }
                return new Climate.ParameterList<>(out);
            }
            throw new IOException("no biomes for " + version);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(DataInputStream in) throws IOException {
        return new String(in.readNBytes(in.readUnsignedByte()), StandardCharsets.US_ASCII);
    }
}
