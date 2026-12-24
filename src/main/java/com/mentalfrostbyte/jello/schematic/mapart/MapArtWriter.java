package com.mentalfrostbyte.jello.schematic.mapart;

import com.mentalfrostbyte.jello.schematic.format.SpongeWriter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Writes a picture's blocks as a flat floor in a Sponge version 2 schematic, north at the top of the picture. */
public final class MapArtWriter {
    private MapArtWriter() {
    }

    /**
     * @param cells  palette index per block, row by row from the north, -1 for nothing
     * @param width  blocks west to east
     * @param length blocks north to south
     */
    public static void write(Path file, String name, int[] cells, int width, int length, List<MapArtPalette.Entry> palette)
            throws IOException {
        List<String> states = new ArrayList<>();
        states.add("minecraft:air");
        palette.forEach(entry -> states.add(entry.state()));
        SpongeWriter.write(file, name, width, 1, length, states, cell -> cells[cell] + 1);
    }
}
