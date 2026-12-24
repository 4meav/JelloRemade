package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.schematic.Materials;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Where the current design is, for a screen to draw. Read-only; {@link Designer#view()} makes one.
 *
 * @param state     see {@link State}
 * @param words     what the player last asked for, or ""
 * @param change    those words change the design instead of asking for a new one
 * @param name      the design's name, or "" when there is none
 * @param file      its file under the schematics folder ("designs/oak-cabin.schem"), or null when there is none
 * @param sizeX     blocks from side to side, front looking south
 * @param sizeY     blocks high
 * @param sizeZ     blocks from front to back
 * @param blocks    blocks it places
 * @param materials what it takes in all, most first; what is still missing is {@code SchematicManager.materials()}
 * @param notes     things to tell the player about it, such as what was left out
 * @param model     the model that designed it, or "" for Jello's own shapes
 * @param calls     requests the last words took
 * @param dollars   what those cost
 * @param costKnown false when the service's prices aren't known
 * @param error     why the last words made no design, or null; an earlier design stays
 */
public record DesignView(State state, String words, boolean change, String name, @Nullable String file, int sizeX, int sizeY, int sizeZ,
                         long blocks, List<Materials.Entry> materials, List<String> notes, String model, int calls, double dollars,
                         boolean costKnown, @Nullable String error) {
    public enum State {
        /** Nothing designed yet. */
        NONE,
        /** The model is designing. */
        THINKING,
        /** The first answer didn't check out; the model is fixing it. */
        FIXING,
        /** {@link #file} is previewed in the world. Nothing is built until {@link Designer#build()}. */
        READY,
        /** The last words made no design and there is no earlier one: {@link #error}. */
        FAILED
    }

    public DesignView {
        materials = List.copyOf(materials);
        notes = List.copyOf(notes);
    }

    public boolean busy() {
        return this.state == State.THINKING || this.state == State.FIXING;
    }
}
