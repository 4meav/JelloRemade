package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.GLFW;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * {@code ai.toasts}: Jello AI's notifications in the Jello 5 notification look (boards 22 to 24), stacked above the other
 * toasts at the bottom right, newest at the bottom. A safety stop or a stuck job asks with keys that work with no screen
 * open (R the suggested answer, H go home, G guide me, X stop); with chat open every button can be clicked. A finished
 * job's toast stays until a Jello AI screen is opened (it has been seen) or a button is used; the rest leave after 6 s.
 */
public final class AiToasts implements SigmaHudElement {
    /** The stack's default bottom margin, as board 24 has it. */
    private static final int BOTTOM = 130;
    static final int W = 430;
    private static final int GAP = 10;
    private static final int MAX = 4;
    private static final long SLIDE_MS = 220L;
    private static final long SHORT_MS = 6000L;
    private static final int PAD_TOP = 16;
    private static final int PAD_LEFT = 20;
    private static final int PAD_RIGHT = 18;
    private static final int ICON = 40;
    private static final int TEXT_X = PAD_LEFT + ICON + 14;
    private static final int TEXT_W = W - TEXT_X - PAD_RIGHT;
    private static final int LINE = 21;
    private static final int BUTTON_H = 34;
    private static final int BUTTON_GAP = 6;
    private static final HudUx.Font TITLE = HudUx.LIGHT20;
    private static final HudUx.Font BODY = HudUx.LIGHT14;
    private static final HudUx.Font KEY = new HudUx.Font(15, true);
    private static final HudUx.Font BUTTON = new HudUx.Font(15);

    /** Oldest first; client thread only. */
    private static final List<Toast> TOASTS = new ArrayList<>();
    private static boolean chatHooked;
    private static int mouseX = -1;
    private static int mouseY = -1;

    enum Art {
        WARN, BAD, ITEM, ICON
    }

    record Button(String key, String label, boolean primary, Runnable run) {
    }

    static final class Toast {
        final String id;
        final String title;
        final String body;
        final List<Button> buttons;
        final int accent;
        final Art art;
        final @Nullable String item;
        final @Nullable AiIcon icon;
        /** Lives while the status still asks this (job id and phase). */
        final boolean asking;
        final long jobId;
        final AiStatus.@Nullable Phase phase;
        /** Stays until a Jello AI screen opens. */
        final boolean sticky;
        long shownAt = System.currentTimeMillis();
        long leftAt = -1L;
        // last drawn, window pixels
        float x;
        float y;
        float h;
        final List<float[]> hits = new ArrayList<>();

        Toast(String id, String title, String body, List<Button> buttons, int accent, Art art, @Nullable String item,
              @Nullable AiIcon icon, boolean asking, long jobId, AiStatus.@Nullable Phase phase, boolean sticky) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.buttons = buttons;
            this.accent = accent;
            this.art = art;
            this.item = item;
            this.icon = icon;
            this.asking = asking;
            this.jobId = jobId;
            this.phase = phase;
            this.sticky = sticky;
        }

        boolean leaving() {
            return this.leftAt >= 0;
        }
    }

    // ------------------------------------------------------------------------------------------------ element

    @Override
    public String id() {
        return "ai.toasts";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_RIGHT;
    }

    /** Board 24: the stack sits above the hotbar's height. */
    @Override
    public int defaultOffsetY() {
        return BOTTOM;
    }

    @Override
    public boolean isVisible() {
        return !TOASTS.isEmpty();
    }

    @Override
    public void renderPreview(float partialTicks) {
        // nothing to show in the editor without a toast
    }

    @Override
    public Size size() {
        float h = lift();
        for (Toast t : TOASTS) {
            h += (height(t) + GAP) * ease(t);
        }

        return new Size(W, Math.max(1, Math.round(h)));
    }

    /** Room left at the bottom for the toasts this stack sits on (the Jello 5 notifications, the UI 6 toasts). */
    private static int lift() {
        NotificationManager notifications = Client.getInstance() == null ? null : Client.getInstance().getNotificationManager();
        int stack = Math.max(notifications == null ? 0 : notifications.stackHeight(), Ui6Toasts.bottomStackHeight());
        return Math.max(0, stack > 0 ? stack + GAP - BOTTOM : 0);
    }

    @Override
    public void render(float partialTicks) {
        if (TOASTS.isEmpty()) {
            return;
        }

        float[] tf = SigmaFrame.transform();
        float bottom = this.size().height() - lift();
        List<Toast> shown = List.copyOf(TOASTS);
        HudUx.frame(() -> {
            float y = bottom;
            for (int i = shown.size() - 1; i >= 0; i--) {
                Toast t = shown.get(i);
                float e = ease(t);
                float h = height(t);
                float top = y - h;
                float x = (1.0F - e) * (W + 24.0F);
                t.hits.clear();
                draw(HudUx.canvas(), t, x, top, Math.min(1.0F, e * 1.4F), tf);
                t.x = tf[2] + x * tf[0];
                t.y = tf[3] + top * tf[1];
                t.h = h * tf[1];
                y -= (h + GAP) * e;
            }
        });
    }

    /** 0 to 1: sliding in, held, sliding out. */
    private static float ease(Toast t) {
        long now = System.currentTimeMillis();
        float in = Math.min(1.0F, (now - t.shownAt) / (float) SLIDE_MS);
        float out = t.leaving() ? Math.max(0.0F, 1.0F - (now - t.leftAt) / (float) SLIDE_MS) : 1.0F;
        float k = Math.min(in, out);
        return 1.0F - (1.0F - k) * (1.0F - k);
    }

    static int height(Toast t) {
        int h = PAD_TOP + HudUx.height(TITLE) + 3 + wrap(t.body).size() * LINE;
        if (!t.buttons.isEmpty()) {
            h += 12 + rows(widths(t), TEXT_W) * (BUTTON_H + BUTTON_GAP) - BUTTON_GAP;
        }

        return Math.max(h + PAD_TOP, ICON + PAD_TOP * 2);
    }

    /** Each button's width without its side padding. */
    private static float[] widths(Toast t) {
        float[] out = new float[t.buttons.size()];
        for (int i = 0; i < out.length; i++) {
            Button b = t.buttons.get(i);
            out[i] = (b.key().isEmpty() ? 0.0F : HudUx.advance(KEY, b.key()) + 8.0F) + HudUx.advance(BUTTON, b.label());
        }

        return out;
    }

    /** The side padding that puts every button on one row: 16 as on the boards, down to 10 for long words. */
    static float padding(float[] widths, float room) {
        float all = BUTTON_GAP * (widths.length - 1);
        for (float w : widths) {
            all += w;
        }

        float pad = (room - all) / (2.0F * widths.length);
        return pad >= 16.0F || pad < 10.0F ? 16.0F : pad;
    }

    /** How many rows the buttons take: one, or more when even tight padding leaves no room. */
    static int rows(float[] widths, float room) {
        float pad = padding(widths, room);
        int rows = 1;
        float at = 0.0F;
        for (float w : widths) {
            float bw = w + pad * 2.0F;
            if (at > 0.0F && at + bw > room + 0.5F) {
                rows++;
                at = 0.0F;
            }

            at += bw + BUTTON_GAP;
        }

        return rows;
    }

    private static void draw(Ui6Canvas c, Toast t, float x, float y, float alpha, float[] tf) {
        int h = height(t);
        c.push();
        c.opacity(alpha);
        HudLook.softShadow(c, x, y, W, h, 12.0F, 0.8F);
        c.rect(x, y, W, h, 0xED242424);
        if (t.accent != 0) {
            c.rect(x, y, 4.0F, h, t.accent);
        }

        float ix = x + PAD_LEFT;
        float iy = y + PAD_TOP;
        switch (t.art) {
            case WARN -> {
                float k = ICON / 24.0F;
                c.triangle(ix + 12 * k, iy + 3 * k, ix + 2 * k, iy + 21 * k, ix + 22 * k, iy + 21 * k, 0.0F, AiHudCard.ORANGE);
                HudUx.line(ix + 12 * k, iy + 10 * k, ix + 12 * k, iy + 15 * k, 2.2F * k, 0xFF242424, true);
                c.circle(ix + 12 * k, iy + 17.8F * k, 1.2F * k, 0xFF242424);
            }
            case BAD -> {
                float k = ICON / 24.0F;
                c.circle(ix + 12 * k, iy + 12 * k, 10 * k, AiHudCard.RED);
                HudUx.line(ix + 8 * k, iy + 8 * k, ix + 16 * k, iy + 16 * k, 2.4F * k, 0xFFFFFFFF, true);
                HudUx.line(ix + 16 * k, iy + 8 * k, ix + 8 * k, iy + 16 * k, 2.4F * k, 0xFFFFFFFF, true);
            }
            case ITEM -> HudUx.item(AiKit.stack(t.item), ix, iy, ICON);
            case ICON -> {
                if (t.icon != null) {
                    t.icon.draw(c, ix + 2.0F, iy + 2.0F, ICON - 4.0F, 0xFFFFFFFF);
                }
            }
        }

        float tx = x + TEXT_X;
        float ty = y + PAD_TOP;
        HudUx.textFit(TITLE, tx, ty, t.title, TEXT_W, 0xFFFFFFFF);
        ty += HudUx.height(TITLE) + 3;
        for (String line : wrap(t.body)) {
            HudUx.text(BODY, tx, ty + (LINE - HudUx.height(BODY)) / 2.0F, line, HudLook.alpha(0xFFFFFF, 0.72F));
            ty += LINE;
        }

        if (!t.buttons.isEmpty()) {
            float bx = tx;
            float by = ty + 12;
            float[] widths = widths(t);
            float pad = padding(widths, TEXT_W);
            for (int i = 0; i < widths.length; i++) {
                Button b = t.buttons.get(i);
                float kw = b.key().isEmpty() ? 0.0F : HudUx.advance(KEY, b.key()) + 8.0F;
                float bw = widths[i] + pad * 2.0F;
                if (bx > tx && bx + bw > tx + TEXT_W + 0.5F) {
                    bx = tx;
                    by += BUTTON_H + BUTTON_GAP;
                }

                boolean hover = mouseX >= 0 && contains(tf, bx, by, bw, BUTTON_H);
                int fill = b.primary() ? AiHudCard.ACCENT : HudLook.alpha(0xFFFFFF, hover ? 0.16F : 0.09F);
                if (b.primary() && hover) {
                    fill = HudUx.mix(AiHudCard.ACCENT, 0xFFFFFFFF, 0.12F);
                }

                c.rect(bx, by, bw, BUTTON_H, fill);
                float lx = bx + pad;
                float ly = by + (BUTTON_H - 18.0F) / 2.0F;
                if (!b.key().isEmpty()) {
                    HudUx.text(KEY, lx, ly, b.key(), HudLook.alpha(0xFFFFFF, 0.7F));
                    lx += kw;
                }

                HudUx.text(BUTTON, lx, ly, b.label(), 0xFFFFFFFF);
                t.hits.add(new float[]{tf[2] + bx * tf[0], tf[3] + by * tf[1], bw * tf[0], BUTTON_H * tf[1]});
                bx += bw + BUTTON_GAP;
            }
        }

        c.pop();
    }

    private static boolean contains(float[] tf, float x, float y, float w, float h) {
        float ax = tf[2] + x * tf[0];
        float ay = tf[3] + y * tf[1];
        return mouseX >= ax && mouseX < ax + w * tf[0] && mouseY >= ay && mouseY < ay + h * tf[1];
    }

    /** The body cut into lines that fit, at most three. */
    static List<String> wrap(String text) {
        List<String> lines = wrap(BODY, text, TEXT_W);
        return lines.size() > 3 ? lines.subList(0, 3) : lines;
    }

    /** {@code text} cut into as many lines as it needs at {@code width}. */
    static List<String> wrap(HudUx.Font font, String text, float width) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return lines;
        }

        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && HudUx.advance(font, next) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }

        if (!line.isEmpty()) {
            lines.add(line.toString());
        }

        return lines;
    }

    // ------------------------------------------------------------------------------------------------ queue

    static void show(Toast toast) {
        for (Toast t : TOASTS) {
            if (t.id.equals(toast.id) && !t.leaving()) {
                return;
            }
        }

        if (AiLookPrefs.chatLines()) {
            String body = toast.body.isBlank() ? "" : " · " + toast.body.replace('\n', ' ').trim();
            com.mentalfrostbyte.jello.gui.impl.others.ChatUtil.printMessage(t("ai.toast.chat", "Jello AI › {0}{1}", toast.title, body));
        }

        if (!AiLookPrefs.toasts()) {
            return;
        }

        TOASTS.add(toast);
        while (TOASTS.stream().filter(t -> !t.leaving()).count() > MAX) {
            TOASTS.stream().filter(t -> !t.leaving() && !t.asking).findFirst().ifPresentOrElse(AiToasts::leave, () -> leave(TOASTS.getFirst()));
        }
    }

    private static void leave(Toast t) {
        if (!t.leaving()) {
            t.leftAt = System.currentTimeMillis();
        }
    }

    /** Once a tick: asking toasts leave when the question is gone, short ones when their time is up. */
    static void tick(AiStatus status) {
        long now = System.currentTimeMillis();
        boolean aiScreen = Minecraft.getInstance().gui.screen() instanceof AiScreen;
        for (Toast t : List.copyOf(TOASTS)) {
            if (t.leaving()) {
                if (now - t.leftAt > SLIDE_MS) {
                    TOASTS.remove(t);
                }
            } else if (t.asking) {
                if (status.jobId() != t.jobId || status.phase() != t.phase) {
                    leave(t);
                }
            } else if (t.sticky ? aiScreen : now - t.shownAt > SHORT_MS) {
                leave(t);
            }
        }
    }

    /** A key with no screen open; true when a toast took it. */
    static boolean key(int key) {
        String letter = switch (key) {
            case GLFW.GLFW_KEY_R -> "R";
            case GLFW.GLFW_KEY_H -> "H";
            case GLFW.GLFW_KEY_G -> "G";
            case GLFW.GLFW_KEY_C -> "C";
            case GLFW.GLFW_KEY_L -> "L";
            case GLFW.GLFW_KEY_K -> "K";
            case GLFW.GLFW_KEY_U -> "U";
            case GLFW.GLFW_KEY_X -> "X";
            default -> null;
        };
        if (letter == null) {
            return false;
        }

        for (int i = TOASTS.size() - 1; i >= 0; i--) {
            Toast t = TOASTS.get(i);
            if (t.asking && !t.leaving()) {
                for (Button b : t.buttons) {
                    if (b.key().equals(letter)) {
                        leave(t);
                        b.run().run();
                        return true;
                    }
                }
            }
        }

        return false;
    }

    /** A click with chat open, in window pixels; true when it landed on a toast. */
    static boolean click(int x, int y) {
        for (int i = TOASTS.size() - 1; i >= 0; i--) {
            Toast t = TOASTS.get(i);
            if (t.leaving()) {
                continue;
            }

            for (int b = 0; b < t.hits.size() && b < t.buttons.size(); b++) {
                float[] r = t.hits.get(b);
                if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
                    leave(t);
                    t.buttons.get(b).run().run();
                    return true;
                }
            }

            if (x >= t.x && x < t.x + W && y >= t.y && y < t.y + t.h) {
                leave(t);
                return true;
            }
        }

        return false;
    }

    /** Chat passes the pointer and clicks to the toasts, as it does for the Jello 5 notifications. */
    static void hookChat() {
        if (chatHooked) {
            return;
        }

        chatHooked = true;
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof ChatScreen)) {
                return;
            }

            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> TOASTS.isEmpty() || !click(sigmaX(mc), sigmaY(mc)));
            com.mentalfrostbyte.compat.ScreenCompat.afterExtract(screen).register((s, graphics, mx, my, delta) -> {
                mouseX = sigmaX(mc);
                mouseY = sigmaY(mc);
            });
            ScreenEvents.remove(screen).register(s -> {
                mouseX = -1;
                mouseY = -1;
            });
        });
    }

    private static int sigmaX(Minecraft mc) {
        return (int) (com.mentalfrostbyte.compat.MouseCompat.xpos(mc.mouseHandler) * SigmaFrame.getWindowWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
    }

    private static int sigmaY(Minecraft mc) {
        return (int) (com.mentalfrostbyte.compat.MouseCompat.ypos(mc.mouseHandler) * SigmaFrame.getWindowHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
    }

    // ------------------------------------------------------------------------------------------------ the toasts

    private static List<Button> answers(AiStatus s) {
        List<Button> out = new ArrayList<>();
        List<AiHudWords.Action> actions = AiHudWords.actions(s);
        for (int i = 0; i < actions.size(); i++) {
            AiChoice choice = actions.get(i).choice();
            out.add(new Button(actions.get(i).key(), actions.get(i).label(), i == 0, () -> JelloAi.get().choose(choice)));
        }

        return out;
    }

    /** A safety stop (board 22). */
    static void safety(AiStatus s) {
        AiStatus.SafetyStop stop = s.safetyStop();
        if (stop == null) {
            return;
        }

        AiStatus.Building.Missing out = AiHudWords.outOf(s);
        if (out != null) { // board P7
            show(new Toast("safety:" + s.jobId() + ":" + stop.reason(), t("ai.toast.out_of", "Out of {0}", AiHudWords.itemName(out.item())),
                    AiHudWords.safetyBody(s), answers(s), AiHudCard.ORANGE, Art.ITEM, out.item(), null, true, s.jobId(), s.phase(), false));
            return;
        }

        show(new Toast("safety:" + s.jobId() + ":" + stop.reason(), AiWords.safetyTitle(stop.reason()), AiHudWords.safetyBody(s),
                answers(s), AiHudCard.ORANGE, Art.WARN, null, null, true, s.jobId(), s.phase(), false));
    }

    /** A job that gave up (board 23). */
    static void stuck(AiStatus s) {
        show(new Toast("stuck:" + s.jobId(), t("ai.toast.stuck", "Jello AI is stuck"), AiHudWords.stuckBody(s), answers(s),
                AiHudCard.RED, Art.BAD, null, null, true, s.jobId(), s.phase(), false));
    }

    /**
     * A finished job (board 24): one that got there or got its count, and a Go to that ended without getting there (red, with
     * why). Stopping and other jobs' failing say so elsewhere.
     */
    static void done(JobRecord r) {
        if (r.spec() instanceof JobSpec.Fly f) {
            flight(r, f); // a flight says how it ended, landed or not: the autopilot leaves that to Jello AI
            return;
        }

        JobSpec spec = r.spec();
        String id = "done:" + r.id();
        String missed = AiHudWords.missedTitle(r);
        if (missed != null) {
            show(new Toast(id, missed, r.reason() == null ? "" : r.reason(), List.of(), AiHudCard.RED, Art.ICON, null, AiIcon.WARN, false,
                    r.id(), null, false));
            return;
        }

        if (r.outcome() != JobRecord.Outcome.DONE) {
            return;
        }

        if (AiWords.isMining(spec)) {
            List<Button> buttons = List.of(
                    new Button("", t("ai.toast.run_again", "Run again"), true, () -> AiActions.handle(() -> JelloAi.get().runAgain(r.id()), spec)),
                    new Button("", t("ai.toast.open", "Open Jello AI"), false, AiScreens::openHub));
            String item = r.mining() != null && r.mining().target() != null ? r.mining().target() : AiWords.jobIcon(spec);
            show(new Toast(id, AiHudWords.doneTitle(r), AiHudWords.doneBody(r), buttons, AiHudCard.GREEN, Art.ITEM, item, null,
                    false, r.id(), null, true));
            return;
        }

        AiIcon icon = spec instanceof JobSpec.GoTo g && g.label().toLowerCase(java.util.Locale.ROOT).contains("home") ? AiIcon.HOME
                : spec instanceof JobSpec.Stash || spec instanceof JobSpec.Sort || spec instanceof JobSpec.Restock ? AiIcon.BOX : AiIcon.PIN;
        boolean built = AiWords.builds(spec) || spec instanceof JobSpec.Trade; // shown by its item
        show(new Toast(id, AiHudWords.doneTitle(r), AiHudWords.doneBody(r), List.of(), 0, built ? Art.ITEM : Art.ICON,
                built ? AiWords.jobIcon(spec) : null, built ? null : icon, false, r.id(), null, false));
    }

    /** A finished farm (board f05): what it cut and planted back, with the harvest's biggest crop. */
    static void farmed(JobRecord r, AiStatus.@Nullable Farming f) {
        if (r.outcome() != JobRecord.Outcome.DONE) {
            return;
        }

        List<Button> buttons = List.of(
                new Button("", t("ai.toast.run_again", "Run again"), true, () -> AiActions.handle(() -> JelloAi.get().runAgain(r.id()), r.spec())),
                new Button("", t("ai.toast.open", "Open Jello AI"), false, AiScreens::openHub));
        net.minecraft.core.BlockPos chest = AiFarmWords.storedIn(r.id());
        List<java.util.Map.Entry<JobSpec.Crop, Integer>> most = f == null ? List.of() : AiFarmWords.most(f.byCrop());
        show(new Toast("done:" + r.id(), f == null ? AiHudWords.doneTitle(r) : AiFarmWords.harvested(f.harvested()),
                f == null ? AiHudWords.doneBody(r) : AiHudWords.farmBody(r, f, chest == null ? null : AiFarmWords.theChest(chest)), buttons,
                AiHudCard.GREEN, Art.ITEM, most.isEmpty() ? AiWords.jobIcon(r.spec()) : AiFarmWords.item(most.getFirst().getKey()), null,
                false, r.id(), null, true));
    }

    // ---- flights (Jello AI's Fly jobs: Go to's Fly there, Spotlight, the Preview bar, the queue) ------------------

    /**
     * How a Fly job ended, the one message for it (the autopilot stays quiet for Jello AI's flights): landed (the
     * autopilot's own words under it, the elytra), stopped, or didn't get there (red, with how far was left).
     */
    static void flight(JobRecord r, JobSpec.Fly f) {
        com.mentalfrostbyte.jello.ai.api.ElytraFlight.Ending end = com.mentalfrostbyte.jello.ai.api.ElytraFlight.get().lastEnding();
        double left = end != null && end.outcome() != com.mentalfrostbyte.jello.ai.api.ElytraFlight.Ending.Outcome.LANDED
                ? end.distanceLeft() : -1;
        String said = end != null && end.outcome() == com.mentalfrostbyte.jello.ai.api.ElytraFlight.Ending.Outcome.LANDED ? end.message() : null;
        flight(r.id(), f.label(), r.outcome(), r.outcome() == JobRecord.Outcome.DONE ? said : r.reason(), left);
    }

    /** The flight toast itself; {@code why} is the autopilot's or the job's words, {@code left} blocks short (or -1). */
    public static void flight(long jobId, String label, JobRecord.Outcome outcome, @Nullable String why, double left) {
        String id = "flight:" + jobId;
        String rest = left > 2 ? t("ai.toast.flight_left", "{0} to go", AiWords.distance(left)) : "";
        switch (outcome) {
            case DONE -> {
                String title = t("ai.done.fly", "Landed at {0}", label);
                String body = why != null && !why.equals(title) ? why : t("ai.toast.flight_by", "Elytra Autopilot");
                show(new Toast(id, title, body, List.of(), AiHudCard.GREEN, Art.ITEM, "minecraft:elytra", null, false, jobId, null, false));
            }
            case STOPPED -> show(new Toast(id, t("ai.toast.flight_stopped", "Flight to {0} stopped", label),
                    AiHudWords.join(why == null ? "" : why, rest), List.of(), 0, Art.ITEM, "minecraft:elytra", null, false, jobId, null, false));
            case FAILED -> show(new Toast(id, t("ai.toast.flight_failed", "Didn't get to {0}", label),
                    AiHudWords.join(why == null ? "" : why, rest), List.of(), AiHudCard.RED, Art.ICON, null, AiIcon.WARN, false, jobId, null,
                    false));
        }
    }

    /** Jello AI answered by itself (keep farming's Skip them after 30 s stuck): what it chose, and why. */
    static void autoAnswered(long jobId, AiChoice choice, String why) {
        show(new Toast("auto:" + jobId + ":" + System.nanoTime(), AiHudWords.autoTitle(choice), AiWords.sentence(why), List.of(), AiHudCard.ORANGE,
                Art.ICON, null, AiIcon.TURN_RIGHT, false, jobId, null, false));
    }

    /** A stash trip (board 24). */
    static void stashed(int items, JobSpec.Place place) {
        show(new Toast("stash:" + System.nanoTime(), AiHudWords.stashTitle(items), AiHudWords.stashBody(place), List.of(), 0, Art.ICON,
                null, AiIcon.BOX, false, 0, null, false));
    }
}
