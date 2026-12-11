package com.mentalfrostbyte.jello.schematic;

/** A schematic file that cannot be read; the message is shown to the user as is. */
public class SchematicException extends RuntimeException {
    public SchematicException(String message) {
        super(message);
    }

    public SchematicException(String message, Throwable cause) {
        super(message, cause);
    }
}
