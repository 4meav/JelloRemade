package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.mentalfrostbyte.jello.gui.host.GLFW;

import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/** The two bars Jello AI puts on the HUD besides its card: the guide box (board 26) and the preview bar (board 25). */
public final class AiHudBars {
    private AiHudBars() {
    }

    /**
     * {@code ai.guide}: while Jello AI only guides (Jello Legit where the rules ban bots, or "Guide me" after it got stuck),
     * an arrow the way to walk, where to and how far, at the top centre; under it the server the guide is for.
     */
    public static final class Guide implements SigmaHudElement {
        private static final int W = 300;
        private static final int BOX = 56;

        @Override
        public String id() {
            return "ai.guide";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.TOP_CENTER;
        }

        @Override
        public int defaultOffsetY() {
            return 64;
        }

        @Override
        public Size size() {
            return new Size(W, BOX + 10 + 28);
        }

        @Override
        public boolean isVisible() {
            // the Trip strip has the same under the compass (the arrow, the place, the distance), where this box would sit on it
            return target() != null && !AiTripStrip.shows();
        }

        /** The point the arrow turns to: a few blocks ahead on the guide line, else the goal. */
        private static @Nullable BlockPos target() {
            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            if (s.phase() != AiStatus.Phase.GUIDING || s.job() instanceof JobSpec.Farm) {
                return null; // a guided farm is all marks: there is no place to walk to
            }

            RouteView route = ai.route();
            List<BlockPos> path = route.path();
            if (!path.isEmpty()) {
                return path.get(Math.min(path.size() - 1, Math.max(0, route.index()) + 8));
            }

            return route.goal();
        }

        /** Degrees to turn clockwise from the view to walk the guide line, or NaN while nothing guides. */
        static float way() {
            BlockPos aim = target();
            Minecraft mc = Minecraft.getInstance();
            return aim == null || mc.player == null ? Float.NaN
                    : relativeYaw(mc.gameRenderer.mainCamera().position(), aim, mc.gameRenderer.mainCamera().yRot());
        }

        @Override
        public void render(float partialTicks) {
            float way = way();
            Minecraft mc = Minecraft.getInstance();
            if (Float.isNaN(way) || mc.player == null || HudState.isPlayerListShown()) {
                return; // the player list (Tab) covers this spot
            }

            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            BlockPos goal = ai.route().goal();
            double left = s.distanceLeft() >= 0 ? s.distanceLeft() : goal != null ? Math.sqrt(mc.player.blockPosition().distSqr(goal)) : -1;
            String place = s.job() != null ? s.job().label() : "";
            String far = left >= 0 ? AiWords.distance(left) : "";
            Permission walk = ai.permission(Permission.Activity.WALK);
            String server = walk.value() == Permission.Value.GUIDE_ONLY
                    ? (walk.server() != null ? walk.server() + " · " : "") + t("ai.guide.only", "guide only") : "";
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                HudLook.softShadow(c, 0.0F, 0.0F, W, BOX, 10.0F, 0.6F);
                c.rect(0.0F, 0.0F, W, BOX, 0xD1242424);
                HudUx.Font font = HudUx.LIGHT20;
                // a long name gives way to the distance, which always shows
                String tail = place.isEmpty() || far.isEmpty() ? far : " · " + far;
                float room = W - 2 * 16.0F - 28.0F - 12.0F - HudUx.advance(font, tail);
                float nw = Math.min(HudUx.advance(font, place), room);
                float gx = (W - (28.0F + 12.0F + nw + HudUx.advance(font, tail))) / 2.0F;
                float ty = (BOX - HudUx.height(font)) / 2.0F;
                arrow(c, gx + 14.0F, BOX / 2.0F, 28.0F, way);
                HudUx.textFit(font, gx + 40.0F, ty, place, (int) Math.ceil(nw), 0xFFFFFFFF);
                HudUx.text(font, gx + 40.0F + nw, ty, tail, 0xFFFFFFFF);
                if (!server.isEmpty()) {
                    HudUx.Font small = HudUx.LIGHT14;
                    float sw = 14.0F + 8.0F + HudUx.advance(small, server);
                    float sx = (W - sw) / 2.0F;
                    float sy = BOX + 10.0F + (28.0F - 14.0F) / 2.0F;
                    AiIcon.LOCK.draw(c, sx, sy, 14.0F, HudLook.alpha(0xFFFFFF, 0.85F));
                    HudUx.text(small, sx + 22.0F, BOX + 10.0F + (28.0F - HudUx.height(small)) / 2.0F, server, HudLook.alpha(0xFFFFFF, 0.85F));
                }
            });
        }

        /** The navigation arrow, {@code size} across, turned {@code degrees} clockwise from straight up. */
        static void arrow(Ui6Canvas c, float cx, float cy, float size, float degrees) {
            float k = size / 24.0F;
            float[] shape = {0.0F, -9.0F, 7.0F, 8.0F, 0.0F, 4.0F, -7.0F, 8.0F};
            float cos = (float) Math.cos(Math.toRadians(degrees));
            float sin = (float) Math.sin(Math.toRadians(degrees));
            float[] at = new float[shape.length];
            for (int i = 0; i < shape.length; i += 2) {
                float x = shape[i] * k;
                float y = shape[i + 1] * k;
                at[i] = cx + x * cos - y * sin;
                at[i + 1] = cy + x * sin + y * cos;
            }

            c.triangle(at[0], at[1], at[2], at[3], at[4], at[5], 0.0F, 0xFFFFFFFF);
            c.triangle(at[0], at[1], at[4], at[5], at[6], at[7], 0.0F, 0xFFFFFFFF);
        }

        /** Degrees to turn clockwise from the view direction to face {@code goal}; 0 = straight ahead. */
        static float relativeYaw(Vec3 eye, BlockPos goal, float viewYaw) {
            double dx = goal.getX() + 0.5 - eye.x;
            double dz = goal.getZ() + 0.5 - eye.z;
            float goalYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            return Mth.wrapDegrees(goalYaw - viewYaw);
        }
    }

    /**
     * {@code ai.preview}: a route previewed in the world with no screen open, its numbers and keys: Enter goes, Shift
     * Enter queues, Esc drops the preview (board 25).
     */
    public static final class Preview implements SigmaHudElement {
        private static final int W = 800;
        private static final int H = 62;
        private static final com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiFarmField FIELD =
                new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiFarmField();

        @Override
        public String id() {
            return "ai.preview";
        }

        @Override
        public Anchor defaultAnchor() {
            return Anchor.BOTTOM_CENTER;
        }

        @Override
        public int defaultOffsetY() {
            return 138;
        }

        @Override
        public Size size() {
            return new Size(W, H);
        }

        @Override
        public boolean isVisible() {
            return showing();
        }

        static boolean showing() {
            RouteView preview = JelloAi.get().previewRoute();
            if (JelloAi.get().previewSpec() instanceof JobSpec.Area) {
                return false; // AiAreaPick shows it, with its own bar
            }

            return preview.state() != RouteView.State.NONE && Minecraft.getInstance().gui.screen() == null;
        }

        @Override
        public void render(float partialTicks) {
            if (JelloAi.get().previewSpec() instanceof JobSpec.Fly fly) {
                this.renderFlight(fly, JelloAi.get().previewRoute());
                return;
            }

            if (JelloAi.get().previewSpec() instanceof JobSpec.Farm farm) {
                this.renderFarm(farm);
                return;
            }

            RouteView preview = JelloAi.get().previewRoute();
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                HudLook.softShadow(c, 0.0F, 0.0F, W, H, 12.0F, 0.8F);
                c.rect(0.0F, 0.0F, W, H, 0xED242424);
                HudUx.Font font = HudUx.LIGHT18;
                float ty = (H - HudUx.height(font)) / 2.0F;
                float x = 18.0F;
                x = piece(font, x, ty, t("ai.preview.title", "Preview"), 0xFFFFFFFF);
                int dim = HudLook.alpha(0xFFFFFF, 0.65F);
                switch (preview.state()) {
                    case PLANNING -> piece(font, x, ty, t("ai.preview.planning", "Planning the route…"), dim);
                    case FAILED -> piece(font, x, ty, preview.failure() != null ? preview.failure() : t("ai.preview.failed", "No way found"),
                            AiHudCard.RED);
                    default -> {
                        String numbers = AiHudWords.join(preview.distance() >= 0 ? AiWords.distance(preview.distance()) : "",
                                preview.etaTicks() >= 0 ? AiWords.eta(preview.etaTicks()) : "");
                        if (!numbers.isEmpty()) {
                            x = piece(font, x, ty, numbers + " ·", dim);
                        }

                        x = piece(font, x, ty, t("ai.card.to_place", "{0} to place", preview.toPlace().size()), AiHudCard.GREEN);
                        x = piece(font, x, ty, "·", dim);
                        piece(font, x, ty, t("ai.card.to_break", "{0} to break", preview.toBreak().size()), AiHudCard.RED);
                    }
                }

                List<String[]> keys = preview.state() == RouteView.State.READY
                        ? List.<String[]>of(new String[]{"Enter", t("ai.preview.go", "Go")}, new String[]{"Shift Enter", t("ai.preview.queue", "Queue")},
                        new String[]{"Esc", t("ai.preview.cancel", "Cancel")})
                        : List.<String[]>of(new String[]{"Esc", t("ai.preview.cancel", "Cancel")});
                float kw = keysWidth(keys);
                float kx = W - 18.0F - kw;
                for (String[] k : keys) {
                    kx += AiHudCard.keycap(c, kx, (H - 22) / 2.0F, k[0]) + 6.0F;
                    HudUx.text(font, kx, ty, k[1], 0xFFFFFFFF);
                    kx += HudUx.advance(font, k[1]) + 12.0F;
                }
            });
        }

        /** "Preview · Fly to Village · 0:30 in the air · ~2 rockets", Enter Fly there, Shift Enter Queue, Esc Cancel. */
        private void renderFlight(JobSpec.Fly fly, RouteView preview) {
            FlightEstimate e = ElytraFlight.get().estimate(fly.pos(), fly.yKnown(), fly.dimension(), fly.takeOff());
            boolean ready = preview.state() == RouteView.State.READY && e.canFly();
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                HudLook.softShadow(c, 0.0F, 0.0F, W, H, 12.0F, 0.8F);
                c.rect(0.0F, 0.0F, W, H, 0xED242424);
                HudUx.Font font = HudUx.LIGHT18;
                float ty = (H - HudUx.height(font)) / 2.0F;
                float x = 18.0F;
                x = piece(font, x, ty, t("ai.preview.title", "Preview"), 0xFFFFFFFF);
                int dim = HudLook.alpha(0xFFFFFF, 0.65F);
                x = piece(font, x, ty, t("ai.spot.fly_to", "Fly to {0}", fly.label()) + " ·", 0xFFFFFFFF);
                String why = e.refusal();
                if (why != null) {
                    piece(font, x, ty, why, AiHudCard.RED);
                } else {
                    String air = t("ai.preview.in_air", "{0} in the air · ~{1} rockets", AiWords.clock(e.airSeconds() * 1000L), e.rocketsNeeded());
                    piece(font, x, ty, fly.takeOff() == ElytraFlight.TakeOff.HIGH_SPOT_FIRST
                            ? air + " · " + t("ai.detail.fly_high", "from a high spot") : air, dim);
                }

                List<String[]> keys = ready
                        ? List.<String[]>of(new String[]{"Enter", t("ai.goto.fly_there", "Fly there")},
                        new String[]{"Shift Enter", t("ai.preview.queue", "Queue")}, new String[]{"Esc", t("ai.preview.cancel", "Cancel")})
                        : List.<String[]>of(new String[]{"Esc", t("ai.preview.cancel", "Cancel")});
                float kw = keysWidth(keys);
                float kx = W - 18.0F - kw;
                for (String[] k : keys) {
                    kx += AiHudCard.keycap(c, kx, (H - 22) / 2.0F, k[0]) + 6.0F;
                    HudUx.text(font, kx, ty, k[1], 0xFFFFFFFF);
                    kx += HudUx.advance(font, k[1]) + 12.0F;
                }
            });
        }

        /** "Preview · Farm all crops · 156 ripe · 87 growing", Enter Start farming, Shift Enter Queue, Esc Cancel. */
        private void renderFarm(JobSpec.Farm farm) {
            com.mentalfrostbyte.jello.ai.farm.FarmScan scan = FIELD.look(farm.corner1(), farm.corner2()).scan();
            int ripe = 0;
            int growing = 0;
            for (java.util.Map.Entry<JobSpec.Crop, com.mentalfrostbyte.jello.ai.farm.FarmScan.Counts> e : scan.counts().entrySet()) {
                if (farm.farms(e.getKey())) {
                    ripe += e.getValue().ripe();
                    growing += e.getValue().growing();
                }
            }

            String counts = t("ai.farming.ripe", "{0} ripe", AiWords.num(ripe)) + " · " + t("ai.farming.n_growing", "{0} growing", AiWords.num(growing));
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                HudLook.softShadow(c, 0.0F, 0.0F, W, H, 12.0F, 0.8F);
                c.rect(0.0F, 0.0F, W, H, 0xED242424);
                HudUx.Font font = HudUx.LIGHT18;
                float ty = (H - HudUx.height(font)) / 2.0F;
                List<String[]> keys = List.<String[]>of(new String[]{"Enter", t("ai.farming.start", "Start farming")},
                        new String[]{"Shift Enter", t("ai.preview.queue", "Queue")}, new String[]{"Esc", t("ai.preview.cancel", "Cancel")});
                float kx = W - 18.0F - keysWidth(keys);
                float x = piece(font, 18.0F, ty, t("ai.preview.title", "Preview"), 0xFFFFFFFF);
                String name = AiWords.jobName(farm);
                if (x + HudUx.advance(font, name + " ·") + 14.0F + HudUx.advance(font, counts) + 14.0F <= kx) { // else the counts alone
                    x = piece(font, x, ty, name + " ·", 0xFFFFFFFF);
                }

                piece(font, x, ty, counts, HudLook.alpha(0xFFFFFF, 0.65F));
                for (String[] k : keys) {
                    kx += AiHudCard.keycap(c, kx, (H - 22) / 2.0F, k[0]) + 6.0F;
                    HudUx.text(font, kx, ty, k[1], 0xFFFFFFFF);
                    kx += HudUx.advance(font, k[1]) + 12.0F;
                }
            });
        }

        private static float piece(HudUx.Font font, float x, float y, String text, int color) {
            HudUx.text(font, x, y, text, color);
            return x + HudUx.advance(font, text) + 14.0F;
        }

        static float keysWidth(List<String[]> keys) {
            float w = 0.0F;
            for (String[] k : keys) {
                w += Math.max(22.0F, HudUx.width(HudUx.LIGHT12, k[0]) + 12.0F) + 6.0F + HudUx.advance(HudUx.LIGHT18, k[1]) + 12.0F;
            }

            return w - 12.0F;
        }

        /** Enter, Shift Enter and Esc with no screen open while a preview shows; true when taken. */
        static boolean key(int key) {
            if (!showing()) {
                return false;
            }

            JelloAi ai = JelloAi.get();
            RouteView.State state = ai.previewRoute().state();
            switch (key) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                    if (state == RouteView.State.READY) {
                        if (Minecraft.getInstance().hasShiftDown()) {
                            AiActions.handle(ai::queuePreview);
                        } else {
                            AiActions.handle(ai::goPreview);
                        }
                    }

                    return true;
                }
                case GLFW.GLFW_KEY_ESCAPE -> {
                    ai.cancelPreview();
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }
    }
}
