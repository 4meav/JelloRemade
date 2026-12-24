package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

import java.util.Locale;
import java.util.UUID;

/**
 * Where a schematic goes in one world: origin (local 0,0,0), rotation, mirror and the visible layer range. Layers
 * count up from the schematic's lowest cell (0) and are inclusive; rotation and mirror are about the vertical axis,
 * so a layer is the same for every orientation. {@link Swaps} and a {@link Repeat} go on top. Saved in {@code jello/schematics/placements.json}.
 * <p>Client thread only. Every change bumps {@link #revision()} so views and progress recompute.
 */
public final class Placement {
    public static final int ALL = Integer.MAX_VALUE;

    private final UUID id;
    private final String file;
    private final String world;
    private BlockPos origin;
    private Rotation rotation = Rotation.NONE;
    private Mirror mirror = Mirror.NONE;
    private int layerMin;
    private int layerMax = ALL;
    private Swaps swaps = Swaps.NONE;
    private Repeat repeat = Repeat.NONE;
    private int revision;

    /**
     * @param file  path relative to the schematics folder, with '/' separators
     * @param world the world it belongs to ({@link SchematicManager#worldKey()})
     */
    public Placement(UUID id, String file, String world, BlockPos origin) {
        this.id = id;
        this.file = file;
        this.world = world;
        this.origin = origin.immutable();
    }

    public UUID id() {
        return this.id;
    }

    public String file() {
        return this.file;
    }

    public String world() {
        return this.world;
    }

    public BlockPos origin() {
        return this.origin;
    }

    public Rotation rotation() {
        return this.rotation;
    }

    public Mirror mirror() {
        return this.mirror;
    }

    public int layerMin() {
        return this.layerMin;
    }

    /** Inclusive; {@link #ALL} for no upper limit. */
    public int layerMax() {
        return this.layerMax;
    }

    public int revision() {
        return this.revision;
    }

    public PlacementTransform transform() {
        return new PlacementTransform(this.origin, this.rotation, this.mirror);
    }

    public void setOrigin(BlockPos origin) {
        if (!origin.equals(this.origin)) {
            this.origin = origin.immutable();
            this.revision++;
        }
    }

    public void setRotation(Rotation rotation) {
        if (rotation != this.rotation) {
            this.rotation = rotation;
            this.revision++;
        }
    }

    public void setMirror(Mirror mirror) {
        if (mirror != this.mirror) {
            this.mirror = mirror;
            this.revision++;
        }
    }

    /** Clamps to {@code min >= 0} and {@code max >= min}. */
    public void setLayers(int min, int max) {
        int newMin = Math.max(0, min);
        int newMax = Math.max(newMin, max);
        if (newMin != this.layerMin || newMax != this.layerMax) {
            this.layerMin = newMin;
            this.layerMax = newMax;
            this.revision++;
        }
    }

    /** Blocks of the file this placement shows as others. */
    public Swaps swaps() {
        return this.swaps;
    }

    public void setSwaps(Swaps swaps) {
        if (!swaps.equals(this.swaps)) {
            this.swaps = swaps;
            this.revision++;
        }
    }

    /** How often it stands in a row or grid; {@link Repeat#NONE} for once. */
    public Repeat repeat() {
        return this.repeat;
    }

    public void setRepeat(Repeat repeat) {
        Repeat next = repeat.isNone() ? Repeat.NONE : repeat;
        if (!next.equals(this.repeat)) {
            this.repeat = next;
            this.revision++;
        }
    }

    public boolean allLayers() {
        return this.layerMin == 0 && this.layerMax == ALL;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("id", this.id.toString());
        json.addProperty("file", this.file);
        json.addProperty("world", this.world);
        JsonArray origin = new JsonArray();
        origin.add(this.origin.getX());
        origin.add(this.origin.getY());
        origin.add(this.origin.getZ());
        json.add("origin", origin);
        json.addProperty("rotation", this.rotation.getSerializedName());
        json.addProperty("mirror", this.mirror.getSerializedName());
        json.addProperty("layerMin", this.layerMin);
        if (this.layerMax != ALL) {
            json.addProperty("layerMax", this.layerMax);
        }
        if (!this.swaps.isEmpty()) {
            json.add("swaps", this.swaps.toJson());
        }
        if (!this.repeat.isNone()) {
            json.add("repeat", this.repeat.toJson());
        }
        return json;
    }

    /** Reads {@link #toJson()}; throws on missing id/file/origin. */
    public static Placement fromJson(JsonObject json) {
        JsonArray origin = json.getAsJsonArray("origin");
        Placement placement = new Placement(
                UUID.fromString(json.get("id").getAsString()),
                json.get("file").getAsString(),
                json.has("world") ? json.get("world").getAsString() : "",
                new BlockPos(origin.get(0).getAsInt(), origin.get(1).getAsInt(), origin.get(2).getAsInt()));
        placement.rotation = rotationByName(json.has("rotation") ? json.get("rotation").getAsString() : "none");
        placement.mirror = mirrorByName(json.has("mirror") ? json.get("mirror").getAsString() : "none");
        placement.setLayers(json.has("layerMin") ? json.get("layerMin").getAsInt() : 0,
                json.has("layerMax") ? json.get("layerMax").getAsInt() : ALL);
        if (json.get("swaps") instanceof JsonObject swaps) {
            placement.setSwaps(Swaps.fromJson(swaps));
        }
        if (json.get("repeat") instanceof JsonObject repeat) {
            placement.setRepeat(Repeat.fromJson(repeat));
        }
        placement.revision = 0;
        return placement;
    }

    static Rotation rotationByName(String name) {
        for (Rotation rotation : Rotation.values()) {
            if (rotation.getSerializedName().equals(name) || rotation.name().equalsIgnoreCase(name)) {
                return rotation;
            }
        }
        return Rotation.NONE;
    }

    static Mirror mirrorByName(String name) {
        for (Mirror mirror : Mirror.values()) {
            if (mirror.getSerializedName().equals(name) || mirror.name().equalsIgnoreCase(name)) {
                return mirror;
            }
        }
        return Mirror.NONE;
    }

    /** "0°", "90°", ... clockwise. */
    public static String rotationLabel(Rotation rotation) {
        return switch (rotation) {
            case NONE -> "0°";
            case CLOCKWISE_90 -> "90°";
            case CLOCKWISE_180 -> "180°";
            case COUNTERCLOCKWISE_90 -> "270°";
        };
    }

    public static String mirrorLabel(Mirror mirror) {
        return switch (mirror) {
            case NONE -> JelloText.t("schematic.mirror.none", "None");
            case LEFT_RIGHT -> JelloText.t("schematic.mirror.leftRight", "Left-right");
            case FRONT_BACK -> JelloText.t("schematic.mirror.frontBack", "Front-back");
        };
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%s @ %d %d %d %s %s layers %d-%s", this.file, this.origin.getX(), this.origin.getY(),
                this.origin.getZ(), this.rotation, this.mirror, this.layerMin, this.layerMax == ALL ? "all" : String.valueOf(this.layerMax));
    }
}
