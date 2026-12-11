package com.mentalfrostbyte.jello.macro;

/** Runs macro steps and reports on runs: {@link GameMacroExecutor} in game, a recorder in tests. */
public interface MacroExecutor {
    /** Runs one non-wait step. Throw {@link MacroException} to stop the run with a reason. */
    void execute(MacroStep step) throws MacroException;

    /** Prints a status or error line about a macro run (Sigma's chat prefix in game). */
    void report(String message);
}
