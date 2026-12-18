package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * One step of a chain: what it does ({@link Kind}), its target and amount, and when it runs after the step before it
 * ({@link When}). Immutable; the builder swaps in an edited copy.
 *
 * @param target what the kind acts on: a waypoint id, "x y z", a {@link MinePreset} id, a player name ("" = nearest),
 *               a schematic path, a module name, a command line or a notification message
 * @param label  the target's display name when it differs from {@code target} (waypoint, schematic, module)
 * @param amount kind-specific: quantity to mine, follow minutes, wait seconds, 1 = turn on / 0 = turn off, go-back
 *               place (0 = where the chain started or its trigger fired, 1 = last death), disconnect countdown
 *               (0 = with the countdown, 1 = right away)
 */
public record ChainStep(Kind kind, String target, String label, int amount, When when) {

    /** What a step does. Baritone kinds move the player; client kinds act in the client. */
    public enum Kind {
        GOTO_WAYPOINT("Waypoint", true),
        GOTO_COORDS("Coordinates", true),
        GO_BACK("Go back", true),
        MINE("Mine", true),
        FOLLOW("Follow", true),
        BUILD("Build", true),
        DEPOSIT("Deposit", false),
        DISCONNECT("Disconnect", false),
        TOGGLE("Module", false),
        COMMAND("Command", false),
        WAIT("Wait", false),
        NOTIFY("Notify", false);

        /** The add-step tile's label. */
        public final String tile;
        /** True for Baritone jobs (they move the player and end through pathing). */
        public final boolean baritone;

        /** The add-step tile's label, translated. */
        public String tileText() {
            return switch (this) {
                case GOTO_WAYPOINT -> JelloText.t("pathing.screen.chain.kind.waypoint", "Waypoint");
                case GOTO_COORDS -> JelloText.t("pathing.screen.chain.kind.coordinates", "Coordinates");
                case GO_BACK -> JelloText.t("pathing.screen.chain.kind.goBack", "Go back");
                case MINE -> JelloText.t("pathing.screen.chain.kind.mine", "Mine");
                case FOLLOW -> JelloText.t("pathing.screen.chain.kind.follow", "Follow");
                case BUILD -> JelloText.t("pathing.screen.chain.kind.build", "Build");
                case DEPOSIT -> JelloText.t("pathing.screen.chain.kind.deposit", "Deposit");
                case DISCONNECT -> JelloText.t("pathing.screen.chain.kind.disconnect", "Disconnect");
                case TOGGLE -> JelloText.t("pathing.screen.chain.kind.module", "Module");
                case COMMAND -> JelloText.t("pathing.screen.chain.kind.command", "Command");
                case WAIT -> JelloText.t("pathing.screen.chain.kind.wait", "Wait");
                case NOTIFY -> JelloText.t("pathing.screen.chain.kind.notify", "Notify");
            };
        }

        Kind(String tile, boolean baritone) {
            this.tile = tile;
            this.baritone = baritone;
        }

        /** Mining, following and building need Baritone; gotos fall back to the guide arrow. */
        public boolean needsBaritone() {
            return this == MINE || this == FOLLOW || this == BUILD;
        }

        /** Gotos end on arrival, so their "when" reads "when you arrive". */
        public boolean isGoto() {
            return this == GOTO_WAYPOINT || this == GOTO_COORDS || this == GO_BACK;
        }

        /** Steps that cannot be undone get a cancellable countdown first. */
        public boolean irreversible() {
            return this == DISCONNECT || this == COMMAND;
        }

        public @Nullable ItemStack item() {
            return switch (this) {
                case GOTO_WAYPOINT -> new ItemStack(Items.COMPASS);
                case GOTO_COORDS -> new ItemStack(Items.FILLED_MAP);
                case GO_BACK -> new ItemStack(Items.RECOVERY_COMPASS);
                case MINE -> new ItemStack(Items.DIAMOND_PICKAXE);
                case FOLLOW -> new ItemStack(Items.LEAD);
                case BUILD -> new ItemStack(Items.BRICKS);
                case DEPOSIT -> new ItemStack(Items.CHEST);
                default -> null;
            };
        }

        public UxIcons icon() {
            return switch (this) {
                case DISCONNECT -> UxIcons.POWER;
                case TOGGLE -> UxIcons.MODULE;
                case COMMAND -> UxIcons.COMMAND;
                case WAIT -> UxIcons.CLOCK;
                case NOTIFY -> UxIcons.INFO;
                case GOTO_WAYPOINT -> UxIcons.WAYPOINT;
                case GOTO_COORDS -> UxIcons.MAP;
                case GO_BACK -> UxIcons.RETURN;
                default -> UxIcons.GO;
            };
        }
    }

    /** When a step runs, given how the step before it ended. */
    public enum When {
        /** The default: after the step before it succeeded (arrived, finished). */
        SUCCESS,
        /** Only when the step before it failed. */
        FAILURE,
        /** Whatever happened. */
        ALWAYS;

        /** The word that joins this step to the one before it in the sentence. */
        public String connector() {
            return switch (this) {
                case SUCCESS -> JelloText.t("pathing.screen.chain.when.then", "then");
                case FAILURE -> JelloText.t("pathing.screen.chain.when.ifFails", "if that fails");
                case ALWAYS -> JelloText.t("pathing.screen.chain.when.eitherWay", "either way");
            };
        }
    }

    /** The blocks the Mine step offers, with what they drop (Baritone's quantity counts drops). */
    public enum MinePreset {
        DIAMOND("diamond ore", Items.DIAMOND, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE),
        IRON("iron ore", Items.RAW_IRON, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE),
        GOLD("gold ore", Items.RAW_GOLD, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE),
        COAL("coal ore", Items.COAL, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE),
        REDSTONE("redstone ore", Items.REDSTONE, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE),
        LAPIS("lapis ore", Items.LAPIS_LAZULI, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE),
        EMERALD("emerald ore", Items.EMERALD, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE),
        COPPER("copper ore", Items.RAW_COPPER, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE),
        DEBRIS("ancient debris", Items.ANCIENT_DEBRIS, Blocks.ANCIENT_DEBRIS),
        QUARTZ("nether quartz", Items.QUARTZ, Blocks.NETHER_QUARTZ_ORE),
        LOGS("oak logs", Items.OAK_LOG, Blocks.OAK_LOG),
        OBSIDIAN("obsidian", Items.OBSIDIAN, Blocks.OBSIDIAN);

        public final String label;
        public final Item drop;
        public final List<Block> blocks;

        MinePreset(String label, Item drop, Block... blocks) {
            this.label = label;
            this.drop = drop;
            this.blocks = List.of(blocks);
        }

        /** The preset's name, translated. */
        public String text() {
            return switch (this) {
                case DIAMOND -> JelloText.t("pathing.screen.chain.preset.diamond", "diamond ore");
                case IRON -> JelloText.t("pathing.screen.chain.preset.iron", "iron ore");
                case GOLD -> JelloText.t("pathing.screen.chain.preset.gold", "gold ore");
                case COAL -> JelloText.t("pathing.screen.chain.preset.coal", "coal ore");
                case REDSTONE -> JelloText.t("pathing.screen.chain.preset.redstone", "redstone ore");
                case LAPIS -> JelloText.t("pathing.screen.chain.preset.lapis", "lapis ore");
                case EMERALD -> JelloText.t("pathing.screen.chain.preset.emerald", "emerald ore");
                case COPPER -> JelloText.t("pathing.screen.chain.preset.copper", "copper ore");
                case DEBRIS -> JelloText.t("pathing.screen.chain.preset.debris", "ancient debris");
                case QUARTZ -> JelloText.t("pathing.screen.chain.preset.quartz", "nether quartz");
                case LOGS -> JelloText.t("pathing.screen.chain.preset.logs", "oak logs");
                case OBSIDIAN -> JelloText.t("pathing.screen.chain.preset.obsidian", "obsidian");
            };
        }

        /** The ore block's own item, for the picker. */
        public ItemStack icon() {
            return new ItemStack(this.blocks.getFirst().asItem());
        }

        public static @Nullable MinePreset byId(String id) {
            for (MinePreset preset : values()) {
                if (preset.name().equalsIgnoreCase(id)) {
                    return preset;
                }
            }
            return null;
        }
    }

    public static final int[] MINE_AMOUNTS = {1, 8, 16, 32, 64, 128};
    public static final int[] FOLLOW_MINUTES = {1, 5, 10, 30};
    public static final int[] WAIT_SECONDS = {5, 10, 30, 60, 300};
    public static final int COUNTDOWN_SECONDS = 5;

    /** A new step of {@code kind} with sensible defaults (the first waypoint, 16 diamond ore, 10 s...). */
    public static ChainStep create(Kind kind, When when) {
        return switch (kind) {
            case GOTO_WAYPOINT -> {
                List<Waypoint> all = W2Services.inWorld() ? W2Services.waypoints().all() : List.of();
                Waypoint first = all.stream().filter(w -> w.dim().equals(W2Services.playerDimension()) && w.type() == Waypoint.Type.MANUAL)
                        .findFirst().orElse(all.isEmpty() ? null : all.getFirst());
                yield first == null ? new ChainStep(kind, "", "", 0, when) : new ChainStep(kind, first.id().toString(), first.name(), 0, when);
            }
            case GOTO_COORDS -> new ChainStep(kind, "", "", 0, when);
            case GO_BACK -> new ChainStep(kind, "", "", 0, when);
            case MINE -> new ChainStep(kind, MinePreset.DIAMOND.name(), "", 16, when);
            case FOLLOW -> new ChainStep(kind, "", "", 5, when);
            case BUILD -> new ChainStep(kind, "", "", 0, when);
            case DEPOSIT -> new ChainStep(kind, "", "", 0, when);
            case DISCONNECT -> new ChainStep(kind, "", "", 0, when);
            case TOGGLE -> new ChainStep(kind, "", "", 1, when);
            case COMMAND -> new ChainStep(kind, "", "", 0, when);
            case WAIT -> new ChainStep(kind, "", "", 10, when);
            case NOTIFY -> new ChainStep(kind, "Your chain is done", "", 0, when);
        };
    }

    public ChainStep withWhen(When when) {
        return new ChainStep(this.kind, this.target, this.label, this.amount, when);
    }

    public ChainStep withTarget(String target, String label) {
        return new ChainStep(this.kind, target, label, this.amount, this.when);
    }

    public ChainStep withAmount(int amount) {
        return new ChainStep(this.kind, this.target, this.label, amount, this.when);
    }

    /** Disconnect and commands wait out a cancellable countdown first, unless a Disconnect was set to go right away. */
    public boolean countdown() {
        return this.kind == Kind.COMMAND || this.kind == Kind.DISCONNECT && this.amount == 0;
    }

    /** The waypoint a waypoint step points at, or null when it was deleted or none is picked. */
    public @Nullable Waypoint waypoint() {
        if (this.kind != Kind.GOTO_WAYPOINT || this.target.isEmpty()) {
            return null;
        }
        try {
            return W2Services.waypoints().byId(UUID.fromString(this.target)).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** False when a required target is missing ("Go to ..."), so the chain cannot run yet. */
    public boolean complete() {
        return switch (this.kind) {
            case GOTO_WAYPOINT, BUILD, TOGGLE -> !this.target.isEmpty();
            case GOTO_COORDS -> !this.target.isEmpty() && W2Services.parseCoords(this.target) != null;
            case COMMAND -> this.target.trim().length() > 1;
            case MINE -> MinePreset.byId(this.target) != null && this.amount > 0;
            default -> true;
        };
    }

    /** What to pick to complete this step, for the Run button's hint. */
    public String missing() {
        return switch (this.kind) {
            case GOTO_WAYPOINT -> JelloText.t("pathing.screen.chain.missing.waypoint", "Pick a waypoint");
            case GOTO_COORDS -> JelloText.t("pathing.screen.chain.missing.coordinates", "Type coordinates");
            case BUILD -> JelloText.t("pathing.screen.chain.missing.schematic", "Pick a schematic");
            case TOGGLE -> JelloText.t("pathing.screen.chain.missing.module", "Pick a module");
            case COMMAND -> JelloText.t("pathing.screen.chain.missing.command", "Type a command");
            default -> JelloText.t("pathing.screen.chain.missing.default", "Finish this step");
        };
    }

    /** The step as a short phrase: "Go to Home", "Mine 16 diamond ore", "Disconnect". */
    public String phrase() {
        return switch (this.kind) {
            case GOTO_WAYPOINT -> {
                Waypoint waypoint = this.waypoint();
                yield JelloText.t("pathing.screen.chain.phrase.goTo", "Go to {0}", waypoint != null ? waypoint.name() : this.label.isEmpty() ? "..." : this.label);
            }
            case GOTO_COORDS -> JelloText.t("pathing.screen.chain.phrase.goTo", "Go to {0}", this.target.isEmpty() ? "..." : this.target.trim());
            case GO_BACK -> this.amount == 1 ? JelloText.t("pathing.screen.chain.phrase.goBackDeath", "Go back to your last death")
                    : JelloText.t("pathing.screen.chain.kind.goBack", "Go back");
            case MINE -> {
                MinePreset preset = MinePreset.byId(this.target);
                yield JelloText.t("pathing.screen.chain.phrase.mine", "Mine {0} {1}", this.amount, preset != null ? preset.text() : "...");
            }
            case FOLLOW -> JelloText.t("pathing.screen.chain.phrase.follow", "Follow {0} for {1} min",
                    this.target.isEmpty() ? JelloText.t("pathing.screen.chain.phrase.nearestPlayer", "the nearest player") : this.target, this.amount);
            case BUILD -> JelloText.t("pathing.screen.chain.phrase.build", "Build {0}", this.buildTarget());
            case DEPOSIT -> JelloText.t("pathing.screen.chain.kind.deposit", "Deposit");
            case DISCONNECT -> this.amount == 1 ? JelloText.t("pathing.screen.chain.phrase.disconnectNow", "Disconnect right away")
                    : JelloText.t("pathing.screen.chain.kind.disconnect", "Disconnect");
            case TOGGLE -> this.amount == 1 ? JelloText.t("pathing.screen.chain.phrase.turnOn", "Turn on {0}", this.target.isEmpty() ? "..." : this.target)
                    : JelloText.t("pathing.screen.chain.phrase.turnOff", "Turn off {0}", this.target.isEmpty() ? "..." : this.target);
            case COMMAND -> JelloText.t("pathing.screen.chain.phrase.run", "Run {0}", this.target.isEmpty() ? "..." : command(this.target));
            case WAIT -> JelloText.t("pathing.screen.chain.phrase.wait", "Wait {0}", duration(this.amount));
            case NOTIFY -> JelloText.t("pathing.screen.chain.phrase.notify", "Notify me");
        };
    }

    /** What a Build step builds: the schematic's name, its path, or "..." when none is picked. */
    public String buildTarget() {
        return this.label.isEmpty() ? this.target.isEmpty() ? "..." : this.target : this.label;
    }

    /** "10 s", "1 min", "5 min". */
    public static String duration(int seconds) {
        return seconds >= 60 && seconds % 60 == 0 ? JelloText.t("pathing.screen.chain.duration.min", "{0} min", seconds / 60)
                : JelloText.t("pathing.screen.chain.duration.sec", "{0} s", seconds);
    }

    /** A command line with its dot. */
    public static String command(String line) {
        String trimmed = line.trim();
        return trimmed.startsWith(".") ? trimmed : "." + trimmed;
    }

    // ---- JSON ----

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", this.kind.name());
        json.addProperty("target", this.target);
        if (!this.label.isEmpty()) {
            json.addProperty("label", this.label);
        }
        json.addProperty("amount", this.amount);
        json.addProperty("when", this.when.name());
        return json;
    }

    public static @Nullable ChainStep fromJson(JsonObject json) {
        try {
            Kind kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT));
            When when = json.has("when") ? When.valueOf(json.get("when").getAsString().toUpperCase(Locale.ROOT)) : When.SUCCESS;
            return new ChainStep(kind, json.has("target") ? json.get("target").getAsString() : "",
                    json.has("label") ? json.get("label").getAsString() : "", json.has("amount") ? json.get("amount").getAsInt() : 0, when);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
