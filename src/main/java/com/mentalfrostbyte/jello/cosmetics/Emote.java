package com.mentalfrostbyte.jello.cosmetics;

import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * The emotes: player-model animations written as functions of time ({@link #pose}). The first eight are the
 * mockup's wheel; the rest fill the second page. Each either runs for {@link #seconds} or, at 0, loops until the
 * player moves (Floss, Sit, Groove, Zombie). Arms can't bend, so a hand reaching a spot is the arm pointed at it.
 */
public enum Emote {
    WAVE("Wave", 0xFF3D99F6, 3.0F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-0.15F, 0.0F, 2.55F + 0.38F * Mth.sin(t * TAU * 1.7F));
            p.leftArm(0.0F, 0.0F, -0.08F);
            p.headAdd(0.0F, 0.0F, 0.06F * Mth.sin(t * TAU * 1.7F));
        }
    },
    CLAP("Clap", 0xFFFF9A5A, 3.0F) {
        @Override
        void pose(EmotePose p, float t) {
            float open = 0.5F + 0.5F * Mth.cos(t * TAU * 2.4F);
            p.arms(-1.25F, 0.56F - 0.38F * open, 0.0F);
            p.headAdd(0.08F, 0.0F, 0.0F);
        }
    },
    DAB("Dab", 0xFF7EE8C6, 2.0F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-0.35F, 0.0F, 2.25F);
            p.leftArm(-1.85F, 0.75F, 0.0F);
            p.head(0.6F, -0.5F, 0.0F);
        }
    },
    BOW("Bow", 0xFF5B4BB3, 2.2F) {
        @Override
        void pose(EmotePose p, float t) {
            p.bend = 0.85F;
            p.arms(0.0F, 0.08F, 0.02F);
            p.head(0.25F, 0.0F, 0.0F);
        }
    },
    FLOSS("Floss", 0xFFD6456B, 0.0F) {
        @Override
        void pose(EmotePose p, float t) {
            float w = t * TAU / 0.9F;
            float side = Mth.sin(w);
            float swap = Mth.cos(w);
            p.rightArm(-0.35F * swap, 0.0F, 0.5F * side + 0.05F);
            p.leftArm(0.35F * swap, 0.0F, 0.5F * side - 0.05F);
            p.body(0.0F, 0.0F, -0.12F * side);
            p.rightLeg(0.0F, 0.0F, -0.1F * side);
            p.leftLeg(0.0F, 0.0F, -0.1F * side);
            p.headAdd(0.0F, 0.0F, 0.08F * side);
        }
    },
    SIT("Sit", 0xFF26262B, 0.0F) {
        @Override
        void pose(EmotePose p, float t) {
            p.lift = 10.0F;
            p.rightLeg(-1.45F, 0.12F, 0.0F);
            p.leftLeg(-1.45F, -0.12F, 0.0F);
            p.arms(-0.4F, 0.1F, 0.1F);
            p.body(0.04F * Mth.sin(t * 1.5F), 0.0F, 0.0F);
        }
    },
    POINT("Point", 0xFF2AA58A, 2.5F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-Mth.HALF_PI, 0.0F, 0.0F);
            p.armFollowsLook = true;
            p.leftArm(0.0F, 0.0F, -0.06F);
        }
    },
    FACEPALM("Facepalm", 0xFFF5A623, 2.6F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-2.33F, -0.72F, 0.0F);
            p.leftArm(0.0F, 0.0F, -0.05F);
            p.head(0.45F, 0.18F * Mth.sin(t * TAU * 0.9F), 0.0F);
        }
    },
    CHEER("Cheer", 0xFFF5C542, 3.0F) {
        @Override
        void pose(EmotePose p, float t) {
            float beat = Mth.sin(t * TAU * 1.6F);
            p.rightArm(-0.2F, 0.0F, 2.75F + 0.15F * beat);
            p.leftArm(-0.2F, 0.0F, -2.75F - 0.15F * beat);
            p.lift = -1.6F * Math.abs(beat);
            p.headAdd(-0.25F, 0.0F, 0.0F);
        }
    },
    SHRUG("Shrug", 0xFF8E9AAF, 2.2F) {
        @Override
        void pose(EmotePose p, float t) {
            p.arms(-0.55F, -0.25F, 0.75F);
            p.headAdd(0.0F, 0.0F, 0.22F);
            p.lift = -0.6F * Mth.sin(Mth.PI * MthCompat.clamp(t / 2.2F, 0.0F, 1.0F));
        }
    },
    SALUTE("Salute", 0xFF3E6FD8, 2.5F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-2.61F, -0.33F, 0.0F);
            p.leftArm(0.0F, 0.0F, -0.04F);
            p.head(0.0F, 0.0F, 0.0F);
        }
    },
    THINK("Think", 0xFF9B7BE0, 3.5F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-1.99F, -0.47F, 0.0F);
            p.leftArm(-0.88F, 0.98F, 0.0F);
            p.headAdd(-0.12F, 0.2F, 0.1F + 0.04F * Mth.sin(t * 2.2F));
        }
    },
    GROOVE("Groove", 0xFFFF6FA8, 0.0F) {
        @Override
        void pose(EmotePose p, float t) {
            float beat = Mth.sin(t * TAU * 2.0F);
            p.rightArm(-0.4F - 0.9F * Math.max(0.0F, beat), 0.0F, 0.35F);
            p.leftArm(-0.4F - 0.9F * Math.max(0.0F, -beat), 0.0F, -0.35F);
            p.rightLeg(0.25F * beat, 0.0F, 0.0F);
            p.leftLeg(-0.25F * beat, 0.0F, 0.0F);
            p.body(0.0F, 0.2F * Mth.sin(t * TAU), 0.0F);
            p.lift = 1.2F * Math.abs(beat);
            p.headAdd(0.12F * Math.abs(beat), 0.0F, 0.0F);
        }
    },
    SPIN("Spin", 0xFF4FC3F7, 2.4F) {
        @Override
        void pose(EmotePose p, float t) {
            float u = MthCompat.clamp(t / 2.4F, 0.0F, 1.0F);
            float eased = u * u * (3.0F - 2.0F * u);
            p.spin = eased * TAU * 2.0F;
            p.arms(-0.1F, 0.0F, 1.35F);
        }
    },
    ZOMBIE("Zombie", 0xFF5E8C4A, 0.0F) {
        @Override
        void pose(EmotePose p, float t) {
            p.rightArm(-1.5F + 0.06F * Mth.sin(t * 2.0F), 0.0F, 0.05F);
            p.leftArm(-1.5F - 0.06F * Mth.sin(t * 2.0F + 1.0F), 0.0F, -0.05F);
            p.headAdd(0.1F, 0.0F, 0.18F * Mth.sin(t * 1.3F));
            p.body(0.0F, 0.12F * Mth.sin(t * 1.3F), 0.0F);
        }
    },
    LAUGH("Laugh", 0xFFFF8A65, 3.0F) {
        @Override
        void pose(EmotePose p, float t) {
            float shake = Mth.sin(t * TAU * 7.0F);
            p.head(-0.45F + 0.05F * shake, 0.0F, 0.0F);
            p.arms(-0.75F, 0.5F, 0.0F);
            p.body(-0.1F, 0.0F, 0.0F);
            p.lift = 0.4F * shake;
        }
    };

    static final float TAU = Mth.TWO_PI;
    /** Seconds to blend into an emote and out of it. */
    public static final float FADE_IN = 0.25F;
    public static final float FADE_OUT = 0.3F;

    public final String title;
    public final int color;
    /** How long it runs; 0 loops until stopped. */
    public final float seconds;

    Emote(String title, int color, float seconds) {
        this.title = title;
        this.color = color;
        this.seconds = seconds;
    }

    abstract void pose(EmotePose p, float t);

    /** Writes the frame {@code t} seconds in. */
    public void frame(EmotePose into, float t) {
        into.reset();
        this.pose(into, t);
    }

    public boolean loops() {
        return this.seconds <= 0.0F;
    }

    /** The name shown to players, in the current language; {@code title} stays the English fallback. */
    public String label() {
        return JelloText.t("wardrobe.item." + this.key(), this.title);
    }

    public String key() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    public static @Nullable Emote byKey(@Nullable String key) {
        if (key == null) {
            return null;
        }
        for (Emote emote : values()) {
            if (emote.key().equals(key)) {
                return emote;
            }
        }
        return null;
    }

    /** The blend weight {@code t} seconds in, before any stop: eased in, and out at the end of a timed emote. */
    public float weight(float t) {
        float w = smooth(t / FADE_IN);
        if (!this.loops()) {
            w *= smooth((this.seconds - t) / FADE_OUT);
        }
        return w;
    }

    static float smooth(float x) {
        float u = MthCompat.clamp(x, 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }
}
