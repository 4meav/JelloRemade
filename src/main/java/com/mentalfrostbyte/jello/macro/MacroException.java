package com.mentalfrostbyte.jello.macro;

/** A macro step could not run; the message is shown to the user. */
public class MacroException extends Exception {
    public MacroException(String message) {
        super(message);
    }
}
