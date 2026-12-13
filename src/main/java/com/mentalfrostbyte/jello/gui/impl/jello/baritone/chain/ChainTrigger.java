package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * What starts a routine on its own: the "When..." chip at the head of its sentence. {@link Kind#MANUAL} (the default)
 * never fires; the others fire once each time their condition becomes true, while the routine is armed
 * ({@link Triggers}).
 *
 * @param amount kind-specific: the health threshold (1-19), the player range in blocks, or the period in minutes
 */
public record ChainTrigger(Kind kind, int amount) {

    public enum Kind {
        MANUAL("Manually"),
        INVENTORY_FULL("Inventory full"),
        HEALTH_BELOW("Health below"),
        PLAYER_NEARBY("Player nearby"),
        EVERY("Every few min");

        /** The When menu's tile label. */
        public final String tile;

        Kind(String tile) {
            this.tile = tile;
        }

        public @Nullable ItemStack item() {
            return switch (this) {
                case MANUAL -> null;
                case INVENTORY_FULL -> new ItemStack(Items.CHEST);
                case HEALTH_BELOW -> new ItemStack(Items.GOLDEN_APPLE);
                case PLAYER_NEARBY -> new ItemStack(Items.PLAYER_HEAD);
                case EVERY -> new ItemStack(Items.CLOCK);
            };
        }

        /** For the pill, which draws icons rather than items. */
        public UxIcons icon() {
            return switch (this) {
                case MANUAL -> UxIcons.PLAY;
                case INVENTORY_FULL -> UxIcons.HUD;
                case HEALTH_BELOW -> UxIcons.ALERT;
                case PLAYER_NEARBY -> UxIcons.FRIEND;
                case EVERY -> UxIcons.REPEAT;
            };
        }
    }

    public static final ChainTrigger MANUAL = new ChainTrigger(Kind.MANUAL, 0);
    public static final int MIN_HEALTH = 1;
    public static final int MAX_HEALTH = 19;
    public static final int[] PLAYER_RANGES = {8, 16, 32, 64, 128};
    public static final int[] EVERY_MINUTES = {1, 5, 10, 15, 30, 60};

    /** A trigger of {@code kind} with its default: health below 6, a player within 32 blocks, every 10 min. */
    public static ChainTrigger create(Kind kind) {
        return switch (kind) {
            case MANUAL -> MANUAL;
            case INVENTORY_FULL -> new ChainTrigger(kind, 0);
            case HEALTH_BELOW -> new ChainTrigger(kind, 6);
            case PLAYER_NEARBY -> new ChainTrigger(kind, 32);
            case EVERY -> new ChainTrigger(kind, 10);
        };
    }

    public ChainTrigger withAmount(int amount) {
        return new ChainTrigger(this.kind, amount);
    }

    public boolean manual() {
        return this.kind == Kind.MANUAL;
    }

    /** The chip: "Manually", "Inventory full", "Health below 6", "Player within 32", "Every 10 min". */
    public String label() {
        return switch (this.kind) {
            case MANUAL -> "Manually";
            case INVENTORY_FULL -> "Inventory full";
            case HEALTH_BELOW -> "Health below " + this.amount;
            case PLAYER_NEARBY -> "Player within " + this.amount;
            case EVERY -> "Every " + ChainStep.duration(this.amount * 60);
        };
    }

    /** The sentence's lead: "When your inventory is full", "Every 10 min". Empty for a manual routine. */
    public String phrase() {
        return switch (this.kind) {
            case MANUAL -> "";
            case INVENTORY_FULL -> "When your inventory is full";
            case HEALTH_BELOW -> "When your health drops below " + this.amount;
            case PLAYER_NEARBY -> "When a player comes within " + this.amount + " blocks";
            case EVERY -> "Every " + ChainStep.duration(this.amount * 60);
        };
    }

    /** "6 is 3 hearts". */
    public static String hearts(int health) {
        return health % 2 == 0 ? health / 2 + (health == 2 ? " heart" : " hearts") : health / 2 + ".5 hearts";
    }

    // ---- JSON ----

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", this.kind.name());
        json.addProperty("amount", this.amount);
        return json;
    }

    public static ChainTrigger fromJson(@Nullable JsonObject json) {
        if (json == null) {
            return MANUAL;
        }
        try {
            Kind kind = Kind.valueOf(json.get("kind").getAsString().toUpperCase(Locale.ROOT));
            ChainTrigger trigger = create(kind);
            return json.has("amount") && kind != Kind.MANUAL ? trigger.withAmount(json.get("amount").getAsInt()) : trigger;
        } catch (RuntimeException e) {
            return MANUAL;
        }
    }
}
