package com.mentalfrostbyte.jello.schematic;

import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** The file formats Sigma reads. Detection is by content; the extension only picks which files are listed. */
public enum SchematicFormat {
    /** Litematica, every region. */
    LITEMATIC("Litematica", ".litematic"),
    /** Sponge schematic v1-v3 (WorldEdit 7+, FAWE). */
    SPONGE("Sponge", ".schem"),
    /** Vanilla structure block file. */
    STRUCTURE("Structure", ".nbt"),
    /** MCEdit / Schematica numeric-id schematic (pre-1.13), upgraded through the DataFixer. */
    MCEDIT("MCEdit", ".schematic");

    private final String displayName;
    private final String extension;

    SchematicFormat(String displayName, String extension) {
        this.displayName = displayName;
        this.extension = extension;
    }

    public String displayName() {
        return this.displayName;
    }

    public String extension() {
        return this.extension;
    }

    /** The format a file name suggests, or null if Sigma does not list such files. */
    public static @Nullable SchematicFormat fromFileName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (SchematicFormat format : values()) {
            if (lower.endsWith(format.extension)) {
                return format;
            }
        }
        return null;
    }

    /** The file name without a known schematic extension. */
    public static String stripExtension(String fileName) {
        SchematicFormat format = fromFileName(fileName);
        return format == null ? fileName : fileName.substring(0, fileName.length() - format.extension.length());
    }
}
