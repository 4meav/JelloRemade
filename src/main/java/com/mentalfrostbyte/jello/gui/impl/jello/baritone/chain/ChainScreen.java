package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner.Slot;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner.State;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The chain builder: compose what Baritone does and what happens after it, read as a sentence ("Go to Home, then
 * Mine 16 diamond ore, then Disconnect"). Steps are chips: click one to edit it, drag to reorder, add more with the
 * tiles below. Saved chains ("routines") sit in the sidebar. While a job runs, new steps are added after it; while a
 * chain runs, the chips show its progress and pending steps stay editable. A "When..." chip at the head of the sentence
 * picks what starts a saved routine on its own (inventory full, low health, a player nearby, every few minutes); the
 * routine's switch in the sidebar arms it. Drawn like the welcome tour: springs, a white card, an accent band, and a
 * coach mark the first time.
 */
public class ChainScreen extends Screen {
    private static final float W = 820;
    private static final float H = 500;
    private static final float SIDE = 228;
    private static final float BAND_Y = 84;
    private static final float BAND_H = 150;
    private static final float CHIP_H = 34;
    private static final float ROW_H = 28;

    /** The draft survives closing the screen. */
    private static final List<Slot> DRAFT = new ArrayList<>();
    private static @Nullable String draftName;
    private static ChainTrigger draftTrigger = ChainTrigger.MANUAL;
    /** An example routine, read when drawn so it follows the language. */
    private static String example() {
        return JelloText.t("pathing.screen.chain.example", "when your inventory is full, go to Home, then deposit, then go back");
    }

    private static String whenWord() {
        return JelloText.t("pathing.screen.chain.when", "WHEN");
    }

    private static String nowWord() {
        return JelloText.t("pathing.screen.chain.now", "NOW");
    }

    private enum Mode { NEW, ATTACH, LIVE }

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(float mx, float my) {
            return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
        }
    }

    private record ChipHit(Slot slot, float x, float y, float w, float h) {
        boolean in(float mx, float my) {
            return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
        }
    }

    /** A chip's animated place in the sentence. */
    private static final class Anim {
        final Spring x;
        final Spring y;
        final Spring appear = new Spring(0, Spring.BOUNCY_OMEGA);
        final Spring connX;
        final Spring connY;

        Anim(float x, float y) {
            this.x = new Spring(x, Spring.SOFT_OMEGA);
            this.y = new Spring(y, Spring.SOFT_OMEGA);
            this.connX = new Spring(x, Spring.SOFT_OMEGA);
            this.connY = new Spring(y, Spring.SOFT_OMEGA);
            this.appear.target(1);
        }
    }

    /** A one-line text field drawn by this screen. */
    private final class Field {
        final StringBuilder text = new StringBuilder();
        final String placeholder;
        final int max;
        final Consumer<String> onChange;

        Field(String placeholder, int max, Consumer<String> onChange) {
            this.placeholder = placeholder;
            this.max = max;
            this.onChange = onChange;
        }

        void set(String value) {
            this.text.setLength(0);
            this.text.append(value);
        }

        String get() {
            return this.text.toString();
        }

        void draw(String id, float x, float y, float w, float a) {
            boolean focused = ChainScreen.this.focus == this;
            float f = ChainScreen.this.spring("field:" + id, focused ? 1 : 0, Spring.FAST_OMEGA);
            UxRender.round(x, y, w, 32, 9, alpha(UxRender.WHITE, a));
            UxRender.roundStroke(x + 0.5F, y + 0.5F, w - 1, 31, 9, 1 + f, alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, f), (0.1F + 0.5F * f) * a));
            float ty = y + (32 - UxRender.height(UxRender.LIGHT18)) / 2.0F;
            UxRender.clip(x + 6, y, w - 12, 32);
            if (this.text.isEmpty()) {
                UxRender.text(UxRender.LIGHT18, x + 12, ty, this.placeholder, alpha(UxRender.TEXT, 0.3F * a));
            } else {
                UxRender.text(UxRender.LIGHT18, x + 12, ty, this.get(), alpha(UxRender.TEXT, 0.8F * a));
            }
            if (focused && (SigmaClock.millis() / 530L) % 2 == 0) {
                float cx = x + 12 + (this.text.isEmpty() ? 0 : UxRender.width(UxRender.LIGHT18, this.get())) + 1;
                UxRender.rect(cx, y + 8, 1.5F, 16, alpha(UxRender.ACCENT, a));
            }
            UxRender.unclip();
            ChainScreen.this.hit(x, y, w, 32, () -> ChainScreen.this.focus = this);
        }

        void type(char c) {
            if (this.text.length() < this.max) {
                this.text.append(c);
                this.onChange.accept(this.get());
            }
        }

        void backspace() {
            if (!this.text.isEmpty()) {
                this.text.setLength(this.text.length() - 1);
                this.onChange.accept(this.get());
            }
        }
    }

    private final boolean fromHub;
    private Mode mode;
    private @Nullable String adoptedLabel;
    private final Spring open = new Spring(0, Spring.BOUNCY_OMEGA);
    private final Map<String, Spring> springs = new HashMap<>();
    private final Map<Slot, Anim> anims = new IdentityHashMap<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<ChipHit> chipHits = new ArrayList<>();
    private @Nullable Slot selected;
    /** The When chip is selected: the lower pane shows the trigger menu. */
    private boolean whenSelected;
    private float @Nullable [] whenChip;
    private int mouseX = -1;
    private int mouseY = -1;
    private boolean closed;
    private final long openedAt = System.currentTimeMillis();
    // drag
    private @Nullable Slot pressed;
    private float pressX;
    private float pressY;
    private float grabDx;
    private float grabDy;
    private boolean dragging;
    // coach mark
    private boolean coach;
    private final Spring coachIn = new Spring(0, Spring.BOUNCY_OMEGA);
    private float[] addChip;
    // fields
    private @Nullable Field focus;
    private boolean naming;
    private final Field coordsField = new Field(JelloText.t("pathing.screen.chain.field.coords", "x y z, like 120 64 -300"), 48, text -> this.edit(s -> s.withTarget(text.trim(), "")));
    private final Field commandField = new Field(JelloText.t("pathing.screen.chain.field.command", ".command, like .friend add Notch"), 96, text -> this.edit(s -> s.withTarget(text, "")));
    private final Field notifyField = new Field(JelloText.t("pathing.screen.chain.field.message", "Message"), 80, text -> this.edit(s -> s.withTarget(text, "")));
    private final Field moduleField = new Field(JelloText.t("pathing.screen.chain.field.searchModules", "Search modules"), 32, text -> this.scrollTo("list", 0));
    private final Field nameField = new Field(JelloText.t("pathing.screen.chain.field.routineName", "Routine name"), 32, text -> {
    });
    private final Map<String, Spring> scrolls = new HashMap<>();
    private float[] listRect;
    private @Nullable String listId;
    private int listRows;
    private @Nullable String message;
    private boolean messageSaved;
    private long messageAt;

    public ChainScreen(boolean fromHub) {
        super("Chain");
        this.setListening(false);
        this.fromHub = fromHub;
        UxRender.blur();
        this.open.target(1);
        this.coach = !Routines.coachSeen() || !Routines.triggerCoachSeen();
        this.refreshMode();
    }

    /** Opens the builder; from the Hub, closing it goes back to the Hub. */
    public static void open(boolean fromHub) {
        UxScreens.open(() -> new ChainScreen(fromHub));
    }

    /** Opens the builder with {@code routine} loaded. */
    public static void openRoutine(Routines.Routine routine) {
        load(routine);
        open(false);
    }

    private static void load(Routines.Routine routine) {
        DRAFT.clear();
        routine.steps().forEach(step -> DRAFT.add(new Slot(step)));
        draftName = routine.name();
        draftTrigger = routine.trigger();
    }

    private static void clearDraft() {
        DRAFT.clear();
        draftName = null;
        draftTrigger = ChainTrigger.MANUAL;
    }

    // =====================================================================================================
    // Model
    // =====================================================================================================

    private void refreshMode() {
        ChainRunner runner = ChainRunner.get();
        PathStatus status = PathingService.get().status();
        if (runner.isRunning() || (this.mode == Mode.LIVE && !runner.slots().isEmpty())) {
            this.mode = Mode.LIVE;
        } else if (status.isActive()) {
            this.mode = Mode.ATTACH;
            String destination = status.goal() == null ? JelloText.t("pathing.screen.chain.destination", "destination") : status.goal();
            this.adoptedLabel = W2Services.isJob(status) ? destination : status.state() == PathStatus.State.GUIDING
                    ? JelloText.t("pathing.screen.chain.guidingTo", "Guiding to {0}", destination) : JelloText.t("pathing.screen.chain.goingTo", "Going to {0}", destination);
        } else {
            this.mode = Mode.NEW;
        }
    }

    /** The chips in order: the runner's slots while live, else the draft. */
    private List<Slot> items() {
        return this.mode == Mode.LIVE ? ChainRunner.get().slots() : DRAFT;
    }

    private List<ChainStep> draftSteps() {
        List<ChainStep> steps = new ArrayList<>();
        DRAFT.forEach(slot -> steps.add(slot.step));
        return steps;
    }

    /** Index of the first chip that may move (after the running step and the adopted job). */
    private int firstEditable() {
        List<Slot> items = this.items();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).editable()) {
                return i;
            }
        }
        return items.size();
    }

    private void edit(java.util.function.UnaryOperator<ChainStep> change) {
        if (this.selected != null && this.selected.editable()) {
            this.selected.step = change.apply(this.selected.step);
        }
    }

    private void add(ChainStep.Kind kind) {
        List<Slot> items = this.items();
        if (this.mode == Mode.LIVE && !ChainRunner.get().isRunning()) {
            // a finished run: start a new draft from its steps
            this.startDraftFromRun();
            items = DRAFT;
        }
        Slot slot = new Slot(ChainStep.create(kind, ChainStep.When.SUCCESS));
        if (this.mode == Mode.LIVE) {
            ChainRunner.get().append(slot.step);
            slot = items.getLast();
        } else {
            items.add(slot);
        }
        this.select(slot);
        UxRender.sound("click");
    }

    private void startDraftFromRun() {
        DRAFT.clear();
        for (Slot slot : ChainRunner.get().slots()) {
            if (slot.adopted == null) {
                DRAFT.add(new Slot(slot.step));
            }
        }
        draftName = ChainRunner.get().name();
        Routines.Routine saved = draftName != null ? Routines.find(draftName) : null;
        draftTrigger = saved != null ? saved.trigger() : ChainTrigger.MANUAL;
        this.mode = Mode.NEW;
        this.selected = null;
        this.whenSelected = false;
    }

    private void remove(Slot slot) {
        if (!slot.editable()) {
            return;
        }
        this.items().remove(slot);
        if (this.selected == slot) {
            this.selected = null;
        }
        this.focus = null;
        UxRender.sound("click");
    }

    private void select(@Nullable Slot slot) {
        this.selected = slot;
        this.whenSelected = false;
        this.focus = null;
        this.scrolls.clear();
        if (slot != null) {
            ChainStep step = slot.step;
            this.coordsField.set(step.kind() == ChainStep.Kind.GOTO_COORDS ? step.target() : "");
            this.commandField.set(step.kind() == ChainStep.Kind.COMMAND ? step.target() : "");
            this.notifyField.set(step.kind() == ChainStep.Kind.NOTIFY ? step.target() : "");
            this.moduleField.set("");
            if (step.kind() == ChainStep.Kind.GOTO_COORDS || step.kind() == ChainStep.Kind.COMMAND) {
                this.focus = step.kind() == ChainStep.Kind.GOTO_COORDS ? this.coordsField : this.commandField;
            }
        }
    }

    private void selectWhen() {
        boolean was = this.whenSelected;
        this.select(null);
        this.whenSelected = !was;
        UxRender.sound("click");
    }

    private void toggleArmed(Routines.Routine routine) {
        if (Chains.setArmed(routine, !routine.armed())) {
            this.say(routine.armed() ? JelloText.t("pathing.screen.chain.isOff", "{0} is off", routine.name()) : JelloText.t("pathing.screen.chain.armed", "Armed {0}", routine.name()));
            UxRender.sound(routine.armed() ? "click" : "activate");
        }
    }

    private void say(String text) {
        this.message = text;
        this.messageSaved = false;
        this.messageAt = System.currentTimeMillis();
    }

    private void primary() {
        ChainRunner runner = ChainRunner.get();
        if (this.mode == Mode.LIVE) {
            if (runner.isRunning()) {
                runner.cancel(JelloText.t("pathing.screen.chain.stopped", "Stopped"), true);
            } else {
                this.startDraftFromRun();
                this.primary();
            }
            return;
        }
        String problem = this.mode == Mode.ATTACH ? runner.attach(this.draftSteps()) : runner.run(draftName, this.draftSteps());
        if (problem != null) {
            this.say(problem);
            UxRender.sound("error");
            return;
        }
        UxRender.sound("activate");
        DRAFT.clear();
        this.mode = Mode.LIVE;
        this.selected = null;
        this.close();
    }

    private void saveRoutine() {
        String name = this.nameField.get().trim();
        if (name.isEmpty()) {
            this.say(JelloText.t("pathing.screen.chain.giveName", "Give the routine a name"));
            return;
        }
        List<ChainStep> steps = new ArrayList<>();
        for (Slot slot : this.items()) {
            if (slot.adopted == null) {
                steps.add(slot.step);
            }
        }
        if (steps.isEmpty()) {
            this.say(JelloText.t("pathing.screen.chain.addStepFirst", "Add a step first"));
            return;
        }
        ChainTrigger trigger = draftTrigger;
        if (this.mode == Mode.LIVE) {
            Routines.Routine existing = Routines.find(name);
            trigger = existing != null ? existing.trigger() : ChainTrigger.MANUAL;
        }
        Routines.put(name, steps, trigger);
        draftName = name;
        this.naming = false;
        this.focus = null;
        this.say(JelloText.t("pathing.screen.chain.saved", "Saved {0}", name));
        this.messageSaved = true;
        UxRender.sound("pop");
    }

    private void runRoutine(Routines.Routine routine) {
        String problem = ChainRunner.get().run(routine.name(), routine.steps());
        if (problem != null) {
            this.say(problem);
            UxRender.sound("error");
            return;
        }
        UxRender.sound("activate");
        this.mode = Mode.LIVE;
        this.close();
    }

    public void close() {
        if (!this.closed) {
            this.closed = true;
            this.focus = null;
            UxScreens.beginClose(this.open);
        }
    }

    private void dismissCoach() {
        if (this.coach) {
            this.coach = false;
            Routines.setCoachSeen();
        }
    }

    /** The first coach mark points at Add; the second (for people who saw the first before triggers) at When. */
    private float @Nullable [] coachTarget() {
        return !Routines.coachSeen() ? this.addChip : this.whenChip;
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    private float scale() {
        return Math.min(1.0F, Math.min((this.widthA - 40) / W, (this.heightA - 40) / H));
    }

    private float cardX() {
        return (this.widthA - W) / 2.0F;
    }

    private float cardY() {
        return (this.heightA - H) / 2.0F;
    }

    /** The mouse in card space (the card is scaled down on small screens). */
    private float mx() {
        float c = this.widthA / 2.0F;
        return c + (this.mouseX - c) / this.scale();
    }

    private float my() {
        float c = this.heightA / 2.0F;
        return c + (this.mouseY - c) / this.scale();
    }

    private boolean over(float x, float y, float w, float h) {
        float mx = this.mx(), my = this.my();
        return this.mouseX >= 0 && mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void hit(float x, float y, float w, float h, Runnable action) {
        this.hits.add(new Hit(x, y, w, h, action));
    }

    private float spring(String id, float target, float preset) {
        return this.springs.computeIfAbsent(id, k -> new Spring(target, preset)).target(target).get();
    }

    private float hover(String id, float x, float y, float w, float h) {
        return this.spring("hover:" + id, this.over(x, y, w, h) && !this.dragging ? 1 : 0, Spring.FAST_OMEGA);
    }

    private void scrollTo(String id, float value) {
        this.scrolls.computeIfAbsent(id, k -> new Spring(0, Spring.SOFT_OMEGA)).snap(value);
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.pressed != null && !this.dragging && Math.hypot(this.mx() - this.pressX, this.my() - this.pressY) > 5) {
            this.dragging = this.pressed.editable();
        }
        if (this.dragging && this.pressed != null) {
            this.dragTo(this.pressed);
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.closed) {
            return true;
        }
        float mx = this.mx(), my = this.my();
        if (this.coach && System.currentTimeMillis() - this.openedAt > 500) {
            this.dismissCoach();
        }
        for (ChipHit chip : this.chipHits) {
            if (chip.in(mx, my)) {
                this.pressed = chip.slot();
                this.pressX = mx;
                this.pressY = my;
                Anim anim = this.anims.get(chip.slot());
                this.grabDx = mx - (anim != null ? anim.x.peek() : chip.x());
                this.grabDy = my - (anim != null ? anim.y.peek() : chip.y());
                return true;
            }
        }
        for (int i = this.hits.size() - 1; i >= 0; i--) {
            Hit hit = this.hits.get(i);
            if (hit.in(mx, my)) {
                // a click elsewhere leaves the field; a field's own hit focuses it again
                this.focus = null;
                hit.action().run();
                return true;
            }
        }
        float x = this.cardX(), y = this.cardY();
        if (mx < x || mx > x + W || my < y || my > y + H) {
            this.close();
        } else {
            this.focus = null;
        }
        return true;
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int button) {
        Slot slot = this.pressed;
        this.pressed = null;
        if (slot == null) {
            return;
        }
        if (this.dragging) {
            this.dragging = false;
            UxRender.sound("click");
            return;
        }
        this.select(this.selected == slot ? null : slot);
        UxRender.sound("click");
    }

    /** Moves the dragged chip to where the mouse is in the sentence. */
    private void dragTo(Slot slot) {
        List<Slot> items = this.items();
        int from = items.indexOf(slot);
        if (from < 0) {
            this.dragging = false;
            return;
        }
        float mx = this.mx(), my = this.my();
        int target = from;
        float best = Float.MAX_VALUE;
        for (ChipHit chip : this.chipHits) {
            int index = items.indexOf(chip.slot());
            if (index < 0) {
                continue;
            }
            float cx = chip.x() + chip.w() / 2, cy = chip.y() + chip.h() / 2;
            float d = Math.abs(mx - cx) + Math.abs(my - cy) * 3;
            if (d < best) {
                best = d;
                target = index;
            }
        }
        target = Math.max(this.firstEditable(), Math.min(items.size() - 1, target));
        if (target != from) {
            items.remove(from);
            items.add(target, slot);
        }
    }

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        if (this.focus != null) {
            switch (key) {
                case 256, 257, 335 -> {
                    if (this.focus == this.nameField && key != 256) {
                        this.saveRoutine();
                    } else {
                        this.focus = null;
                    }
                }
                case 259 -> this.focus.backspace();
                default -> {
                }
            }
            return;
        }
        switch (key) {
            case 256 -> {
                if (this.coach) {
                    this.dismissCoach();
                } else if (this.naming) {
                    this.naming = false;
                } else if (this.whenSelected) {
                    this.whenSelected = false;
                } else if (this.selected != null) {
                    this.select(null);
                } else {
                    this.close();
                }
            }
            case 259, 261 -> {
                if (this.selected != null) {
                    this.remove(this.selected);
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void charTyped(char typed) {
        if (this.closed || this.focus == null || typed < 32 || typed == 127 || System.currentTimeMillis() - this.openedAt < 150L) {
            return;
        }
        this.focus.type(typed);
    }

    @Override
    public void voidEvent3(float amount) {
        if (this.listRect != null && this.listId != null && this.over(this.listRect[0], this.listRect[1], this.listRect[2], this.listRect[3])) {
            Spring scroll = this.scrolls.computeIfAbsent(this.listId, k -> new Spring(0, Spring.SOFT_OMEGA));
            float max = Math.max(0, this.listRows * ROW_H - this.listRect[3]);
            scroll.target(Math.max(0, Math.min(max, scroll.target() - amount * ROW_H * 1.5F)));
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(float partialTicks) {
        if (this.closed && UxScreens.closeFinished(this, this.open)) {
            if (this.fromHub && net.minecraft.client.Minecraft.getInstance().gui.screen() == null) {
                UxScreens.openByName(UxScreens.BARITONE_HUB);
            }
            return;
        }
        if (this.mode != Mode.LIVE) {
            this.refreshMode();
        }
        this.hits.clear();
        this.chipHits.clear();
        this.whenChip = null;
        this.listRect = null;
        this.listId = null;
        float o = Math.max(0, Math.min(1, this.open.get()));
        float a = Math.min(1, o);
        float x = this.cardX(), y = this.cardY();
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(UxRender.TEXT, 0.2F * a));
        GL11.glPushMatrix();
        float s = this.scale() * (0.9F + 0.1F * o);
        GL11.glTranslatef(this.widthA / 2.0F, this.heightA / 2.0F, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-this.widthA / 2.0F, -this.heightA / 2.0F, 0);
        UxRender.shadow(x, y, W, H, 18, 30, 8, 0.14F * a);
        UxRender.round(x, y, W, H, 18, alpha(UxRender.WHITE, a));

        this.drawSidebar(x, y, a);
        float mx0 = x + SIDE;
        this.drawHeader(mx0, y, a);
        this.drawSentence(mx0 + 14, y + BAND_Y, W - SIDE - 28, BAND_H, a);
        float lowerY = y + BAND_Y + BAND_H + 18;
        float lowerH = H - (BAND_Y + BAND_H + 18) - 72;
        if (this.whenSelected && this.mode == Mode.NEW && !this.items().isEmpty()) {
            this.drawWhenEditor(mx0 + 28, lowerY, W - SIDE - 56, lowerH, a);
        } else if (this.selected != null && this.items().contains(this.selected)) {
            this.whenSelected = false;
            this.drawEditor(this.selected, mx0 + 28, lowerY, W - SIDE - 56, lowerH, a);
        } else {
            this.whenSelected = false;
            this.selected = null;
            this.drawAddTiles(mx0 + 28, lowerY, W - SIDE - 56, lowerH, a);
        }
        this.drawFooter(mx0 + 28, y + H - 58, W - SIDE - 56, a);
        this.drawClose(x + W - 34, y + 30, a);
        if (this.coach && this.coachTarget() != null) {
            this.drawCoach(a);
        }
        GL11.glPopMatrix();
    }

    private void drawClose(float cx, float cy, float a) {
        float h = this.hover("close", cx - 14, cy - 14, 28, 28);
        UxRender.circle(cx, cy, 14, alpha(UxRender.TEXT, (0.04F + 0.05F * h) * a));
        UxIcons.CROSS.draw(cx, cy, 11, alpha(UxRender.TEXT, (0.45F + 0.3F * h) * a));
        this.hit(cx - 14, cy - 14, 28, 28, this::close);
    }

    private void drawHeader(float x, float y, float a) {
        String title = switch (this.mode) {
            case LIVE -> ChainRunner.get().name() != null ? ChainRunner.get().name() : JelloText.t("pathing.screen.chain.chain", "Chain");
            case ATTACH -> JelloText.t("pathing.screen.chain.afterThisJob", "After this job");
            case NEW -> draftName != null ? draftName : JelloText.t("pathing.screen.chain.newChain", "New chain");
        };
        String subtitle = switch (this.mode) {
            case LIVE -> ChainRunner.get().isRunning()
                    ? (ChainRunner.get().triggerReason() != null ? JelloText.t("pathing.screen.chain.triggerSubtitle", "{0}  ·  {1}", ChainRunner.get().triggerReason(), ChainRunner.get().progressLabel())
                    : JelloText.t("pathing.screen.chain.runningSubtitle", "Running  ·  {0}", ChainRunner.get().progressLabel()))
                    : JelloText.t("pathing.screen.chain.finishedSubtitle", "Finished. Add a step to run it again.");
            case ATTACH -> JelloText.t("pathing.screen.chain.attachSubtitle", "Steps you add here run when it ends.");
            case NEW -> draftTrigger.manual() ? JelloText.t("pathing.screen.chain.newSubtitle", "Steps run in order, like a sentence.") : JelloText.t("pathing.screen.chain.newSubtitleTrigger", "Runs on its own once you arm it.");
        };
        UxRender.text(UxRender.MEDIUM25, x + 28, y + 24, title, alpha(UxRender.TEXT, 0.85F * a));
        UxRender.text(UxRender.LIGHT14, x + 28, y + 26 + UxRender.height(UxRender.MEDIUM25) + 2, subtitle, alpha(UxRender.TEXT, 0.45F * a));
    }

    // ---- sentence ----

    private void drawSentence(float x, float y, float w, float h, float a) {
        UxRender.round(x, y, w, h, 12, alpha(UxRender.ACCENT, 0.07F * a));
        List<Slot> items = this.items();
        boolean showAdopted = this.mode == Mode.ATTACH && this.adoptedLabel != null;
        if (items.isEmpty() && !showAdopted) {
            this.drawSentenceEmpty(x, y, w, h, a);
            return;
        }
        float pad = 16;
        float cx = x + pad, cy = y + pad;
        float right = x + w - pad;
        UxRender.clip(x, y, w, h);
        if (showAdopted) {
            float cw = this.chipWidth(this.adoptedLabel, true);
            this.drawAdopted(cx, cy, cw, this.adoptedLabel, a);
            cx += cw + 10;
        }
        boolean first = !showAdopted;
        if (this.mode == Mode.NEW) {
            float ww = this.whenWidth(draftTrigger.label(), draftTrigger.kind().item() != null);
            this.drawWhen(cx, cy, ww, draftTrigger.label(), draftTrigger.kind().item(), draftTrigger.manual(), true, a);
            cx += ww + 10;
        } else if (this.mode == Mode.LIVE && ChainRunner.get().triggerReason() != null) {
            ChainTrigger.Kind kind = ChainRunner.get().triggerKind();
            String reason = ChainRunner.get().triggerReason();
            float ww = this.whenWidth(reason, kind != null && kind.item() != null);
            this.drawWhen(cx, cy, ww, reason, kind != null ? kind.item() : null, false, false, a);
            cx += ww + 10;
        }
        for (Slot slot : items) {
            String connector = first ? null : slot.step.when().connector();
            float connW = connector == null ? 0 : UxRender.width(UxRender.LIGHT18, connector) + 10;
            float cw = this.chipWidth(slot.phrase(), slot.adopted != null);
            if (cx + connW + cw > right && cx > x + pad) {
                cx = x + pad;
                cy += CHIP_H + 12;
            }
            Anim anim = this.anims.computeIfAbsent(slot, k -> new Anim(x + pad, y + pad));
            if (connector != null) {
                float ax = anim.connX.target(cx).get(), ay = anim.connY.target(cy).get();
                int color = slot.step.when() == ChainStep.When.FAILURE ? UxRender.RED : UxRender.TEXT;
                UxRender.text(UxRender.LIGHT18, ax, ay + (CHIP_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, connector,
                        alpha(color, (color == UxRender.TEXT ? 0.45F : 0.75F) * a * this.stateAlpha(slot)));
                cx += connW;
            }
            boolean lifted = this.dragging && this.pressed == slot;
            float tx = lifted ? this.mx() - this.grabDx : cx;
            float ty = lifted ? this.my() - this.grabDy : cy;
            if (lifted) {
                anim.x.snap(tx);
                anim.y.snap(ty);
            }
            float ax = anim.x.target(tx).get(), ay = anim.y.target(ty).get();
            if (!lifted) {
                this.drawChip(slot, ax, ay, cw, a);
            }
            this.chipHits.add(new ChipHit(slot, ax, ay, cw, CHIP_H));
            cx += cw + 10;
            first = false;
        }
        // the add chip
        boolean live = this.mode == Mode.LIVE;
        if (!live || ChainRunner.get().isRunning()) {
            String label = items.isEmpty() && !showAdopted ? JelloText.t("pathing.screen.chain.addAStep", "Add a step") : JelloText.t("pathing.screen.chain.add", "Add");
            float aw = UxRender.width(UxRender.LIGHT18, label) + 46;
            if (cx + aw > right && cx > x + pad) {
                cx = x + pad;
                cy += CHIP_H + 12;
            }
            final float startX = cx, startY = cy;
            Anim anim = this.anims.computeIfAbsent(null, k -> new Anim(startX, startY));
            float ax = anim.x.target(cx).get(), ay = anim.y.target(cy).get();
            float hv = this.hover("add", ax, ay, aw, CHIP_H);
            boolean active = this.selected == null;
            UxRender.round(ax, ay, aw, CHIP_H, CHIP_H / 2, alpha(UxRender.ACCENT, (0.1F + 0.06F * hv + (active ? 0.04F : 0)) * a));
            if (active) {
                UxRender.roundStroke(ax + 0.5F, ay + 0.5F, aw - 1, CHIP_H - 1, CHIP_H / 2, 1.5F, alpha(UxRender.ACCENT, 0.5F * a));
            }
            UxIcons.PLUS.draw(ax + 18, ay + CHIP_H / 2, 12, alpha(UxRender.ACCENT, a));
            UxRender.text(UxRender.LIGHT18, ax + 30, ay + (CHIP_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, label, alpha(UxRender.ACCENT, a));
            this.hit(ax, ay, aw, CHIP_H, () -> this.select(null));
            this.addChip = new float[]{ax, ay, aw, CHIP_H};
        } else {
            this.addChip = null;
        }
        UxRender.unclip();
        // the dragged chip, above everything
        if (this.dragging && this.pressed != null && this.anims.containsKey(this.pressed)) {
            Anim anim = this.anims.get(this.pressed);
            this.drawChip(this.pressed, anim.x.peek(), anim.y.peek(), this.chipWidth(this.pressed.phrase(), false), a);
        }
    }

    private void drawSentenceEmpty(float x, float y, float w, float h, float a) {
        float cy = y + h / 2.0F;
        UxRender.circle(x + 70, cy, 30, alpha(UxRender.ACCENT, 0.12F * a));
        UxIcons.GO.draw(x + 70, cy, 24, alpha(UxRender.ACCENT, 0.9F * a));
        UxRender.text(UxRender.LIGHT20, x + 118, cy - 26, JelloText.t("pathing.screen.chain.empty.title", "Start with a Baritone job"), alpha(UxRender.TEXT, 0.8F * a));
        UxRender.text(UxRender.LIGHT14, x + 118, cy - 2, JelloText.t("pathing.screen.chain.empty.line1", "Go somewhere, mine or build, then add what"), alpha(UxRender.TEXT, 0.5F * a));
        UxRender.text(UxRender.LIGHT14, x + 118, cy + 15, JelloText.t("pathing.screen.chain.empty.line2", "happens after it: deposit, disconnect, wait..."), alpha(UxRender.TEXT, 0.5F * a));
        this.addChip = new float[]{x + 40, y + 20, 60, h - 40};
    }

    private float whenWidth(String label, boolean item) {
        return UxRender.width(UxRender.LIGHT12, whenWord()) + 10 + UxRender.width(UxRender.LIGHT18, label) + (item ? 22 : 0) + 34;
    }

    /**
     * The sentence's first chip: a "WHEN" badge and what starts the routine. Manually reads muted (it is the default);
     * a live triggered chain shows what fired it, not clickable.
     */
    private void drawWhen(float x, float y, float w, String label, @Nullable ItemStack item, boolean muted, boolean interactive, float a) {
        float hv = interactive ? this.hover("when", x, y, w, CHIP_H) : 0;
        boolean sel = interactive && this.whenSelected;
        float sa = interactive ? a : 0.6F * a;
        UxRender.shadow(x, y, w, CHIP_H, CHIP_H / 2, 8, 2, (0.06F + 0.05F * hv) * sa);
        UxRender.round(x, y, w, CHIP_H, CHIP_H / 2, alpha(UxRender.WHITE, sa));
        if (sel) {
            UxRender.roundStroke(x + 0.5F, y + 0.5F, w - 1, CHIP_H - 1, CHIP_H / 2, 2, alpha(UxRender.ACCENT, sa));
        }
        float bw = UxRender.width(UxRender.LIGHT12, whenWord()) + 10;
        UxRender.round(x + 10, y + 9, bw, 16, 8, alpha(UxRender.ACCENT, 0.12F * sa));
        UxRender.text(UxRender.LIGHT12, x + 15, y + 9 + (16 - UxRender.height(UxRender.LIGHT12)) / 2.0F, whenWord(), alpha(UxRender.ACCENT, sa));
        float tx = x + 10 + bw + 8;
        if (item != null && sa > 0.5F) {
            UxRender.item(item, tx, y + CHIP_H / 2 - 8, 16);
            tx += 22;
        }
        UxRender.text(UxRender.LIGHT18, tx, y + (CHIP_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, label,
                alpha(UxRender.TEXT, (muted ? 0.45F + 0.2F * hv : 0.8F) * sa));
        if (interactive) {
            this.hit(x, y, w, CHIP_H, this::selectWhen);
            this.whenChip = new float[]{x, y, w, CHIP_H};
        }
    }

    private float chipWidth(String phrase, boolean adopted) {
        return Math.min(330, UxRender.width(UxRender.LIGHT18, phrase) + 48 + (adopted ? UxRender.width(UxRender.LIGHT12, nowWord()) + 14 : 0));
    }

    private float stateAlpha(Slot slot) {
        return slot.state == State.SKIPPED ? 0.4F : slot.state == State.DONE ? 0.6F : 1.0F;
    }

    private void drawAdopted(float x, float y, float w, String label, float a) {
        UxRender.round(x, y, w, CHIP_H, CHIP_H / 2, alpha(UxRender.ACCENT, a));
        float pulse = 0.5F + 0.5F * (float) Math.sin(SigmaClock.millis() / 320.0);
        UxRender.circle(x + 18, y + CHIP_H / 2, 4 + pulse, alpha(UxRender.WHITE, a));
        float nw = UxRender.width(UxRender.LIGHT12, nowWord()) + 10;
        UxRender.round(x + 30, y + 9, nw, 16, 8, alpha(UxRender.WHITE, 0.25F * a));
        UxRender.text(UxRender.LIGHT12, x + 35, y + 9 + (16 - UxRender.height(UxRender.LIGHT12)) / 2.0F, nowWord(), alpha(UxRender.WHITE, a));
        UxRender.textFit(UxRender.LIGHT18, x + 34 + nw, y + (CHIP_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, label, (int) (w - 48 - nw), alpha(UxRender.WHITE, a));
    }

    private void drawChip(Slot slot, float x, float y, float w, float a) {
        Anim anim = this.anims.get(slot);
        float appear = anim == null ? 1 : Math.max(0, Math.min(1.2F, anim.appear.get()));
        boolean lifted = this.dragging && this.pressed == slot;
        boolean sel = this.selected == slot;
        float hv = this.hover("chip:" + System.identityHashCode(slot), x, y, w, CHIP_H);
        float sa = this.stateAlpha(slot) * a;
        GL11.glPushMatrix();
        float sc = (lifted ? 1.05F : 1.0F) * (0.85F + 0.15F * appear);
        GL11.glTranslatef(x + w / 2, y + CHIP_H / 2, 0);
        GL11.glScalef(sc, sc, 1);
        GL11.glTranslatef(-x - w / 2, -y - CHIP_H / 2, 0);
        boolean running = slot.state == State.RUNNING;
        if (slot.adopted != null || running) {
            if (running) {
                float glow = 0.5F + 0.5F * (float) Math.sin(SigmaClock.millis() / 320.0);
                UxRender.shadow(x, y, w, CHIP_H, CHIP_H / 2, 10 + 4 * glow, 0, (0.15F + 0.1F * glow) * a);
            }
            UxRender.round(x, y, w, CHIP_H, CHIP_H / 2, alpha(UxRender.ACCENT, a));
        } else {
            UxRender.shadow(x, y, w, CHIP_H, CHIP_H / 2, lifted ? 16 : 8, lifted ? 5 : 2, (lifted ? 0.18F : 0.06F + 0.05F * hv) * sa);
            UxRender.round(x, y, w, CHIP_H, CHIP_H / 2, alpha(UxRender.WHITE, sa));
            if (sel) {
                UxRender.roundStroke(x + 0.5F, y + 0.5F, w - 1, CHIP_H - 1, CHIP_H / 2, 2, alpha(UxRender.ACCENT, sa));
            } else if (!slot.step.complete() && slot.state == State.PENDING) {
                UxRender.roundStroke(x + 0.5F, y + 0.5F, w - 1, CHIP_H - 1, CHIP_H / 2, 1.5F, alpha(UxRender.ORANGE, 0.8F * sa));
            }
        }
        boolean onAccent = slot.adopted != null || running;
        int fg = onAccent ? UxRender.WHITE : UxRender.TEXT;
        float iconX = x + 20, iconY = y + CHIP_H / 2;
        switch (slot.state) {
            case DONE -> {
                UxRender.circle(iconX, iconY, 9, alpha(UxRender.GREEN, sa));
                UxIcons.CHECK.draw(iconX, iconY, 10, alpha(UxRender.WHITE, sa));
            }
            case FAILED -> {
                UxRender.circle(iconX, iconY, 9, alpha(UxRender.RED, sa));
                UxIcons.CROSS.draw(iconX, iconY, 9, alpha(UxRender.WHITE, sa));
            }
            default -> this.drawKindIcon(slot.step.kind(), iconX, iconY, onAccent ? UxRender.WHITE : UxRender.ACCENT, sa);
        }
        UxRender.textFit(UxRender.LIGHT18, x + 36, y + (CHIP_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, slot.phrase(), (int) (w - 48),
                alpha(fg, (onAccent ? 1.0F : 0.8F) * sa));
        if (slot.state == State.SKIPPED) {
            UxRender.rect(x + 34, y + CHIP_H / 2, w - 48, 1, alpha(UxRender.TEXT, 0.4F * a));
        }
        GL11.glPopMatrix();
    }

    private void drawKindIcon(ChainStep.Kind kind, float cx, float cy, int color, float a) {
        ItemStack item = kind.item();
        if (item != null && a > 0.5F) {
            UxRender.item(item, cx - 8, cy - 8, 16);
        } else {
            kind.icon().draw(cx, cy, 14, alpha(color, a));
        }
    }

    // ---- add tiles ----

    private void drawAddTiles(float x, float y, float w, float h, float a) {
        boolean baritone = PathingService.get().isAvailable();
        boolean finished = this.mode == Mode.LIVE && !ChainRunner.get().isRunning();
        String head = this.items().isEmpty() && this.mode != Mode.ATTACH ? JelloText.t("pathing.screen.chain.startWith", "Start with") : finished ? JelloText.t("pathing.screen.chain.runAgainMore", "Run it again with one more step") : JelloText.t("pathing.screen.chain.thenHead", "Then");
        UxRender.text(UxRender.LIGHT14, x, y - 2, head, alpha(UxRender.TEXT, 0.45F * a));
        ChainStep.Kind[] kinds = ChainStep.Kind.values();
        float gap = 10;
        float tw = (w - 5 * gap) / 6.0F, th = 62;
        int col = 0;
        float ty = y + 18;
        boolean clientRow = false;
        for (ChainStep.Kind kind : kinds) {
            if (!kind.baritone && !clientRow) {
                clientRow = true;
                col = 0;
                ty += th + 22;
                UxRender.text(UxRender.LIGHT14, x, ty - 18, JelloText.t("pathing.screen.chain.onClient", "On the client"), alpha(UxRender.TEXT, 0.45F * a));
            }
            float tx = x + col * (tw + gap);
            boolean enabled = baritone || !kind.needsBaritone();
            float hv = enabled ? this.hover("tile:" + kind, tx, ty, tw, th) : 0;
            float lift = hv * 2;
            UxRender.shadow(tx, ty - lift, tw, th, 10, 8 + 4 * hv, 2 + lift, (0.05F + 0.07F * hv) * a * (enabled ? 1 : 0.5F));
            UxRender.round(tx, ty - lift, tw, th, 10, alpha(UxRender.mix(UxRender.WHITE, UxRender.ACCENT, 0.05F * hv), a));
            UxRender.roundStroke(tx + 0.5F, ty - lift + 0.5F, tw - 1, th - 1, 10, 1, alpha(UxRender.TEXT, 0.07F * a));
            float ia = enabled ? a : 0.35F * a;
            this.drawKindIcon(kind, tx + tw / 2, ty - lift + 22, UxRender.ACCENT, ia);
            boolean showWhy = !enabled && this.over(tx, ty, tw, th);
            String label = showWhy ? JelloText.t("pathing.screen.chain.needsBaritone", "Needs Baritone") : kind.tileText();
            UxRender.textCentered(UxRender.LIGHT14, tx + tw / 2, ty - lift + 38, label, alpha(UxRender.TEXT, (enabled ? 0.7F : 0.4F) * a));
            if (enabled) {
                this.hit(tx, ty, tw, th, () -> this.add(kind));
            }
            col++;
        }
    }

    // ---- editor ----

    private void drawEditor(Slot slot, float x, float y, float w, float h, float a) {
        List<Slot> items = this.items();
        int index = items.indexOf(slot);
        ChainStep step = slot.step;
        boolean editable = slot.editable();
        this.drawKindIcon(step.kind(), x + 8, y + 7, UxRender.ACCENT, a);
        String head = JelloText.t("pathing.screen.chain.headStep", "Step {0}  ·  {1}", index + 1 + (this.mode == Mode.ATTACH ? 1 : 0), step.kind().tileText())
                + (editable ? "" : slot.state == State.RUNNING ? "  ·  " + JelloText.t("pathing.screen.chain.stepRunning", "running") : slot.note != null ? "  ·  " + slot.note : "");
        UxRender.textFit(UxRender.LIGHT14, x + 22, y, head, (int) (w - 160), alpha(UxRender.TEXT, 0.5F * a));
        float doneW = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.done", "Done")) + 24;
        float bx = x + w - doneW;
        float hd = this.hover("done", bx, y - 6, doneW, 26);
        UxRender.round(bx, y - 6, doneW, 26, 13, alpha(UxRender.ACCENT, (0.1F + 0.08F * hd) * a));
        UxRender.textCentered(UxRender.LIGHT14, bx + doneW / 2, y - 6 + (26 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.done", "Done"), alpha(UxRender.ACCENT, a));
        this.hit(bx, y - 6, doneW, 26, () -> this.select(null));
        if (editable) {
            float rw = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.remove", "Remove")) + 16;
            float rx = bx - rw - 6;
            float hr = this.hover("remove", rx, y - 6, rw, 26);
            UxRender.textCentered(UxRender.LIGHT14, rx + rw / 2, y - 6 + (26 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.remove", "Remove"),
                    alpha(UxRender.RED, (0.6F + 0.4F * hr) * a));
            this.hit(rx, y - 6, rw, 26, () -> this.remove(slot));
        }
        float top = y + 28;
        boolean hasPrevious = index > 0 || this.mode == Mode.ATTACH;
        if (hasPrevious) {
            ChainStep.Kind before = index > 0 ? items.get(index - 1).step.kind() : null;
            boolean arrive = before == null ? !W2Services.isJob(PathingService.get().status()) : before.isGoto();
            UxRender.text(UxRender.LIGHT14, x, top + (30 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.runs", "Runs"), alpha(UxRender.TEXT, 0.5F * a));
            String[] labels = {arrive ? JelloText.t("pathing.screen.chain.whenArrive", "When you arrive") : JelloText.t("pathing.screen.chain.whenDone", "When it's done"), JelloText.t("pathing.screen.chain.whenFails", "If it fails"), JelloText.t("pathing.screen.chain.whenEither", "Either way")};
            this.segmented("when", x + 44, top, labels, step.when().ordinal(), a, editable,
                    picked -> this.edit(s -> s.withWhen(ChainStep.When.values()[picked])));
            top += 44;
        }
        float bodyH = y + h - top;
        if (!editable) {
            UxRender.textFit(UxRender.LIGHT18, x, top + 4, step.phrase(), (int) w, alpha(UxRender.TEXT, 0.6F * a));
            return;
        }
        switch (step.kind()) {
            case GOTO_WAYPOINT -> this.waypointList(x, top, w, bodyH, step, a);
            case GOTO_COORDS -> {
                this.coordsField.draw("coords", x, top, w - 150, a);
                this.textButton("here", x + w - 140, top, 140, JelloText.t("pathing.screen.chain.usePosition", "Use my position"), a, () -> {
                    String here = W2Services.formatCoords(W2Services.playerPos(), true).replace(",", "");
                    this.coordsField.set(here);
                    this.edit(s -> s.withTarget(here, ""));
                });
                int[] coords = W2Services.parseCoords(step.target());
                String note = step.target().isEmpty() ? JelloText.t("pathing.screen.chain.coordsHint", "Use ~ for where you stand, like ~ ~ ~200")
                        : coords == null ? JelloText.t("pathing.screen.chain.coordsNot", "Those are not coordinates yet")
                        : JelloText.t("pathing.screen.chain.goesTo", "Goes to {0} in the {1}", coords[1] == Integer.MIN_VALUE ? JelloText.t("pathing.screen.chain.anyHeight", "{0}, {1} (any height)", coords[0], coords[2]) : coords[0] + ", " + coords[1] + ", " + coords[2], W2Services.dimensionName(W2Services.playerDimension()));
                UxRender.text(UxRender.LIGHT14, x + 2, top + 42, note, alpha(coords == null && !step.target().isEmpty() ? UxRender.RED : UxRender.TEXT, 0.5F * a));
            }
            case GO_BACK -> {
                this.segmented("goback", x, top, new String[]{JelloText.t("pathing.screen.chain.goBack.start", "Where the chain started"), JelloText.t("pathing.screen.chain.goBack.death", "Your last death")}, step.amount(), a, true,
                        picked -> this.edit(s -> s.withAmount(picked)));
                Waypoint death = AutoWaypoints.latestDeath();
                String note = step.amount() == 0 ? JelloText.t("pathing.screen.chain.goBack.startNote", "Where you stand when the chain starts.")
                        : death == null ? JelloText.t("pathing.screen.chain.goBack.noDeath", "No death recorded yet. The step fails if there is none.")
                        : JelloText.t("pathing.screen.chain.goBack.lastDeath", "Last death at {0} in the {1}", W2Services.formatCoords(death.pos(), death.yKnown()), W2Services.dimensionName(death.dim()));
                UxRender.text(UxRender.LIGHT14, x + 2, top + 44, note, alpha(UxRender.TEXT, 0.5F * a));
            }
            case MINE -> this.mineEditor(x, top, w, step, a);
            case FOLLOW -> this.followEditor(x, top, w, bodyH, step, a);
            case BUILD -> this.buildList(x, top, w, bodyH, step, a);
            case DEPOSIT -> this.infoCard(x, top, w, UxIcons.HUD, JelloText.t("pathing.screen.chain.deposit.title", "Fills the nearest chest"),
                    JelloText.t("pathing.screen.chain.deposit.body", "Opens the nearest chest, barrel or shulker box within {0} blocks and shift-clicks everything above your"
                            + " hotbar into it. Tools, weapons, armour, food and totems stay with you. Fails if nothing is in reach.", ChainRunner.DEPOSIT_RANGE), a);
            case DISCONNECT -> {
                boolean countdown = step.amount() == 0;
                this.infoCard(x, top, w, UxIcons.POWER, JelloText.t("pathing.screen.chain.disconnect.title", "Leaves the server"), countdown
                        ? JelloText.t("pathing.screen.chain.disconnect.countdown", "A {0} second countdown comes first. Move or press Cancel to stay.", ChainStep.COUNTDOWN_SECONDS)
                        : JelloText.t("pathing.screen.chain.disconnect.now", "Leaves at once, with no countdown to cancel."), a);
                float sy = top + 62;
                this.toggle("countdown", x + 56, sy, countdown, a, () -> this.edit(s -> s.withAmount(countdown ? 1 : 0)));
                UxRender.text(UxRender.LIGHT14, x + 56 + 42, sy + (18 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.countdown", "Countdown"), alpha(UxRender.TEXT, 0.7F * a));
                if (countdown && this.mode == Mode.NEW && draftTrigger.kind() == ChainTrigger.Kind.HEALTH_BELOW) {
                    UxRender.textFit(UxRender.LIGHT14, x + 56 + 42 + UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.countdown", "Countdown")) + 18, sy + (18 - UxRender.height(UxRender.LIGHT14)) / 2.0F,
                            JelloText.t("pathing.screen.chain.countdown.lowHealth", "With low health, every second counts: you may want it off."), (int) (w - 260), alpha(UxRender.ORANGE, 0.9F * a));
                }
            }
            case TOGGLE -> this.moduleEditor(x, top, w, bodyH, step, a);
            case COMMAND -> {
                this.commandField.draw("command", x, top, w, a);
                UxRender.text(UxRender.LIGHT14, x + 2, top + 42, JelloText.t("pathing.screen.chain.command.note", "A Jello command. A {0} second countdown comes first, so you can cancel it.", ChainStep.COUNTDOWN_SECONDS), alpha(UxRender.TEXT, 0.5F * a));
            }
            case WAIT -> this.amountChips("wait", x, top, ChainStep.WAIT_SECONDS, step.amount(), ChainStep::duration, a,
                    value -> this.edit(s -> s.withAmount(value)));
            case NOTIFY -> {
                this.notifyField.draw("notify", x, top, w, a);
                UxRender.text(UxRender.LIGHT14, x + 2, top + 42, JelloText.t("pathing.screen.chain.notify.note", "Shows a notification and plays a sound, even when you are tabbed out of the menu."),
                        alpha(UxRender.TEXT, 0.5F * a));
            }
        }
    }

    private void infoCard(float x, float y, float w, UxIcons icon, String title, String body, float a) {
        UxRender.circle(x + 22, y + 22, 22, alpha(UxRender.ACCENT, 0.1F * a));
        icon.draw(x + 22, y + 22, 18, alpha(UxRender.ACCENT, a));
        UxRender.text(UxRender.LIGHT18, x + 56, y + 6, title, alpha(UxRender.TEXT, 0.8F * a));
        float ly = y + 28;
        List<String> lines = EmptyState.wrap(body, (int) (w - 60));
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            UxRender.textFit(UxRender.LIGHT14, x + 56, ly, lines.get(i), (int) (w - 60), alpha(UxRender.TEXT, 0.5F * a));
            ly += UxRender.height(UxRender.LIGHT14) + 2;
        }
    }

    // ---- the When menu ----

    /** What starts the routine: five tiles, the chosen one's setting, and how arming works. */
    private void drawWhenEditor(float x, float y, float w, float h, float a) {
        ChainTrigger trigger = draftTrigger;
        UxIcons.REPEAT.draw(x + 8, y + 7, 13, alpha(UxRender.ACCENT, a));
        UxRender.text(UxRender.LIGHT14, x + 22, y, JelloText.t("pathing.screen.chain.starts", "Starts  ·  {0}", trigger.manual() ? JelloText.t("pathing.screen.chain.whenYouRun", "when you run it") : trigger.label().toLowerCase(Locale.ROOT)),
                alpha(UxRender.TEXT, 0.5F * a));
        float doneW = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.done", "Done")) + 24;
        float bx = x + w - doneW;
        float hd = this.hover("whendone", bx, y - 6, doneW, 26);
        UxRender.round(bx, y - 6, doneW, 26, 13, alpha(UxRender.ACCENT, (0.1F + 0.08F * hd) * a));
        UxRender.textCentered(UxRender.LIGHT14, bx + doneW / 2, y - 6 + (26 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.done", "Done"), alpha(UxRender.ACCENT, a));
        this.hit(bx, y - 6, doneW, 26, () -> this.whenSelected = false);
        // the five choices
        ChainTrigger.Kind[] kinds = ChainTrigger.Kind.values();
        float gap = 10, top = y + 26;
        float tw = (w - (kinds.length - 1) * gap) / kinds.length, th = 58;
        for (int i = 0; i < kinds.length; i++) {
            ChainTrigger.Kind kind = kinds[i];
            float tx = x + i * (tw + gap);
            boolean on = trigger.kind() == kind;
            float hv = this.hover("trig:" + kind, tx, top, tw, th);
            float lift = on ? 0 : hv * 2;
            UxRender.shadow(tx, top - lift, tw, th, 10, 8 + 4 * hv, 2 + lift, (0.05F + 0.07F * hv) * a);
            UxRender.round(tx, top - lift, tw, th, 10, alpha(on ? UxRender.mix(UxRender.WHITE, UxRender.ACCENT, 0.1F) : UxRender.mix(UxRender.WHITE, UxRender.ACCENT, 0.05F * hv), a));
            if (on) {
                UxRender.roundStroke(tx + 0.5F, top + 0.5F, tw - 1, th - 1, 10, 2, alpha(UxRender.ACCENT, a));
            } else {
                UxRender.roundStroke(tx + 0.5F, top - lift + 0.5F, tw - 1, th - 1, 10, 1, alpha(UxRender.TEXT, 0.07F * a));
            }
            ItemStack item = kind.item();
            if (item != null) {
                UxRender.item(item, tx + tw / 2 - 8, top - lift + 12, 16);
            } else {
                UxIcons.PLAY.draw(tx + tw / 2, top - lift + 20, 13, alpha(UxRender.ACCENT, a));
            }
            UxRender.textCentered(UxRender.LIGHT14, tx + tw / 2, top - lift + 35, kind.tileText(), alpha(on ? UxRender.ACCENT : UxRender.TEXT, (on ? 1.0F : 0.7F) * a));
            this.hit(tx, top, tw, th, () -> {
                if (draftTrigger.kind() != kind) {
                    draftTrigger = ChainTrigger.create(kind);
                    UxRender.sound("click");
                }
            });
        }
        // the chosen one's setting
        float py = top + th + 14;
        float labelY = py + (28 - UxRender.height(UxRender.LIGHT14)) / 2.0F;
        switch (trigger.kind()) {
            case MANUAL -> UxRender.text(UxRender.LIGHT14, x, labelY, JelloText.t("pathing.screen.chain.trigger.manualNote", "Runs when you press Run, from the Spotlight, or with .routine run."), alpha(UxRender.TEXT, 0.5F * a));
            case INVENTORY_FULL -> UxRender.text(UxRender.LIGHT14, x, labelY, JelloText.t("pathing.screen.chain.trigger.fullNote", "When all 27 slots above your hotbar are taken. It fires again once there is room."),
                    alpha(UxRender.TEXT, 0.5F * a));
            case HEALTH_BELOW -> {
                UxRender.text(UxRender.LIGHT14, x, labelY, JelloText.t("pathing.screen.chain.below", "Below"), alpha(UxRender.TEXT, 0.5F * a));
                float sx = x + UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.below", "Below")) + 12;
                float sw = this.stepper("health", sx, py, trigger.amount(), ChainTrigger.MIN_HEALTH, ChainTrigger.MAX_HEALTH, a,
                        value -> draftTrigger = draftTrigger.withAmount(value));
                UxRender.text(UxRender.LIGHT14, sx + sw + 12, labelY, JelloText.t("pathing.screen.chain.healthNote", "{0}. It stops another chain to run.", ChainTrigger.hearts(trigger.amount())),
                        alpha(UxRender.TEXT, 0.5F * a));
            }
            case PLAYER_NEARBY -> {
                UxRender.text(UxRender.LIGHT14, x, labelY, JelloText.t("pathing.screen.chain.within", "Within"), alpha(UxRender.TEXT, 0.5F * a));
                float cx = x + UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.within", "Within")) + 12;
                this.amountChips("range", cx, py, ChainTrigger.PLAYER_RANGES, trigger.amount(), String::valueOf, a,
                        value -> draftTrigger = draftTrigger.withAmount(value));
                float chipsW = this.chipsWidth(ChainTrigger.PLAYER_RANGES, String::valueOf);
                UxRender.text(UxRender.LIGHT14, cx + chipsW + 4, labelY, JelloText.t("pathing.screen.chain.blocksFriends", "blocks. Friends don't count."), alpha(UxRender.TEXT, 0.5F * a));
            }
            case EVERY -> {
                UxRender.text(UxRender.LIGHT14, x, labelY, JelloText.t("pathing.screen.chain.every", "Every"), alpha(UxRender.TEXT, 0.5F * a));
                this.amountChips("every", x + UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.every", "Every")) + 12, py, ChainTrigger.EVERY_MINUTES, trigger.amount(),
                        m -> JelloText.t("pathing.screen.chain.duration.min", "{0} min", m), a, value -> draftTrigger = draftTrigger.withAmount(value));
            }
        }
        // how arming works
        if (!trigger.manual()) {
            Routines.Routine saved = draftName != null ? Routines.find(draftName) : null;
            String note = saved == null ? JelloText.t("pathing.screen.chain.arm.saveFirst", "Save it as a routine, then switch it on in Routines to arm it.")
                    : !saved.trigger().equals(trigger) ? JelloText.t("pathing.screen.chain.arm.saveKeep", "Save the routine to keep this, then switch it on in Routines.")
                    : saved.armed() ? JelloText.t("pathing.screen.chain.arm.armed", "Armed: it runs on its own. Only one chain runs at a time.")
                    : JelloText.t("pathing.screen.chain.arm.switchOn", "Switch it on in Routines to arm it.");
            boolean armed = saved != null && saved.trigger().equals(trigger) && saved.armed();
            if (armed) {
                UxRender.circle(x + 4, y + h - 9, 3.5F, alpha(UxRender.GREEN, a));
            }
            UxRender.text(UxRender.LIGHT14, x + (armed ? 14 : 0), y + h - 9 - UxRender.height(UxRender.LIGHT14) / 2.0F, note, alpha(UxRender.TEXT, 0.45F * a));
        }
    }

    /** A minus / value / plus stepper; returns its width. */
    private float stepper(String id, float x, float y, int value, int min, int max, float a, java.util.function.IntConsumer pick) {
        float bw = 28, vw = 36;
        float hm = value > min ? this.hover("step-:" + id, x, y, bw, bw) : 0;
        UxRender.circle(x + bw / 2, y + bw / 2, bw / 2, alpha(UxRender.TEXT, (0.05F + 0.05F * hm) * a));
        UxIcons.MINUS.draw(x + bw / 2, y + bw / 2, 11, alpha(UxRender.TEXT, (value > min ? 0.7F : 0.25F) * a));
        UxRender.textCentered(UxRender.LIGHT18, x + bw + vw / 2, y + (bw - UxRender.height(UxRender.LIGHT18)) / 2.0F, String.valueOf(value), alpha(UxRender.TEXT, 0.85F * a));
        float px = x + bw + vw;
        float hp = value < max ? this.hover("step+:" + id, px, y, bw, bw) : 0;
        UxRender.circle(px + bw / 2, y + bw / 2, bw / 2, alpha(UxRender.TEXT, (0.05F + 0.05F * hp) * a));
        UxIcons.PLUS.draw(px + bw / 2, y + bw / 2, 11, alpha(UxRender.TEXT, (value < max ? 0.7F : 0.25F) * a));
        if (value > min) {
            this.hit(x, y, bw, bw, () -> pick.accept(value - 1));
        }
        if (value < max) {
            this.hit(px, y, bw, bw, () -> pick.accept(value + 1));
        }
        return 2 * bw + vw;
    }

    /** A small on/off switch, the arm switch's look. */
    private void toggle(String id, float x, float y, boolean on, float a, Runnable flip) {
        float t = this.spring("switch:" + id, on ? 1 : 0, Spring.FAST_OMEGA);
        float hv = this.hover("switch:" + id, x - 4, y - 4, 38, 26);
        UxRender.round(x, y, 30, 18, 9, alpha(UxRender.mix(UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.18F + 0.06F * hv), UxRender.ACCENT, t), a));
        UxRender.shadow(x + 2 + 12 * t, y + 2, 14, 14, 7, 4, 1, 0.12F * a);
        UxRender.circle(x + 9 + 12 * t, y + 9, 7, alpha(UxRender.WHITE, a));
        this.hit(x - 4, y - 4, 38, 26, flip);
    }

    private void waypointList(float x, float y, float w, float h, ChainStep step, float a) {
        List<Waypoint> waypoints = W2Services.inWorld() ? W2Services.waypoints().all() : List.of();
        if (waypoints.isEmpty()) {
            this.infoCard(x, y, w, UxIcons.WAYPOINT, JelloText.t("pathing.screen.chain.noWaypoints", "No waypoints yet"), JelloText.t("pathing.screen.chain.noWaypointsBody", "Save a spot to go back to it from a chain."), a);
            this.textButton("addwp", x + 56, y + 52, UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.addCurrent", "Add current position")) + 28, JelloText.t("pathing.screen.chain.addCurrent", "Add current position"), a, () -> {
                PaletteIndex.addWaypointHere();
                List<Waypoint> now = W2Services.waypoints().all();
                if (!now.isEmpty()) {
                    Waypoint added = now.getLast();
                    this.edit(s -> s.withTarget(added.id().toString(), added.name()));
                }
            });
            return;
        }
        List<Row> rows = new ArrayList<>();
        for (Waypoint waypoint : waypoints) {
            String detail = W2Services.formatCoords(waypoint.pos(), waypoint.yKnown())
                    + (waypoint.dim().equals(W2Services.playerDimension()) ? "" : "  ·  " + W2Services.dimensionName(waypoint.dim()));
            rows.add(new Row(waypoint.name(), detail, waypoint.color(), waypoint.id().toString().equals(step.target()),
                    () -> this.edit(s -> s.withTarget(waypoint.id().toString(), waypoint.name()))));
        }
        this.rows("waypoints", x, y, w, h, rows, a);
    }

    private void buildList(float x, float y, float w, float h, ChainStep step, float a) {
        List<SchematicManager.SchematicFile> files = SchematicManager.get().files();
        if (files.isEmpty()) {
            this.infoCard(x, y, w, UxIcons.LIST, JelloText.t("pathing.screen.chain.noSchematics", "No schematics yet"), JelloText.t("pathing.screen.chain.noSchematicsBody", "Put .schem or .litematic files in sigma5/schematics, then place one from the Schematics screen."), a);
            return;
        }
        String active = SchematicManager.get().active() != null ? SchematicManager.get().active().file() : null;
        List<Row> rows = new ArrayList<>();
        for (SchematicManager.SchematicFile file : files) {
            String detail = file.relative().equals(active) ? JelloText.t("pathing.screen.chain.placedHere", "placed here") : file.folder().isEmpty() ? JelloText.t("pathing.screen.chain.buildsHere", "builds where you stand") : file.folder();
            rows.add(new Row(file.displayName(), detail, 0, file.relative().equals(step.target()),
                    () -> this.edit(s -> s.withTarget(file.relative(), file.displayName()))));
        }
        this.rows("schematics", x, y, w, h, rows, a);
    }

    private void moduleEditor(float x, float y, float w, float h, ChainStep step, float a) {
        float segW = this.segmented("toggle", x + w - 190, y, new String[]{JelloText.t("pathing.screen.chain.turnOn", "Turn on"), JelloText.t("pathing.screen.chain.turnOff", "Turn off")}, step.amount() == 1 ? 0 : 1, a, true,
                picked -> this.edit(s -> s.withAmount(picked == 0 ? 1 : 0)));
        this.moduleField.draw("modules", x, y, w - segW - 12, a);
        String query = this.moduleField.get().replace(" ", "").toLowerCase(Locale.ROOT);
        List<Row> rows = new ArrayList<>();
        if (Client.getInstance().moduleManager != null) {
            for (Module module : Client.getInstance().moduleManager.getModules()) {
                String name = module.getName();
                if (!query.isEmpty() && !name.replace(" ", "").toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }
                rows.add(new Row(name, module.isEnabled() ? JelloText.t("pathing.screen.chain.onNow", "on now") : JelloText.t("pathing.screen.chain.offNow", "off now"), 0, name.equalsIgnoreCase(step.target()),
                        () -> this.edit(s -> s.withTarget(name, ""))));
            }
        }
        this.rows("list", x, y + 40, w, h - 40, rows, a);
    }

    private void mineEditor(float x, float y, float w, ChainStep step, float a) {
        ChainStep.MinePreset[] presets = ChainStep.MinePreset.values();
        float cell = 38, gap = 6;
        for (int i = 0; i < presets.length; i++) {
            ChainStep.MinePreset preset = presets[i];
            float cx = x + (i % 6) * (cell + gap), cy = y + (i / 6) * (cell + gap);
            boolean sel = preset.name().equals(step.target());
            float hv = this.hover("ore:" + preset, cx, cy, cell, cell);
            UxRender.round(cx, cy, cell, cell, 9, alpha(sel ? UxRender.mix(UxRender.WHITE, UxRender.ACCENT, 0.12F) : UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.03F + 0.03F * hv), a));
            if (sel) {
                UxRender.roundStroke(cx + 0.5F, cy + 0.5F, cell - 1, cell - 1, 9, 2, alpha(UxRender.ACCENT, a));
            }
            UxRender.item(preset.icon(), cx + cell / 2 - 9, cy + cell / 2 - 9, 18);
            this.hit(cx, cy, cell, cell, () -> this.edit(s -> s.withTarget(preset.name(), "")));
        }
        ChainStep.MinePreset preset = ChainStep.MinePreset.byId(step.target());
        float gridW = 6 * cell + 5 * gap;
        UxRender.text(UxRender.LIGHT14, x, y + 2 * cell + gap + 8, preset != null ? JelloText.t("pathing.screen.chain.deepslate", "{0}, deepslate too", capital(preset.text())) : "", alpha(UxRender.TEXT, 0.5F * a));
        float rx = x + gridW + 28;
        UxRender.text(UxRender.LIGHT14, rx, y, JelloText.t("pathing.screen.chain.howMany", "How many"), alpha(UxRender.TEXT, 0.5F * a));
        this.amountChips("mine", rx, y + 20, ChainStep.MINE_AMOUNTS, step.amount(), String::valueOf, a, value -> this.edit(s -> s.withAmount(value)), 3);
    }

    private void followEditor(float x, float y, float w, float h, ChainStep step, float a) {
        float listW = w - 200;
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(JelloText.t("pathing.screen.chain.nearestPlayer", "Nearest player"), JelloText.t("pathing.screen.chain.nearestPlayerBody", "whoever is closest when it starts"), 0, step.target().isEmpty(), () -> this.edit(s -> s.withTarget("", ""))));
        for (String player : ChainRunner.players()) {
            rows.add(new Row(player, JelloText.t("pathing.screen.chain.inThisWorld", "in this world"), 0, player.equalsIgnoreCase(step.target()), () -> this.edit(s -> s.withTarget(player, ""))));
        }
        this.rows("players", x, y, listW, h, rows, a);
        UxRender.text(UxRender.LIGHT14, x + listW + 24, y, JelloText.t("pathing.screen.chain.for", "For"), alpha(UxRender.TEXT, 0.5F * a));
        this.amountChips("follow", x + listW + 24, y + 20, ChainStep.FOLLOW_MINUTES, step.amount(), m -> JelloText.t("pathing.screen.chain.duration.min", "{0} min", m), a,
                value -> this.edit(s -> s.withAmount(value)), 2);
    }

    // ---- widgets ----

    private record Row(String label, String detail, int color, boolean selected, Runnable pick) {
    }

    /** A scrolling list of rows; the selected one is tinted and checked. */
    private void rows(String id, float x, float y, float w, float h, List<Row> rows, float a) {
        float viewH = Math.max(ROW_H, Math.min(h, rows.size() * ROW_H));
        Spring scroll = this.scrolls.computeIfAbsent(id, k -> new Spring(0, Spring.SOFT_OMEGA));
        float off = scroll.get();
        this.listRect = new float[]{x, y, w, viewH};
        this.listId = id;
        this.listRows = rows.size();
        UxRender.clip(x, y, w, viewH);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            float ry = y + i * ROW_H - off;
            if (ry + ROW_H < y || ry > y + viewH) {
                continue;
            }
            float hv = this.hover("row:" + id + i, x, Math.max(y, ry), w, ROW_H);
            if (row.selected()) {
                UxRender.round(x, ry + 1, w, ROW_H - 2, 8, alpha(UxRender.ACCENT, 0.1F * a));
            } else if (hv > 0.01F) {
                UxRender.round(x, ry + 1, w, ROW_H - 2, 8, alpha(UxRender.TEXT, 0.04F * hv * a));
            }
            float tx = x + 12;
            if (row.color() != 0) {
                UxRender.circle(x + 16, ry + ROW_H / 2, 5, alpha(row.color() | 0xFF000000, a));
                tx = x + 30;
            }
            float detailW = UxRender.width(UxRender.LIGHT14, row.detail());
            UxRender.textFit(UxRender.LIGHT18, tx, ry + (ROW_H - UxRender.height(UxRender.LIGHT18)) / 2.0F, row.label(), (int) (w - (tx - x) - detailW - 44),
                    alpha(row.selected() ? UxRender.ACCENT : UxRender.TEXT, (row.selected() ? 1.0F : 0.75F) * a));
            UxRender.text(UxRender.LIGHT14, x + w - detailW - (row.selected() ? 32 : 12), ry + (ROW_H - UxRender.height(UxRender.LIGHT14)) / 2.0F, row.detail(),
                    alpha(UxRender.TEXT, 0.4F * a));
            if (row.selected()) {
                UxIcons.CHECK.draw(x + w - 16, ry + ROW_H / 2, 11, alpha(UxRender.ACCENT, a));
            }
            float hy = Math.max(y, ry), hh = Math.min(ry + ROW_H, y + viewH) - hy;
            if (hh > 0) {
                this.hit(x, hy, w, hh, row.pick());
            }
        }
        UxRender.unclip();
        if (rows.size() * ROW_H > viewH + 1) {
            float max = rows.size() * ROW_H - viewH;
            float barH = Math.max(18, viewH * viewH / (rows.size() * ROW_H));
            float barY = y + (viewH - barH) * Math.min(1, off / max);
            UxRender.round(x + w + 4, barY, 3, barH, 1.5F, alpha(UxRender.TEXT, 0.15F * a));
        }
    }

    /** A segmented control with a sliding white thumb; returns its width. */
    private float segmented(String id, float x, float y, String[] labels, int selected, float a, boolean enabled, java.util.function.IntConsumer pick) {
        float pad = 14;
        float[] widths = new float[labels.length];
        float total = 4;
        for (int i = 0; i < labels.length; i++) {
            widths[i] = UxRender.width(UxRender.LIGHT14, labels[i]) + 2 * pad;
            total += widths[i];
        }
        float h = 30;
        UxRender.round(x, y, total, h, h / 2, alpha(UxRender.TEXT, 0.05F * a));
        float thumbX = x + 2;
        for (int i = 0; i < selected; i++) {
            thumbX += widths[i];
        }
        float tx = this.spring("seg:" + id, thumbX - x, Spring.SOFT_OMEGA) + x;
        float tw = this.spring("segw:" + id, widths[Math.max(0, Math.min(labels.length - 1, selected))], Spring.SOFT_OMEGA);
        UxRender.shadow(tx, y + 2, tw, h - 4, (h - 4) / 2, 6, 1, 0.08F * a);
        UxRender.round(tx, y + 2, tw, h - 4, (h - 4) / 2, alpha(UxRender.WHITE, a));
        float lx = x + 2;
        for (int i = 0; i < labels.length; i++) {
            boolean on = i == selected;
            UxRender.textCentered(UxRender.LIGHT14, lx + widths[i] / 2, y + (h - UxRender.height(UxRender.LIGHT14)) / 2.0F, labels[i],
                    alpha(on ? UxRender.ACCENT : UxRender.TEXT, (on ? 1.0F : 0.55F) * a * (enabled ? 1 : 0.6F)));
            if (enabled) {
                int picked = i;
                this.hit(lx, y, widths[i], h, () -> pick.accept(picked));
            }
            lx += widths[i];
        }
        return total;
    }

    private void amountChips(String id, float x, float y, int[] values, int current, java.util.function.IntFunction<String> label, float a,
                             java.util.function.IntConsumer pick) {
        this.amountChips(id, x, y, values, current, label, a, pick, values.length);
    }

    private void amountChips(String id, float x, float y, int[] values, int current, java.util.function.IntFunction<String> label, float a,
                             java.util.function.IntConsumer pick, int perRow) {
        float cw = 0;
        for (int value : values) {
            cw = Math.max(cw, UxRender.width(UxRender.LIGHT14, label.apply(value)) + 26);
        }
        cw = Math.max(cw, 52);
        for (int i = 0; i < values.length; i++) {
            int value = values[i];
            float cx = x + (i % perRow) * (cw + 8), cy = y + (i / perRow) * 36;
            boolean on = value == current;
            float hv = this.hover("amt:" + id + i, cx, cy, cw, 28);
            UxRender.round(cx, cy, cw, 28, 14, alpha(on ? UxRender.ACCENT : UxRender.TEXT, on ? a : (0.05F + 0.04F * hv) * a));
            UxRender.textCentered(UxRender.LIGHT14, cx + cw / 2, cy + (28 - UxRender.height(UxRender.LIGHT14)) / 2.0F, label.apply(value),
                    alpha(on ? UxRender.WHITE : UxRender.TEXT, (on ? 1.0F : 0.65F) * a));
            this.hit(cx, cy, cw, 28, () -> pick.accept(value));
        }
    }

    private float chipsWidth(int[] values, java.util.function.IntFunction<String> label) {
        float cw = 0;
        for (int value : values) {
            cw = Math.max(cw, UxRender.width(UxRender.LIGHT14, label.apply(value)) + 26);
        }
        cw = Math.max(cw, 52);
        return values.length * (cw + 8);
    }

    private void textButton(String id, float x, float y, float w, String label, float a, Runnable action) {
        float hv = this.hover("btn:" + id, x, y, w, 32);
        UxRender.round(x, y, w, 32, 16, alpha(UxRender.TEXT, (0.05F + 0.04F * hv) * a));
        UxRender.textCentered(UxRender.LIGHT14, x + w / 2, y + (32 - UxRender.height(UxRender.LIGHT14)) / 2.0F, label, alpha(UxRender.TEXT, 0.7F * a));
        this.hit(x, y, w, 32, action);
    }

    // ---- footer ----

    private void drawFooter(float x, float y, float w, float a) {
        ChainRunner runner = ChainRunner.get();
        boolean live = this.mode == Mode.LIVE;
        boolean runningNow = live && runner.isRunning();
        String label = runningNow ? JelloText.t("pathing.screen.chain.stop", "Stop chain") : live ? JelloText.t("pathing.screen.chain.runAgain", "Run again") : this.mode == Mode.ATTACH ? JelloText.t("pathing.screen.chain.startAfter", "Start after this job")
                : draftTrigger.manual() ? JelloText.t("pathing.screen.chain.run", "Run") : JelloText.t("pathing.screen.chain.runNow", "Run now");
        List<Slot> items = this.items();
        String problem = null;
        if (!live) {
            if (items.isEmpty()) {
                problem = this.mode == Mode.ATTACH ? JelloText.t("pathing.screen.chain.addWhatHappens", "Add what happens when it ends") : null;
            } else {
                for (int i = 0; i < items.size(); i++) {
                    if (!items.get(i).step.complete()) {
                        problem = JelloText.t("pathing.screen.chain.missingForStep", "{0} for step {1}", items.get(i).step.missing(), i + 1 + (this.mode == Mode.ATTACH ? 1 : 0));
                        break;
                    }
                }
            }
        }
        boolean enabled = runningNow || (live ? true : !items.isEmpty() && problem == null);
        float pw = UxRender.width(UxRender.LIGHT18, label) + (runningNow ? 40 : 52);
        float px = x + w - pw;
        float hp = enabled ? this.hover("primary", px, y, pw, 36) : 0;
        int color = runningNow ? UxRender.RED : UxRender.ACCENT;
        float pa = enabled ? a : 0.35F * a;
        UxRender.shadow(px, y, pw, 36, 18, 12, 3, (0.15F + 0.1F * hp) * pa);
        UxRender.round(px, y, pw, 36, 18, alpha(UxRender.mix(color, 0xFF000000, 0.1F * hp), pa));
        UxRender.text(UxRender.LIGHT18, px + 18, y + (36 - UxRender.height(UxRender.LIGHT18)) / 2.0F, label, alpha(UxRender.WHITE, pa));
        if (!runningNow) {
            UxIcons.GO.draw(px + pw - 20, y + 18, 13, alpha(UxRender.WHITE, pa));
        }
        if (enabled) {
            this.hit(px, y, pw, 36, this::primary);
        }
        // left: save as routine, or the name field
        boolean hasSteps = items.stream().anyMatch(slot -> slot.adopted == null);
        if (this.naming) {
            this.nameField.draw("name", x, y + 2, 200, a);
            float sw = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.save", "Save")) + 30;
            float hs = this.hover("savename", x + 208, y + 2, sw, 32);
            UxRender.round(x + 208, y + 2, sw, 32, 16, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.1F * hs), a));
            UxRender.textCentered(UxRender.LIGHT14, x + 208 + sw / 2, y + 2 + (32 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.save", "Save"), alpha(UxRender.WHITE, a));
            this.hit(x + 208, y + 2, sw, 32, this::saveRoutine);
        } else if (hasSteps) {
            String save = draftName != null && !live ? JelloText.t("pathing.screen.chain.saveRoutine", "Save routine") : JelloText.t("pathing.screen.chain.saveAsRoutine", "Save as routine");
            float sw = UxRender.width(UxRender.LIGHT14, save) + 32;
            this.textButton("save", x, y + 2, sw, save, a, () -> {
                this.naming = true;
                this.nameField.set(draftName != null ? draftName : Routines.suggestName(this.draftSteps()));
                this.focus = this.nameField;
            });
            if (!live && !items.isEmpty()) {
                float cw = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.clear", "Clear")) + 24;
                float hc = this.hover("clear", x + sw + 6, y + 2, cw, 32);
                UxRender.textCentered(UxRender.LIGHT14, x + sw + 6 + cw / 2, y + 2 + (32 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.clear", "Clear"),
                        alpha(UxRender.TEXT, (0.4F + 0.3F * hc) * a));
                this.hit(x + sw + 6, y + 2, cw, 32, () -> {
                    clearDraft();
                    this.selected = null;
                    this.whenSelected = false;
                });
            }
        }
        // the hint or the last message, right-aligned before the button
        String hint = this.message != null && System.currentTimeMillis() - this.messageAt < 3500L ? this.message : problem;
        if (hint != null && !this.naming) {
            float hw = UxRender.width(UxRender.LIGHT14, hint);
            UxRender.text(UxRender.LIGHT14, px - 14 - hw, y + (36 - UxRender.height(UxRender.LIGHT14)) / 2.0F, hint,
                    alpha(hint.equals(this.message) && this.messageSaved ? UxRender.GREEN : UxRender.TEXT, 0.5F * a));
        }
    }

    // ---- sidebar ----

    private void drawSidebar(float x, float y, float a) {
        UxRender.clip(x, y, SIDE, H);
        UxRender.round(x, y, W, H, 18, alpha(UxRender.mix(UxRender.WHITE, UxRender.TEXT, 0.035F), a));
        UxRender.unclip();
        UxRender.rect(x + SIDE - 1, y + 18, 1, H - 36, alpha(UxRender.TEXT, 0.06F * a));
        UxRender.text(UxRender.LIGHT20, x + 22, y + 28, JelloText.t("pathing.screen.chain.routines", "Routines"), alpha(UxRender.TEXT, 0.8F * a));
        float nx = x + SIDE - 38, ny = y + 26;
        float hn = this.hover("new", nx, ny, 24, 24);
        UxRender.circle(nx + 12, ny + 12, 12, alpha(UxRender.ACCENT, (0.1F + 0.08F * hn) * a));
        UxIcons.PLUS.draw(nx + 12, ny + 12, 11, alpha(UxRender.ACCENT, a));
        this.hit(nx, ny, 24, 24, () -> {
            if (this.mode == Mode.LIVE && !ChainRunner.get().isRunning()) {
                this.mode = Mode.NEW;
            }
            if (this.mode != Mode.LIVE) {
                clearDraft();
                this.selected = null;
                this.whenSelected = false;
            }
        });
        List<Routines.Routine> routines = Routines.all();
        if (routines.isEmpty()) {
            EmptyState.draw(x, y + 70, SIDE, H - 150, UxIcons.LIST, JelloText.t("pathing.screen.chain.noRoutines", "No routines yet"), JelloText.t("pathing.screen.chain.noRoutinesBody", "Save a chain to run it in one click, or on its own. Like: {0}.", example()), null, 0, a);
            return;
        }
        float ry = y + 68;
        for (Routines.Routine routine : routines) {
            if (ry + 54 > y + H - 16) {
                break;
            }
            boolean loaded = this.mode == Mode.NEW && routine.name().equals(draftName)
                    || this.mode == Mode.LIVE && routine.name().equals(ChainRunner.get().name());
            float hv = this.hover("routine:" + routine.name(), x + 10, ry, SIDE - 20, 52);
            if (loaded) {
                UxRender.shadow(x + 10, ry, SIDE - 20, 52, 10, 8, 2, 0.06F * a);
                UxRender.round(x + 10, ry, SIDE - 20, 52, 10, alpha(UxRender.WHITE, a));
                UxRender.round(x + 10, ry + 14, 3, 24, 1.5F, alpha(UxRender.ACCENT, a));
            } else if (hv > 0.01F) {
                UxRender.round(x + 10, ry, SIDE - 20, 52, 10, alpha(UxRender.TEXT, 0.04F * hv * a));
            }
            boolean triggered = !routine.trigger().manual();
            float textW = SIDE - 20 - 24 - (hv > 0.01F ? 34 : 0) - (triggered ? 40 : 0);
            UxRender.textFit(UxRender.LIGHT18, x + 22, ry + 8, routine.name(), (int) textW, alpha(UxRender.TEXT, 0.85F * a));
            UxRender.textFit(UxRender.LIGHT14, x + 22, ry + 29, routine.sentence(), (int) textW, alpha(UxRender.TEXT, 0.45F * a));
            this.hit(x + 10, ry, SIDE - 20, 52, () -> {
                if (this.mode != Mode.LIVE || !ChainRunner.get().isRunning()) {
                    load(routine);
                    this.mode = this.mode == Mode.ATTACH ? Mode.ATTACH : Mode.NEW;
                    this.selected = null;
                    this.whenSelected = false;
                    this.naming = false;
                }
            });
            if (triggered) {
                this.toggle("arm:" + routine.name(), x + SIDE - 22 - 30, ry + 17, routine.armed(), a, () -> this.toggleArmed(routine));
            }
            if (hv > 0.01F) {
                float px = x + SIDE - 48 - (triggered ? 40 : 0), py = ry + 12;
                float hp = this.hover("play:" + routine.name(), px, py, 28, 28);
                UxRender.circle(px + 14, py + 14, 14, alpha(UxRender.ACCENT, (0.85F + 0.15F * hp) * hv * a));
                UxIcons.PLAY.draw(px + 15, py + 14, 11, alpha(UxRender.WHITE, hv * a));
                this.hit(px, py, 28, 28, () -> this.runRoutine(routine));
            }
            ry += 58;
        }
    }

    // ---- coach mark ----

    private void drawCoach(float a) {
        if (System.currentTimeMillis() - this.openedAt < 450) {
            return;
        }
        float c = Math.max(0, Math.min(1.1F, this.coachIn.target(1).get()));
        float[] t = this.coachTarget();
        boolean first = !Routines.coachSeen();
        String title = first ? JelloText.t("pathing.screen.chain.coach.firstTitle", "Chain what happens next") : JelloText.t("pathing.screen.chain.coach.secondTitle", "Start it on its own");
        String body = first ? JelloText.t("pathing.screen.chain.coach.firstBody", "Add steps that run after a Baritone job, like a sentence. With When, a routine can start by itself: {0}.", example())
                : JelloText.t("pathing.screen.chain.coach.secondBody", "Pick When to run a routine by itself, like: {0}. Then arm it in Routines.", example());
        float pulse = (SigmaClock.millis() % 1600L) / 1600.0F;
        UxRender.roundStroke(t[0] - 4 - 6 * pulse, t[1] - 4 - 6 * pulse, t[2] + 8 + 12 * pulse, t[3] + 8 + 12 * pulse, (t[3] + 8) / 2 + 6 * pulse, 2,
                alpha(UxRender.ACCENT, (1 - pulse) * 0.6F * a));
        float bw = 300;
        List<String> lines = EmptyState.wrap(body, (int) (bw - 40));
        float bh = 48 + lines.size() * (UxRender.height(UxRender.LIGHT14) + 2) + 54;
        float bx = Math.max(this.cardX() + SIDE + 20, Math.min(this.cardX() + W - bw - 20, t[0] + t[2] / 2 - 40));
        float by = t[1] + t[3] + 16;
        float ax = Math.max(bx + 18, Math.min(bx + bw - 18, t[0] + t[2] / 2));
        GL11.glPushMatrix();
        float sc = 0.8F + 0.2F * c;
        GL11.glTranslatef(ax, by, 0);
        GL11.glScalef(sc, sc, 1);
        GL11.glTranslatef(-ax, -by, 0);
        float ca = Math.min(1, c) * a;
        UxRender.shadow(bx, by, bw, bh, 14, 22, 6, 0.18F * ca);
        UxRender.convex(new float[]{ax - 9, by + 1, ax, by - 9, ax + 9, by + 1}, alpha(UxRender.WHITE, ca));
        UxRender.round(bx, by, bw, bh, 14, alpha(UxRender.WHITE, ca));
        UxRender.circle(bx + 26, by + 28, 12, alpha(UxRender.ACCENT, 0.12F * ca));
        UxIcons.GO.draw(bx + 26, by + 28, 12, alpha(UxRender.ACCENT, ca));
        UxRender.text(UxRender.LIGHT18, bx + 46, by + 18, title, alpha(UxRender.TEXT, 0.85F * ca));
        float ty = by + 48;
        for (String line : lines) {
            UxRender.text(UxRender.LIGHT14, bx + 20, ty, line, alpha(UxRender.TEXT, 0.55F * ca));
            ty += UxRender.height(UxRender.LIGHT14) + 2;
        }
        float gw = UxRender.width(UxRender.LIGHT14, JelloText.t("pathing.screen.chain.gotIt", "Got it")) + 32;
        float gx = bx + bw - gw - 16, gy = by + bh - 42;
        float hg = this.hover("gotit", gx, gy, gw, 30);
        UxRender.round(gx, gy, gw, 30, 15, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.1F * hg), ca));
        UxRender.textCentered(UxRender.LIGHT14, gx + gw / 2, gy + (30 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("pathing.screen.chain.gotIt", "Got it"), alpha(UxRender.WHITE, ca));
        GL11.glPopMatrix();
        this.hit(bx, by, bw, bh, this::dismissCoach);
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    @Override
    public int getFPS() {
        return 60;
    }

    /** For the dev harness. */
    public void selectIndex(int index) {
        List<Slot> items = this.items();
        this.select(index >= 0 && index < items.size() ? items.get(index) : null);
    }

    /** For the dev harness. */
    public static void setDraft(@Nullable String name, List<ChainStep> steps) {
        setDraft(name, ChainTrigger.MANUAL, steps);
    }

    /** For the dev harness. */
    public static void setDraft(@Nullable String name, ChainTrigger trigger, List<ChainStep> steps) {
        DRAFT.clear();
        steps.forEach(step -> DRAFT.add(new Slot(step)));
        draftName = name;
        draftTrigger = trigger;
    }

    /** For the dev harness: the When menu. */
    public void selectWhenForHarness() {
        this.select(null);
        this.whenSelected = true;
    }

    /** For the dev harness. */
    public void dismissCoachForHarness() {
        this.dismissCoach();
    }
}
