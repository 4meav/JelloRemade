package com.mentalfrostbyte.jello.macro;

import com.mentalfrostbyte.jello.i18n.JelloText;
import java.util.Locale;

/**
 * One parsed macro line. A line is one of:
 * <ul>
 *   <li>{@code wait <ms>}: pause before the next line ({@link Wait})</li>
 *   <li>{@code .command ...}: a Sigma command, run through the command manager ({@link SigmaCommand}); a {@code ..}
 *   line is Sigma's escape for chat starting with a dot and goes the same way</li>
 *   <li>{@code /command ...}: a server command ({@link ServerCommand})</li>
 *   <li>anything else: a chat message ({@link Chat})</li>
 * </ul>
 */
public sealed interface MacroStep {
    /** Longest allowed {@code wait}: ten minutes. */
    long MAX_WAIT_MS = 600_000L;
    /** Longest line: vanilla's chat message limit. */
    int MAX_LENGTH = 256;

    /** The line as it is stored and shown. */
    String text();

    record Wait(long millis) implements MacroStep {
        @Override
        public String text() {
            return "wait " + this.millis;
        }
    }

    record SigmaCommand(String text) implements MacroStep {
    }

    /** {@code text} keeps its leading {@code /}. */
    record ServerCommand(String text) implements MacroStep {
        /** The command without the slash, as {@code ClientPacketListener.sendCommand} takes it. */
        public String command() {
            return this.text.substring(1);
        }
    }

    record Chat(String text) implements MacroStep {
    }

    /**
     * Parses one line (surrounding spaces ignored).
     *
     * @throws IllegalArgumentException with a user-facing reason for an empty line, a bare {@code /} or {@code .},
     *                                  or a {@code wait} without a valid millisecond count
     */
    static MacroStep parse(String line) {
        String text = line == null ? "" : line.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(JelloText.t("macro.emptyLine", "Empty macro line"));
        }

        if (text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(JelloText.t("macro.lineTooLong", "Macro lines are limited to {0} characters", MAX_LENGTH));
        }

        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.equals("wait") || lower.startsWith("wait ")) {
            String amount = text.substring(4).strip();
            if (amount.endsWith("ms")) {
                amount = amount.substring(0, amount.length() - 2).strip();
            }
            long millis;
            try {
                millis = Long.parseLong(amount);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException(JelloText.t("macro.waitNeeds", "\"wait\" needs a delay in milliseconds, like \"wait 500\""));
            }
            if (millis < 0 || millis > MAX_WAIT_MS) {
                throw new IllegalArgumentException(JelloText.t("macro.waitRange", "Wait must be between 0 and {0} ms", MAX_WAIT_MS));
            }
            return new Wait(millis);
        }
        if (text.startsWith("/")) {
            if (text.length() == 1 || Character.isWhitespace(text.charAt(1))) {
                throw new IllegalArgumentException(JelloText.t("macro.missingServer", "Missing server command after \"/\""));
            }
            return new ServerCommand(text);
        }
        if (text.startsWith(".")) {
            if (text.length() == 1 || Character.isWhitespace(text.charAt(1))) {
                throw new IllegalArgumentException(JelloText.t("macro.missingJello", "Missing Jello command after \".\""));
            }
            return new SigmaCommand(text);
        }
        return new Chat(text);
    }
}
