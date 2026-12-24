package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

/**
 * What the safety monitor wants done (plan 3.6). The job carries it out: a STOP pauses with {@link #message()}
 * ({@code PathStatus.State.PAUSED}, no new state) and offers the choices for {@link #reason()}.
 */
public record Verdict(Kind kind, AiStatus.SafetyStop.@Nullable Reason reason) {

    public enum Kind {
        NONE,
        /** Death, a dimension change or leaving the world: end the job (history records it). */
        CANCEL,
        /** A creeper is about to blow up close by: walk away from it. */
        FLEE,
        /** Safety stop: pause and ask; see {@link #reason()}. */
        STOP,
        /** The player moved: pause (owner "user"); N resumes. */
        PAUSE,
        /** Lava next to the block about to be broken: seal it first (Settings › Safety: Seal). */
        SEAL,
        /** Lava next to the block about to be broken: leave that block and plan around it (Go around). */
        GO_AROUND,
        /** Hungry: eat now. */
        EAT,
        /** The tool in hand is at the durability floor and another is carried: swap. */
        SWAP_TOOL,
        /** No free slot: the job's rule (stash, drop junk or stop). */
        INVENTORY_FULL
    }

    public static final Verdict NONE = new Verdict(Kind.NONE, null);

    public boolean none() {
        return this.kind == Kind.NONE;
    }

    /** "Safety stop: …" for the HUD and the pause message, or null when this is no stop. */
    public @Nullable String message() {
        if (this.kind != Kind.STOP && this.kind != Kind.FLEE || this.reason == null) {
            return null;
        }
        String what = switch (this.reason) {
            case LAVA -> JelloText.t("ai.verdict.lava", "lava next to the next block");
            case WATER -> JelloText.t("ai.verdict.water", "water ahead");
            case LOW_HEALTH -> JelloText.t("ai.verdict.lowHealth", "low health");
            case HOSTILE -> JelloText.t("ai.verdict.hostile", "hostile mob nearby");
            case CREEPER -> JelloText.t("ai.verdict.creeper", "creeper about to explode");
            case FALL -> JelloText.t("ai.verdict.fall", "unplanned fall");
            case DAMAGE -> JelloText.t("ai.verdict.damage", "took damage");
            case TOOL_WORN -> JelloText.t("ai.verdict.toolWorn", "tool nearly broken");
            case INVENTORY_FULL -> JelloText.t("ai.verdict.inventoryFull", "inventory full");
            case NO_FOOD -> JelloText.t("ai.verdict.noFood", "hungry and no food");
            case NO_SEEDS -> JelloText.t("ai.verdict.noSeeds", "no seeds left to plant back");
            case NO_MATERIALS -> JelloText.t("ai.verdict.noMaterials", "blocks missing");
            case NO_TOOL -> JelloText.t("ai.verdict.noTool", "no pickaxe");
        };
        return JelloText.t("ai.verdict.stop", "Safety stop: {0}", what);
    }
}
