package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

/**
 * What a ping says, in the ping wheel's order (clockwise from the top). The shape and glyph say the kind; the colour
 * says who sent it. Lifetimes are the server's ({@code network/PROTOCOL.md}, "Pings"): they are only a fallback here,
 * since each ping arrives with its own.
 */
public enum PingKind {
    GO("go", 15_000L, Shape.CIRCLE, "ping.go"),
    DANGER("danger", 8_000L, Shape.TRIANGLE, "ping.danger"),
    LOOT("loot", 30_000L, Shape.DIAMOND, "ping.loot"),
    OMW("omw", 15_000L, Shape.CIRCLE, "ping.omw"),
    HELP("help", 30_000L, Shape.CIRCLE, "ping.help"),
    LOOK("look", 10_000L, Shape.CIRCLE, "ping.look");

    /** The badge's outline. */
    public enum Shape {
        CIRCLE, TRIANGLE, DIAMOND
    }

    private final String wire;
    private final long lifetimeMillis;
    private final Shape shape;
    private final String glyph;

    PingKind(String wire, long lifetimeMillis, Shape shape, String glyph) {
        this.wire = wire;
        this.lifetimeMillis = lifetimeMillis;
        this.shape = shape;
        this.glyph = glyph;
    }

    /** The name on the wire ({@code "go"}, {@code "omw"}...). */
    public String wire() {
        return this.wire;
    }

    public long lifetimeMillis() {
        return this.lifetimeMillis;
    }

    public Shape shape() {
        return this.shape;
    }

    /** The glyph's name for {@code PingIcons}. */
    public String glyph() {
        return this.glyph;
    }

    /** "Go here", "Danger", ... in the player's language. */
    public String label() {
        return switch (this) {
            case GO -> JelloText.t("orbit.ping.kind.go", "Go here");
            case DANGER -> JelloText.t("orbit.ping.kind.danger", "Danger");
            case LOOT -> JelloText.t("orbit.ping.kind.loot", "Loot");
            case OMW -> JelloText.t("orbit.ping.kind.omw", "On my way");
            case HELP -> JelloText.t("orbit.ping.kind.help", "Help");
            case LOOK -> JelloText.t("orbit.ping.kind.look", "Look");
        };
    }

    /** The kind with this wire name, or null for one this client does not know. */
    public static @Nullable PingKind byWire(@Nullable String wire) {
        if (wire != null) {
            for (PingKind kind : values()) {
                if (kind.wire.equals(wire)) {
                    return kind;
                }
            }
        }
        return null;
    }
}
