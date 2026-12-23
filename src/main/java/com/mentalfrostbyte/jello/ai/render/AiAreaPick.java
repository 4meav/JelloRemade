package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.jobs.AreaLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.GLFW;

import java.util.ArrayList;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * Picking Clear area's corners in the world (boards P1 to P3; the user: "you click select, look around then select the block
 * you want for one position. Then after, you render the full selection of blocks"). The Area screen steps aside, the block
 * under the crosshair lights up and a click takes it; with both corners the whole selection stands in the world, to start
 * from there. The click never reaches the game. The same box stays while the job clears it, round what is left.
 */
public final class AiAreaPick implements SigmaHudElement {
    static final int C1 = 0x3D99F6;
    static final int C2 = 0xF5A524;
    private static final int REACH = 256;
    private static final int H = 62;
    /** After the last pick, this long, a second click isn't the player's own yet. */
    private static final long SETTLE_MS = 350L;
    /** The Area screen's box shows in the world for its picture while the screen keeps asking. */
    private static final long SCREEN_MS = 250L;

    /** Who asked for the corners: the Area screen, with the rest of the job's options. */
    public interface Host {
        /** The job over these corners. */
        JobSpec.Area area(BlockPos corner1, BlockPos corner2);

        /** New corners to show; null for one not picked yet. */
        void picked(@Nullable BlockPos corner1, @Nullable BlockPos corner2);

        Screen screen();
    }

    private enum Stage {
        OFF, CORNER1, CORNER2, DONE
    }

    private static Stage stage = Stage.OFF;
    private static @Nullable Host host;
    private static @Nullable BlockPos corner1;
    private static @Nullable BlockPos corner2;
    private static boolean changed;
    private static long pickedAt;
    private static @Nullable ResourceKey<Level> dimension;
    /** The block under the crosshair this frame. */
    private static @Nullable BlockPos looked;

    private static JobSpec.@Nullable Area screenArea;
    private static long screenAt;

    private static JobSpec.@Nullable Area countedFor;
    private static AreaLook counted = new AreaLook(0, null, null, 0, false);
    private static long countedAt;

    // ------------------------------------------------------------------------------------------------ the picks

    /** Picks {@code corner} (1 or 2) again, keeping the other one; a missing other one is picked next. */
    public static void select(Host from, int corner, @Nullable BlockPos c1, @Nullable BlockPos c2) {
        begin(from);
        corner1 = corner == 1 ? null : c1;
        corner2 = corner == 2 ? null : c2;
        stage = corner == 1 ? Stage.CORNER1 : Stage.CORNER2;
    }

    /** Both corners, one after the other. */
    public static void both(Host from) {
        select(from, 1, null, null);
    }

    /** The whole selection in the world, ready to start. */
    public static void show(Host from, BlockPos c1, BlockPos c2) {
        begin(from);
        corner1 = c1;
        corner2 = c2;
        done();
    }

    private static void begin(Host from) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(null);
        JelloAi.get().cancelPreview();
        host = from;
        changed = false;
        looked = null;
        dimension = mc.level == null ? null : mc.level.dimension();
    }

    private static void done() {
        stage = Stage.DONE;
        pickedAt = System.currentTimeMillis();
        JobSpec.Area area = area();
        if (area != null) {
            JelloAi.get().preview(area); // what "the area I picked" means to Tell Jello
        }
    }

    public static boolean active() {
        return stage != Stage.OFF;
    }

    private static void end() {
        if (JelloAi.get().previewSpec() instanceof JobSpec.Area) {
            JelloAi.get().cancelPreview();
        }

        stage = Stage.OFF;
        host = null;
        corner1 = null;
        corner2 = null;
        looked = null;
    }

    /** Back to the Area screen, with the corners as far as they are picked. */
    private static void back() {
        Host to = host;
        if (to == null) {
            end();
            return;
        }

        if (changed) {
            to.picked(corner1, corner2);
        }

        end();
        Minecraft.getInstance().gui.setScreen(to.screen());
    }

    /** The click: takes the block looked at. */
    private static void take() {
        BlockPos at = looked;
        if (at == null) {
            return;
        }

        if (stage == Stage.CORNER1) {
            corner1 = at;
        } else {
            corner2 = at;
        }

        changed = true;
        pickedAt = System.currentTimeMillis();
        if (corner1 == null) {
            stage = Stage.CORNER1;
        } else if (corner2 == null) {
            stage = Stage.CORNER2;
        } else {
            if (host != null) {
                host.picked(corner1, corner2);
            }

            done();
        }
    }

    /** Corner 1 again: with one corner picked, or the whole selection over again. */
    private static void again() {
        JelloAi.get().cancelPreview();
        corner1 = null;
        corner2 = null;
        changed = false;
        stage = Stage.CORNER1;
    }

    private static JobSpec.@Nullable Area area() {
        return host == null || corner1 == null || corner2 == null ? null : host.area(corner1, corner2);
    }

    private static void start(boolean queue) {
        JobSpec.Area area = area();
        if (area != null && count(area).blocks() > 0 && AiActions.run(area, queue)) {
            end();
        }
    }

    /** A key or mouse button with no screen open (0 left, 1 right); true when it was the pick's. */
    static boolean key(int key) {
        if (stage == Stage.OFF) {
            return false;
        }

        boolean done = stage == Stage.DONE;
        switch (key) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> {
                if (done) {
                    return System.currentTimeMillis() - pickedAt < SETTLE_MS;
                }

                look();
                take();
                return true;
            }
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> {
                if (done || stage == Stage.CORNER2 && corner1 != null) {
                    again();
                }

                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                if (done) {
                    start(Minecraft.getInstance().hasShiftDown());
                }

                return true;
            }
            case GLFW.GLFW_KEY_ESCAPE -> {
                back();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Attack or use on another key than the mouse's: the same as the click, and nothing is hit or placed. */
    static boolean click(boolean left) {
        if (stage == Stage.OFF || !key(left ? GLFW.GLFW_MOUSE_BUTTON_LEFT : GLFW.GLFW_MOUSE_BUTTON_RIGHT)) {
            return false;
        }

        net.minecraft.client.Options options = Minecraft.getInstance().options;
        (left ? options.keyAttack : options.keyUse).setDown(false);
        return true;
    }

    /** Once a tick: leaving the world or its dimension ends the pick, so does the job once it runs or waits. */
    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        JelloAi ai = JelloAi.get();
        if (stage == Stage.OFF) {
            // An area shown by something else (Tell Jello's Show): the same selection, with its options behind Esc.
            if (ai.previewSpec() instanceof JobSpec.Area a && mc.gui.screen() == null) {
                Host from = new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiAreaScreen(null, false).fill(a);
                show(from, a.corner1(), a.corner2());
            }

            return;
        }

        if (mc.level == null || !mc.level.dimension().equals(dimension) || mc.player == null || mc.player.isDeadOrDying()) {
            end();
            return;
        }

        // Started or queued from the rules question.
        if (stage == Stage.DONE && (same(ai.status().active() ? ai.status().job() : null)
                || ai.queue().stream().map(QueuedJob::spec).anyMatch(AiAreaPick::same))) {
            end();
        }
    }

    private static boolean same(@Nullable JobSpec job) {
        return job instanceof JobSpec.Area a && a.corner1().equals(corner1) && a.corner2().equals(corner2);
    }

    // ------------------------------------------------------------------------------------------------ the box

    /** The Area screen shows this box in its picture of the world: call every frame. */
    public static void fromScreen(JobSpec.Area area) {
        screenArea = area;
        screenAt = System.currentTimeMillis();
    }

    /** The blocks to clear in {@code area} now: counted again every half second (a big box every 3 s). */
    public static AreaLook count(JobSpec.Area area) {
        long now = System.currentTimeMillis();
        if (!area.equals(countedFor) || now - countedAt > (area.volume() > 60_000L ? 3000L : 500L)) {
            countedFor = area;
            counted = AreaLook.of(area, true);
            countedAt = System.currentTimeMillis();
        }

        return counted;
    }

    /**
     * Where the box is on the screen from where the player stands: left, top, right, bottom as parts of the screen (0 to 1);
     * null when it isn't in view as a whole.
     */
    public static float @Nullable [] onScreen(JobSpec.Area area) {
        BlockPos a = area.corner1();
        BlockPos b = area.corner2();
        AiWorld.Projector p = new AiWorld.Projector();
        float[] out = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = 0; i < 8; i++) {
            float[] at = p.at((i & 1) == 0 ? Math.min(a.getX(), b.getX()) : Math.max(a.getX(), b.getX()) + 1,
                    (i & 2) == 0 ? Math.min(a.getY(), b.getY()) : Math.max(a.getY(), b.getY()) + 1,
                    (i & 4) == 0 ? Math.min(a.getZ(), b.getZ()) : Math.max(a.getZ(), b.getZ()) + 1);
            if (at == null) {
                return null;
            }

            out[0] = Math.min(out[0], at[0] / p.width());
            out[1] = Math.min(out[1], at[1] / p.height());
            out[2] = Math.max(out[2], at[0] / p.width());
            out[3] = Math.max(out[3], at[1] / p.height());
        }

        return out[0] < -0.02F || out[1] < -0.02F || out[2] > 1.02F || out[3] > 1.02F ? null : out;
    }

    private static void look() {
        LookTarget target = JelloAi.get().lookTarget(REACH);
        looked = target == null ? null : target.block();
    }

    /** The running (or paused) area job here, or null. */
    private static JobSpec.@Nullable Area running() {
        AiStatus s = JelloAi.get().status();
        return s.active() && s.job() instanceof JobSpec.Area a ? a : null;
    }

    static boolean draws() {
        return stage != Stage.OFF || running() != null
                || screenArea != null && System.currentTimeMillis() - screenAt < SCREEN_MS;
    }

    /** In the world pass. */
    static void world(Ui6World w, Vec3 cam) {
        if (stage == Stage.CORNER1 || stage == Stage.CORNER2) {
            look();
            boolean first = stage == Stage.CORNER1;
            BlockPos other = first ? corner2 : corner1;
            if (other != null) {
                if (looked != null) {
                    cuboid(w, cam, other, looked, 0.13F, 2.5F);
                }

                block(w, cam, other, first ? C2 : C1, 0.25F);
            }

            if (looked != null) {
                block(w, cam, looked, first ? C1 : C2, 0.38F);
            }

            return;
        }

        boolean done = stage == Stage.DONE;
        JobSpec.Area shown = done ? area() : screenArea != null && System.currentTimeMillis() - screenAt < SCREEN_MS ? screenArea : null;
        if (shown != null) {
            cuboid(w, cam, shown.corner1(), shown.corner2(), 0.24F, 3.0F);
            block(w, cam, shown.corner1(), C1, 0.55F);
            block(w, cam, shown.corner2(), C2, 0.55F);
            return;
        }

        JobSpec.Area job = running();
        if (job != null) {
            AreaLook left = count(job);
            if (left.min() != null && left.max() != null) {
                cuboid(w, cam, left.min(), left.max(), 0.10F, 3.0F);
            }
        }
    }

    /** A box round both blocks: seen through the world, its hidden edges faint. */
    private static void cuboid(Ui6World w, Vec3 cam, BlockPos a, BlockPos b, float fill, float width) {
        AABB box = new AABB(Math.min(a.getX(), b.getX()) - cam.x, Math.min(a.getY(), b.getY()) - cam.y, Math.min(a.getZ(), b.getZ()) - cam.z,
                Math.max(a.getX(), b.getX()) + 1 - cam.x, Math.max(a.getY(), b.getY()) + 1 - cam.y, Math.max(a.getZ(), b.getZ()) + 1 - cam.z)
                .inflate(0.012);
        w.depth(false).box(box, AiWorld.argb(C1, fill));
        w.lineWidth(width).wireBox(box, AiWorld.argb(C1, 0.38F));
        w.depth(true).wireBox(box, AiWorld.argb(C1, 1.0F));
        w.depth(false);
    }

    private static void block(Ui6World w, Vec3 cam, BlockPos p, int rgb, float fill) {
        AABB box = new AABB(p).move(-cam.x, -cam.y, -cam.z).inflate(0.016);
        w.depth(false).box(box, AiWorld.argb(rgb, fill));
        w.lineWidth(3.5F).wireBox(box, AiWorld.argb(rgb, 1.0F));
    }

    /** The tag over the block looked at, or over the whole selection. */
    static void labels(Ui6Canvas c, AiWorld.Projector p) {
        if (stage == Stage.DONE) {
            JobSpec.Area area = area();
            if (area == null) {
                return;
            }

            BlockPos a = area.corner1();
            BlockPos b = area.corner2();
            float[] at = p.at((a.getX() + b.getX() + 1) / 2.0, Math.max(a.getY(), b.getY()) + 1.9, (a.getZ() + b.getZ() + 1) / 2.0);
            if (at != null) {
                sized(c, at[0], Math.max(8.0F, Math.min(p.height() - 240.0F, at[1] - 44.0F)), C1, size(a, b), toClear(area));
            }

            return;
        }

        BlockPos at = looked;
        if (at == null || stage == Stage.OFF) {
            return;
        }

        float[] top = p.at(at, 1.0);
        if (top != null) {
            boolean first = stage == Stage.CORNER1;
            // over the block, and never on the crosshair
            float y = Math.max(8.0F, Math.min(top[1] - 44.0F, p.height() / 2.0F - 88.0F));
            sized(c, top[0], y, first ? C1 : C2, corner(first), AiWords.coords(at));
        }
    }

    /** Boards P1 to P3's tag: 34 high, a square in the corner's colour, a name and a dimmer value. */
    private static void sized(Ui6Canvas c, float x, float y, int rgb, String name, String value) {
        HudUx.Font font = HudUx.LIGHT18;
        float w = 12.0F + 10.0F + 8.0F + HudUx.advance(font, name) + 8.0F + HudUx.advance(font, value) + 12.0F;
        float bx = x - w / 2.0F;
        c.rect(bx, y, w, 34.0F, 0xDB242424);
        c.rect(bx + 12.0F, y + 12.0F, 10.0F, 10.0F, 0xFF000000 | rgb);
        float ty = y + (34.0F - HudUx.height(font)) / 2.0F;
        HudUx.text(font, bx + 30.0F, ty, name, 0xFFFFFFFF);
        HudUx.text(font, bx + 38.0F + HudUx.advance(font, name), ty, value, HudLook.alpha(0xFFFFFF, 0.65F));
    }

    private static String corner(boolean first) {
        return first ? t("ai.area.corner1", "Corner 1") : t("ai.area.corner2", "Corner 2");
    }

    private static String size(BlockPos a, BlockPos b) {
        return t("ai.area.label", "{0} × {1} × {2}", Math.abs(a.getX() - b.getX()) + 1, Math.abs(a.getY() - b.getY()) + 1,
                Math.abs(a.getZ() - b.getZ()) + 1);
    }

    private static String toClear(JobSpec.Area area) {
        return AiWords.blocksToClear(count(area).blocks());
    }

    // ------------------------------------------------------------------------------------------------ the bar

    /** What the bar says now. */
    private record Bar(int square, String title, String value, List<String[]> keys, int width) {
    }

    private static Bar bar() {
        List<String[]> keys = new ArrayList<>();
        if (stage == Stage.DONE) {
            JobSpec.Area area = area();
            long blocks = area == null ? 0 : count(area).blocks();
            if (blocks > 0) {
                keys.add(new String[]{"Enter", t("ai.area.start", "Start")});
                keys.add(new String[]{"Shift Enter", t("ai.preview.queue", "Queue")});
            }

            keys.add(new String[]{t("ai.pick.right", "Right click"), t("ai.pick.again", "Pick again")});
            keys.add(new String[]{"Esc", t("ai.pick.options", "Options")});
            String value = area == null || blocks == 0 ? t("ai.pick.nothing", "Nothing to clear here")
                    : AiHudWords.join(blocks == 1 ? t("ai.pick.block", "1 block") : t("ai.area.blocks", "{0} blocks", AiWords.num(blocks)),
                    AiWords.roughly(count(area).etaTicks()));
            return new Bar(0, t("ai.pick.clear", "Clear area"), value, keys, 1080);
        }

        boolean first = stage == Stage.CORNER1;
        BlockPos other = first ? corner2 : corner1;
        keys.add(new String[]{t("ai.pick.click", "Click"), t("ai.pick.select", "Select")});
        if (!first && other != null) {
            keys.add(new String[]{t("ai.pick.right", "Right click"), t("ai.pick.corner1_again", "Corner 1 again")});
        }

        keys.add(new String[]{"Esc", t("ai.pick.back", "Back")});
        BlockPos at = looked;
        Minecraft mc = Minecraft.getInstance();
        String value;
        if (at == null || mc.level == null) {
            value = t("ai.pick.look", "Look at a block");
        } else if (other != null) {
            long volume = (Math.abs(at.getX() - other.getX()) + 1L) * (Math.abs(at.getY() - other.getY()) + 1L) * (Math.abs(at.getZ() - other.getZ()) + 1L);
            value = AiHudWords.join(size(at, other), volume == 1 ? t("ai.pick.block", "1 block") : t("ai.area.blocks", "{0} blocks", AiWords.num(volume)));
        } else {
            value = mc.level.getBlockState(at).getBlock().getName().getString();
        }

        return new Bar(0xFF000000 | (first ? C1 : C2), first ? t("ai.pick.pick1", "Pick corner 1") : t("ai.pick.pick2", "Pick corner 2"),
                value, keys, other == null ? 640 : 940);
    }

    /** As wide as its board; wider only when a language's words need it. */
    private static int width(Bar bar) {
        float words = 18.0F + (bar.square != 0 ? 24.0F : 0.0F) + HudUx.advance(HudUx.LIGHT18, bar.title) + 12.0F + 150.0F + 24.0F
                + AiHudBars.Preview.keysWidth(bar.keys) + 18.0F;
        return Math.max(bar.width, Math.round(words));
    }

    @Override
    public String id() {
        return "ai.pick";
    }

    @Override
    public Anchor defaultAnchor() {
        return Anchor.BOTTOM_CENTER;
    }

    @Override
    public int defaultOffsetY() {
        return 134;
    }

    @Override
    public Size size() {
        return new Size(stage == Stage.OFF ? 640 : width(bar()), H);
    }

    @Override
    public boolean isVisible() {
        return stage != Stage.OFF && Minecraft.getInstance().gui.screen() == null;
    }

    @Override
    public void renderPreview(float partialTicks) {
        // nothing to show in the editor outside a pick
    }

    @Override
    public void render(float partialTicks) {
        if (stage == Stage.OFF || HudState.isHudHidden()) {
            return;
        }

        Bar bar = bar();
        int w = width(bar);
        HudUx.frame(() -> {
            Ui6Canvas c = HudUx.canvas();
            HudLook.softShadow(c, 0.0F, 0.0F, w, H, 12.0F, 0.8F);
            c.rect(0.0F, 0.0F, w, H, 0xE0242424);
            HudUx.Font font = HudUx.LIGHT18;
            float ty = (H - HudUx.height(font)) / 2.0F;
            float x = 18.0F;
            if (bar.square != 0) {
                c.rect(x, (H - 12.0F) / 2.0F, 12.0F, 12.0F, bar.square);
                x += 24.0F;
            }

            HudUx.text(font, x, ty, bar.title, 0xFFFFFFFF);
            x += HudUx.advance(font, bar.title) + 12.0F;
            float kx = w - 18.0F - AiHudBars.Preview.keysWidth(bar.keys);
            HudUx.textFit(font, x, ty, bar.value, (int) (kx - x - 20.0F), HudLook.alpha(0xFFFFFF, 0.65F));
            for (String[] k : bar.keys) {
                kx += AiHudCard.keycap(c, kx, (H - 22) / 2.0F, k[0]) + 6.0F;
                HudUx.text(font, kx, ty, k[1], 0xFFFFFFFF);
                kx += HudUx.advance(font, k[1]) + 12.0F;
            }
        });
    }
}
