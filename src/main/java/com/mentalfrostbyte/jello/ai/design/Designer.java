package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import com.mentalfrostbyte.jello.ai.tell.TellJello;
import com.mentalfrostbyte.jello.ai.tell.TellProvider;
import com.mentalfrostbyte.jello.ai.tell.TellText;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Repeat;
import com.mentalfrostbyte.jello.schematic.Swaps;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Build from a description: words to a building that stands in the world as a ghost preview. It ends there. Only
 * {@link #build()} starts the Build job.
 * <p>With Tell Jello on and a model picked, that model designs ({@link DesignWriter}, counted like any other request).
 * Otherwise Jello draws a few shapes of its own ({@link BuiltInDesigns}). The design is a normal file in
 * {@code schematics/designs/}, selected as this world's placement, so the preview, the materials list and the Build job
 * see it like any schematic. Files and placements the player made are never written over or removed.
 * <p>For a screen: read {@link #view()} each frame; call {@link #design}, {@link #change}, {@link #build},
 * {@link #discard} and {@link #cancel}. All on the client thread.
 */
public final class Designer {
    private static final Logger LOG = LoggerFactory.getLogger("Jello Design");
    /** Longest request, in characters. */
    public static final int MAX_WORDS = 400;
    /** Blocks between the player and the front of a new design. */
    private static final int GAP = 3;
    private static @Nullable Designer instance;

    /**
     * The design that is up.
     *
     * @param spec    what the built-in generator made it from, or null when a model did
     * @param earlier the file of the schematic that was active before it, or null
     * @param started a Build job was started for it: its file is then left as it is
     */
    private record Current(Design design, DesignExpander.Result built, BuiltInDesigns.@Nullable Spec spec, DesignFiles.Saved saved,
                           @Nullable String earlier, List<Materials.Entry> materials, List<String> notes, String model, boolean started) {
        Schematic schematic() {
            return java.util.Objects.requireNonNull(this.built.schematic());
        }
    }

    /**
     * One line of the talk about the design that is up.
     *
     * @param mine    the player said it; otherwise Jello did
     * @param model   who designed it, "" for Jello's own shapes and for the player's lines
     * @param seconds how long it took, or -1 when that isn't worth saying
     * @param change  which change this was, from 1; 0 for a new design and for anything that failed
     * @param failed  it says why nothing came of the request
     */
    public record Said(boolean mine, String text, String model, double dollars, boolean costKnown, int seconds, int change, boolean failed) {
        static Said player(String text) {
            return new Said(true, text, "", 0, true, -1, 0, false);
        }
    }

    /** Lines kept of one talk. */
    private static final int MAX_SAID = 60;
    /** Changes that can be undone. */
    private static final int MAX_UNDO = 20;

    /** The talk since the last new design; a screen that is opened again still shows it. */
    private final List<Said> said = new ArrayList<>();
    /** What the design was before each change, the latest last. */
    private final java.util.ArrayDeque<Current> undo = new java.util.ArrayDeque<>();
    private int changes;
    private long askedAt;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Jello Design");
        thread.setDaemon(true);
        return thread;
    });
    private @Nullable Current current;
    private DesignView.State busy = DesignView.State.NONE;
    private String words = "";
    private boolean change;
    private @Nullable String error;
    private int calls;
    private double dollars;
    private boolean costKnown = true;
    /** Goes up with every request and cancel: a late answer to an older one is dropped. */
    private int request;
    private java.util.concurrent.@Nullable Future<?> running;
    /** Hears the end of a request once: a design is ready, or why not. */
    private @Nullable Consumer<DesignView> done;

    private Designer() {
    }

    public static Designer get() {
        if (instance == null) {
            instance = new Designer();
        }
        return instance;
    }

    // ---- For the screen --------------------------------------------------------------------------------------------

    public DesignView view() {
        Current c = this.current;
        DesignView.State state = this.busy != DesignView.State.NONE ? this.busy : c != null ? DesignView.State.READY
                : this.error != null ? DesignView.State.FAILED : DesignView.State.NONE;
        return c == null
                ? new DesignView(state, this.words, this.change, "", null, 0, 0, 0, 0, List.of(), List.of(), "", this.calls, this.dollars,
                this.costKnown, this.error)
                : new DesignView(state, this.words, this.change, c.design().name(), c.saved().relative(), c.schematic().sizeX(),
                c.schematic().sizeY(), c.schematic().sizeZ(), c.schematic().blockCount(), c.materials(), c.notes(), c.model(), this.calls,
                this.dollars, this.costKnown, this.error);
    }

    /**
     * Designs a new building from words. The built-in shapes are there at once; a model takes a while.
     *
     * @param done hears how it ended, on the client thread; null when nobody waits for it
     * @return why there is no design (then {@code done} hears nothing), or null when it runs or is ready
     */
    public @Nullable String design(String text, @Nullable Consumer<DesignView> done) {
        return this.ask(text, false, done);
    }

    /** Changes the design that is up: "make it taller", "use spruce". Otherwise as {@link #design}. */
    public @Nullable String change(String text, @Nullable Consumer<DesignView> done) {
        return this.ask(text, true, done);
    }

    /** Stops waiting for the model; the design from before stays. False when nothing was running. */
    public boolean cancel() {
        this.request++;
        this.done = null;
        if (this.running != null) {
            this.running.cancel(true);
            this.running = null;
        }
        boolean was = this.busy != DesignView.State.NONE;
        this.busy = DesignView.State.NONE;
        if (was) {
            this.say(new Said(false, JelloText.t("ai.design.stopped", "Stopped. Nothing changed."), "", 0, true, -1, 0, false));
        }
        return was;
    }

    /** Starts the Build job for the design. This is the only thing here that leads to a placed block. */
    public StartResult build() {
        return this.build(false);
    }

    /** The same; {@code queue} puts it after the running job. */
    public StartResult build(boolean queue) {
        if (this.busy != DesignView.State.NONE) {
            return StartResult.refused(waiting());
        }
        Current c = this.current;
        if (c == null) {
            return StartResult.refused(none());
        }
        SchematicManager schematics = SchematicManager.get();
        Placement placement = schematics.placement(c.saved().relative());
        if (placement == null || Minecraft.getInstance().level == null) {
            return StartResult.refused(JelloText.t("ai.design.notHere", "The design isn't placed in this world. Say “design …” again here."));
        }
        if (schematics.active() != placement) {
            if (building()) {
                return StartResult.refused(busyBuilding());
            }
            schematics.select(c.saved().relative(), null);
        }
        if (schematics.activeView() == null) {
            try {
                schematics.loadNow(c.saved().relative());
            } catch (IOException | SchematicException e) {
                return StartResult.refused(gone(c));
            }
        }
        JobSpec.Build job = new JobSpec.Build(clearInside(c, placement), c.design().name());
        StartResult result = queue ? JelloAi.get().enqueue(job) : JelloAi.get().start(job);
        if (result.accepted()) {
            this.current = new Current(c.design(), c.built(), c.spec(), c.saved(), c.earlier(), c.materials(), c.notes(), c.model(), true);
        }
        return result;
    }

    /** The talk about the design, oldest first. */
    public List<Said> said() {
        return java.util.Collections.unmodifiableList(this.said);
    }

    /** Changes made to the design that is up; the number of the one {@link #undo()} takes back. */
    public int changes() {
        return this.changes;
    }

    /** True when {@link #undo()} has a change to take back. */
    public boolean canUndo() {
        return !this.undo.isEmpty() && this.busy == DesignView.State.NONE && this.current != null && !building();
    }

    /** Takes the last change back; the design stays where it is. Returns why it can't, or null. */
    public @Nullable String undo() {
        if (!this.canUndo()) {
            return building() ? busyBuilding() : this.busy != DesignView.State.NONE ? waiting() : JelloText.t("ai.design.noUndo", "There is no change to take back.");
        }
        Current now = this.current;
        Current earlier = this.undo.removeLast();
        this.error = null;
        this.words = "";
        this.done = null;
        this.undoing = true;
        try {
            this.ready(earlier.design(), earlier.built(), earlier.spec(), earlier.model(), now);
        } finally {
            this.undoing = false;
        }
        if (this.error == null) {
            this.changes--;
            this.say(new Said(false, JelloText.t("ai.design.undone", "Took the last change back."), "", 0, true, -1, 0, false));
        }
        return this.error;
    }

    private boolean undoing;

    private void say(Said line) {
        this.said.add(line);
        if (this.said.size() > MAX_SAID) {
            this.said.removeFirst();
        }
    }

    /**
     * Drops the design: its preview goes, its file too unless the player changed it, and the schematic that was active
     * before it is active again. Blocks already built stay. Returns why it can't, or null.
     */
    public @Nullable String discard() {
        if (this.cancel() && this.current == null) {
            return null;
        }
        Current c = this.current;
        if (c == null) {
            return none();
        }
        if (this.buildingIt(c)) {
            return JelloText.t("ai.design.stopFirst", "Jello AI has a job that builds it. Stop the job first.");
        }
        this.drop(c, true);
        this.current = null;
        this.error = null;
        this.words = "";
        this.said.clear();
        this.undo.clear();
        this.changes = 0;
        return null;
    }

    /** The design's name for "make it taller" to be about, or null when there is none. */
    public @Nullable String currentName() {
        return this.current == null ? null : this.current.design().name();
    }

    // ---- Asking ----------------------------------------------------------------------------------------------------

    private @Nullable String ask(String text, boolean change, @Nullable Consumer<DesignView> done) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return JelloText.t("ai.end.notInWorld", "Not in a world");
        }
        String said = TellText.oneLine(text, MAX_WORDS);
        if (said.isBlank()) {
            return JelloText.t("ai.design.say", "Say what to design, like “a small oak cabin with a porch”.");
        }
        if (this.busy != DesignView.State.NONE) {
            return waiting();
        }
        Current before = this.current;
        if (change && before == null) {
            return none();
        }
        if (building()) {
            return busyBuilding();
        }
        TellJello tell = TellJello.get();
        boolean model = tell.settings().enabled() && tell.provider() != TellProvider.BUILT_IN;
        if (model) {
            TellFailure blocked = tell.callBlocked();
            if (blocked != null) {
                return blocked.getMessage();
            }
        } else if (change && before.spec() == null) {
            return JelloText.t("ai.design.changeNeedsModel", "An AI model made this design, so changing it needs one too. Turn Tell Jello on.");
        }

        this.cancel();
        this.words = said;
        this.change = change;
        this.error = null;
        if (!change) {
            this.said.clear();
        }
        this.say(Said.player(said));
        this.askedAt = System.nanoTime();
        this.calls = 0;
        this.dollars = 0;
        this.costKnown = true;
        if (!model) {
            try {
                BuiltInDesigns.Spec spec = change ? BuiltInDesigns.change(before.spec(), said) : BuiltInDesigns.read(said);
                Design design = BuiltInDesigns.design(spec);
                this.ready(design, DesignExpander.expand(design, true), spec, "", change ? before : null);
            } catch (BuiltInDesigns.Unreadable e) {
                this.failed(e.getMessage());
            }
            if (this.error == null) {
                this.done = done;
                this.tell();
            }
            return this.error;
        }
        this.done = done;

        int request = this.request;
        String world = SchematicManager.worldKey();
        this.busy = DesignView.State.THINKING;
        this.running = this.worker.submit(() -> {
            DesignWriter.Result result;
            try {
                result = new DesignWriter(tell::call).write(said, change ? before.design() : null, () -> mc.execute(() -> {
                    if (request == this.request) {
                        this.busy = DesignView.State.FIXING;
                    }
                }));
            } catch (InterruptedException e) {
                return; // cancelled
            } catch (RuntimeException e) {
                LOG.warn("Designing failed", e);
                result = new DesignWriter.Result(null, null, TellFailure.unreadable().getMessage(), "", 0, 0, true);
            }
            DesignWriter.Result finished = result;
            mc.execute(() -> {
                if (request == this.request) {
                    this.answered(finished, world, change ? before : null);
                }
            });
        });
        return null;
    }

    private void answered(DesignWriter.Result result, String world, @Nullable Current before) {
        this.busy = DesignView.State.NONE;
        this.running = null;
        this.calls = result.calls();
        this.dollars = result.dollars();
        this.costKnown = result.costKnown();
        if (result.design() == null || result.built() == null || result.built().schematic() == null) {
            this.failed(result.error() != null ? result.error() : TellFailure.unreadable().getMessage());
        } else if (Minecraft.getInstance().player == null || !world.equals(SchematicManager.worldKey()) || building()) {
            // The answer cost something: keep it as a file.
            try {
                DesignFiles.Saved saved = DesignFiles.save(SchematicManager.get().schematicsDir(), result.design().name(), result.built().schematic(), null);
                SchematicManager.get().refresh();
                this.failed(JelloText.t("ai.design.savedOnly", "The design is ready, but it can't be shown now. It is saved as {0} in Schematics.", saved.relative()));
            } catch (IOException e) {
                this.failed(cantSave());
            }
        } else {
            this.ready(result.design(), result.built(), null, result.model(), before);
        }
    }

    private void failed(String why) {
        this.error = why;
        if (!this.undoing) {
            this.say(new Said(false, why, "", this.dollars, this.costKnown, -1, 0, true));
        }
        this.tell();
    }

    private void tell() {
        Consumer<DesignView> hears = this.done;
        this.done = null;
        if (hears != null) {
            hears.accept(this.view());
        }
    }

    // ---- The design in the world -----------------------------------------------------------------------------------

    /** Saves it, puts it in the world and shows the preview. */
    private void ready(Design design, DesignExpander.Result built, BuiltInDesigns.@Nullable Spec spec, String model, @Nullable Current before) {
        SchematicManager schematics = SchematicManager.get();
        Schematic schematic = java.util.Objects.requireNonNull(built.schematic());
        LocalPlayer player = java.util.Objects.requireNonNull(Minecraft.getInstance().player);
        Placement active = schematics.active();
        Placement old = before == null ? null : schematics.placement(before.saved().relative());

        // A new design goes in front of the player, front toward them; a change stays where the player has it.
        Rotation rotation = old != null ? old.rotation() : switch (player.getDirection()) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        Mirror mirror = old != null ? old.mirror() : Mirror.NONE;
        BlockPos zero = old != null ? old.origin().subtract(turned(before.built().min(), mirror, rotation))
                : ground(player).relative(player.getDirection(), GAP).subtract(turned(new BlockPos(built.min().getX() + schematic.sizeX() / 2, 0,
                built.min().getZ() + schematic.sizeZ() - 1), mirror, rotation));

        DesignFiles.Saved saved;
        try {
            saved = DesignFiles.save(schematics.schematicsDir(), design.name(), schematic, before != null && !before.started() ? before.saved() : null);
            schematics.refresh();
            schematics.loadNow(saved.relative());
        } catch (IOException | SchematicException e) {
            LOG.warn("Saving a design failed", e);
            this.failed(cantSave());
            return;
        }
        Placement placement = schematics.select(saved.relative(), zero.offset(turned(built.min(), mirror, rotation)));
        placement.setRotation(rotation);
        placement.setMirror(mirror);
        placement.setLayers(0, Placement.ALL);
        placement.setSwaps(old != null ? old.swaps() : Swaps.NONE);
        placement.setRepeat(old != null ? old.repeat() : Repeat.NONE);
        schematics.changed();
        if (before != null && !before.saved().relative().equals(saved.relative()) && !before.started()) {
            this.drop(before, false);
        }

        List<String> notes = new ArrayList<>();
        if (!built.leftOut().isEmpty()) {
            notes.add(JelloText.t("ai.design.leftOut", "Left out, with nothing to hold them: {0}", String.join(", ",
                    built.leftOut().stream().map(p -> blockName(p.subject())).distinct().toList())));
        }
        if (!schematics.previewEnabled() || !schematics.ghostsEnabled()) {
            notes.add(JelloText.t("ai.design.previewOff", "The preview is off in Schematics."));
        }
        String earlier = before != null ? before.earlier() : active == null || active.file().equals(saved.relative()) ? null : active.file();
        this.current = new Current(design, built, spec, saved, earlier, Materials.compute(new PlacementView(schematic, placement), null, null), notes,
                model, false);
        if (!this.undoing) {
            this.remember(before);
        }
        this.tell();
    }

    /** Notes the design that is ready in the talk, and what it was before for {@link #undo()}. */
    private void remember(@Nullable Current before) {
        Current c = java.util.Objects.requireNonNull(this.current);
        if (before == null) {
            this.undo.clear();
            this.changes = 0;
        } else {
            this.undo.addLast(before);
            if (this.undo.size() > MAX_UNDO) {
                this.undo.removeFirst();
            }
            this.changes++;
        }
        Schematic s = c.schematic();
        String size = JelloText.t("ai.design.size", "{0} × {1}, {2} high, {3} blocks", s.sizeX(), s.sizeZ(), s.sizeY(), String.format("%,d", s.blockCount()));
        StringBuilder text = new StringBuilder(before == null ? JelloText.t("ai.design.said.new", "{0}: {1}.", c.design().name(), size)
                : JelloText.t("ai.design.said.changed", "Done. {0} is now {1}.", c.design().name(), size));
        for (String note : c.notes()) {
            text.append(' ').append(note);
        }
        int seconds = c.model().isEmpty() ? -1 : (int) Math.max(1, Math.round((System.nanoTime() - this.askedAt) / 1.0E9));
        this.say(new Said(false, text.toString(), c.model(), this.dollars, this.costKnown, seconds, before == null ? 0 : this.changes, false));
    }

    private static String blockName(String id) {
        DesignBlocks.Read read = DesignBlocks.read(id);
        return read.state() == null ? id : read.state().getBlock().getName().getString();
    }

    private static BlockPos turned(BlockPos pos, Mirror mirror, Rotation rotation) {
        return StructureTemplate.transform(pos, mirror, rotation, BlockPos.ZERO);
    }

    /** The first layer above the ground at the player's feet, also for one who is in the air. */
    private static BlockPos ground(LocalPlayer player) {
        BlockPos feet = player.blockPosition();
        for (int down = 0; down < 24; down++) {
            BlockPos at = feet.below(down);
            if (!player.level().getBlockState(at.below()).getCollisionShape(player.level(), at.below()).isEmpty()) {
                return at;
            }
        }
        return feet;
    }

    /** Takes a design's own placement and file away, and nothing else. */
    private void drop(Current c, boolean back) {
        SchematicManager schematics = SchematicManager.get();
        Placement placement = schematics.placement(c.saved().relative());
        boolean active = placement != null && schematics.active() == placement;
        if (placement != null) {
            schematics.remove(placement);
        }
        if (c.saved().untouched()) {
            try {
                Files.deleteIfExists(c.saved().path());
            } catch (IOException e) {
                LOG.warn("Could not delete {}", c.saved().relative());
            }
            schematics.refresh();
        }
        if (back && active && c.earlier() != null && schematics.placement(c.earlier()) != null) {
            schematics.select(c.earlier(), null);
        }
    }

    /** Clear the rooms while building, unless something with a content (a chest, a furnace) stands in one. */
    private static boolean clearInside(Current c, Placement placement) {
        Schematic s = c.schematic();
        for (int y = 0; y < s.sizeY(); y++) {
            for (int z = 0; z < s.sizeZ(); z++) {
                for (int x = 0; x < s.sizeX(); x++) {
                    if (s.get(x, y, z).isAir()
                            && Minecraft.getInstance().level.getBlockState(placement.transform().toWorld(x, y, z)).hasBlockEntity()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // ---- What stands in the way -----------------------------------------------------------------------------------

    /**
     * A job builds the active schematic, or will: it must not be swapped under it, or that job would build something the
     * player never said to build. A goal the model plans ("build the schematic") counts, whatever its step is now.
     */
    private static boolean building() {
        JelloAi ai = JelloAi.get();
        return ai.available() && (builds(ai.status().job()) && working(ai.status().phase()) || ai.queue().stream().anyMatch(q -> builds(q.spec())))
                || SchematicBuilder.get().isRunning();
    }

    private static boolean builds(@Nullable JobSpec job) {
        return job instanceof JobSpec.Build || job instanceof JobSpec.Goal goal && goal.task() != null;
    }

    private boolean buildingIt(Current c) {
        Placement active = SchematicManager.get().active();
        return building() && active != null && active.file().equals(c.saved().relative());
    }

    private static boolean working(AiStatus.Phase phase) {
        return switch (phase) {
            case IDLE, DONE -> false;
            default -> true;
        };
    }

    /** Why nothing can be changed or built: there is no design. */
    public static String none() {
        return JelloText.t("ai.design.none", "There is no design yet. Say “design a small oak cabin”.");
    }

    private static String waiting() {
        return JelloText.t("ai.design.waiting", "Jello is still designing.");
    }

    private static String busyBuilding() {
        return JelloText.t("ai.design.building", "Jello AI has a job that may build. Stop it or wait until it is done.");
    }

    private static String cantSave() {
        return JelloText.t("ai.design.cantSave", "The design couldn't be saved to the schematics folder.");
    }

    private static String gone(Current c) {
        return JelloText.t("ai.design.gone", "{0} can't be read any more.", c.saved().relative());
    }
}
