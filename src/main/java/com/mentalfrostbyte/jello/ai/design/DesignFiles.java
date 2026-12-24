package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicLoader;
import com.mentalfrostbyte.jello.schematic.format.SpongeWriter;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Designs as files: {@code schematics/designs/oak-cabin.schem}. Never writes over a file that isn't its own. */
final class DesignFiles {
    static final String FOLDER = "designs";

    /** A file it wrote. {@code relative} is its key in the schematics folder; the time tells if someone changed it since. */
    record Saved(Path path, String relative, long modified) {
        boolean untouched() {
            try {
                return Files.isRegularFile(this.path) && Files.getLastModifiedTime(this.path).toMillis() == this.modified;
            } catch (IOException e) {
                return false;
            }
        }
    }

    private DesignFiles() {
    }

    /** @param own the file to write over when the name stays the same and nobody changed it; null for a new file */
    static Saved save(Path schematics, String name, Schematic schematic, @Nullable Saved own) throws IOException {
        String slug = slug(name);
        Path folder = schematics.resolve(FOLDER);
        Files.createDirectories(folder);
        Path path = own != null && own.untouched() && own.path().getFileName().toString().matches(slug + "(?:-\\d+)?\\.schem") ? own.path() : null;
        for (int n = 1; path == null; n++) {
            try { // creating it is what makes the name ours
                path = Files.createFile(folder.resolve(n == 1 ? slug + ".schem" : slug + "-" + n + ".schem"));
            } catch (java.nio.file.FileAlreadyExistsException e) {
                if (n > 9999) {
                    throw e;
                }
            }
        }
        SpongeWriter.write(path, schematic);
        check(path, schematic);
        return new Saved(path, FOLDER + "/" + path.getFileName(), Files.getLastModifiedTime(path).toMillis());
    }

    /** The parser everything else uses must read back the same blocks. */
    private static void check(Path path, Schematic wrote) throws IOException {
        Schematic read;
        try {
            read = SchematicLoader.load(path);
        } catch (SchematicException e) {
            throw new IOException(e.getMessage(), e);
        }
        boolean same = read.sizeX() == wrote.sizeX() && read.sizeY() == wrote.sizeY() && read.sizeZ() == wrote.sizeZ()
                && read.blockCount() == wrote.blockCount() && read.unknownBlocks().isEmpty();
        if (!same) {
            throw new IOException("The file reads back differently");
        }
    }

    static String slug(String name) {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        slug = slug.substring(0, Math.min(40, slug.length())).replaceAll("-$", "");
        // Windows keeps names like "con" for itself.
        return slug.isEmpty() || slug.matches("con|prn|aux|nul|com\\d|lpt\\d") ? "design" + (slug.isEmpty() ? "" : "-" + slug) : slug;
    }
}
