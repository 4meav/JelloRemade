package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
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
     * which way to walk and how far, at the top centre; under it the server the guide is for.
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
            // the Trip strip says the same under the compass (the next turn, guide only), where this box would sit on it
            return target() != null && !AiTripStrip.shows();
        }

        /** The point the arrow turns to: a few blocks ahead on the guide line, else the goal. */
        private static @Nullable BlockPos target() {
            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            if (s.phase() != AiStatus.Phase.GUIDING) {
                return null;
            }

            RouteView route = ai.route();
            List<BlockPos> path = route.path();
            if (!path.isEmpty()) {
                return path.get(Math.min(path.size() - 1, Math.max(0, route.index()) + 8));
            }

            return route.goal();
        }

        @Override
        public void render(float partialTicks) {
            BlockPos aim = target();
            Minecraft mc = Minecraft.getInstance();
            if (aim == null || mc.player == null) {
                return;
            }

            JelloAi ai = JelloAi.get();
            AiStatus s = ai.status();
            Vec3 eye = mc.gameRenderer.mainCamera().position();
            float relative = relativeYaw(eye, aim, mc.gameRenderer.mainCamera().yRot());
            BlockPos goal = ai.route().goal();
            double left = s.distanceLeft() >= 0 ? s.distanceLeft() : goal != null ? Math.sqrt(mc.player.blockPosition().distSqr(goal)) : -1;
            String said = left >= 0 ? AiHudWords.turn(relative) + " · " + AiWords.distance(left) : AiHudWords.turn(relative);
            RouteView view = ai.route();
            if (view.path().size() > 1) {
                // round 2: the next turn worked out from the path, "Bear left in 19 m"
                AiRoute route = AiRoute.of(view);
                int index = Math.max(0, Math.min(view.index(), view.path().size() - 1));
                AiRoute.Move turn = AiWaymarks.nextTurn(route, index);
                double to = turn != null ? route.along(turn.node()) - AiWorld.progress(route, index, mc.player.position(), false) : -1;
                if (turn != null && to >= 0 && to < 300) {
                    said = t("ai.guide.in", "{0} in {1}", turn.words(), AiWords.distance(to));
                }
            }

            String words = said;
            Permission walk = ai.permission(Permission.Activity.WALK);
            String server = walk.value() == Permission.Value.GUIDE_ONLY
                    ? (walk.server() != null ? walk.server() + " · " : "") + t("ai.guide.only", "guide only") : "";
            HudUx.frame(() -> {
                Ui6Canvas c = HudUx.canvas();
                HudLook.softShadow(c, 0.0F, 0.0F, W, BOX, 10.0F, 0.6F);
                c.rect(0.0F, 0.0F, W, BOX, 0xD1242424);
                HudUx.Font font = HudUx.LIGHT20;
                float tw = HudUx.advance(font, words);
                float gx = (W - (28.0F + 12.0F + tw)) / 2.0F;
                arrow(c, gx + 14.0F, BOX / 2.0F, relative);
                HudUx.text(font, gx + 40.0F, (BOX - HudUx.height(font)) / 2.0F, words, 0xFFFFFFFF);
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

        /** The navigation arrow, 28 across, turned {@code degrees} clockwise from straight up. */
        private static void arrow(Ui6Canvas c, float cx, float cy, float degrees) {
            float k = 28.0F / 24.0F;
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

        /** A flight shown in the world from Go to's Fly there (ElytraFlight.preview), while no walk is previewed. */
        private record Flight(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
        }

        private static @Nullable Flight flight;

        /** Go to's Fly there showed this flight in the world: the bar offers Enter to fly it, Esc to end it. */
        public static void showFlight(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
            flight = new Flight(pos, yKnown, dim, label);
        }

        /** The flight preview this bar is for, or null (none, or it ended: a flight started, a world change). */
        private static @Nullable Flight flight() {
            if (flight != null && !ElytraFlight.get().previewing()) {
                flight = null;
            }

            return JelloAi.get().previewRoute().state() == RouteView.State.NONE ? flight : null;
        }

        static boolean showing() {
            RouteView preview = JelloAi.get().previewRoute();
            return (preview.state() != RouteView.State.NONE || flight() != null) && Minecraft.getInstance().gui.screen() == null;
        }

        @Override
        public void render(float partialTicks) {
            Flight fly = flight();
            if (fly != null) {
                this.renderFlight(fly);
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

        /** "Preview · Fly to Village · 0:18 in the air · ~2 rockets", Enter Fly there, Esc Cancel. */
        private void renderFlight(Flight fly) {
            FlightEstimate e = ElytraFlight.get().estimate(fly.pos(), fly.yKnown(), fly.dim(), ElytraFlight.TakeOff.FROM_HERE);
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
                    piece(font, x, ty, t("ai.preview.in_air", "{0} in the air · ~{1} rockets", AiWords.clock(e.airSeconds() * 1000L),
                            e.rocketsNeeded()), dim);
                }

                List<String[]> keys = e.canFly()
                        ? List.<String[]>of(new String[]{"Enter", t("ai.goto.fly_there", "Fly there")}, new String[]{"Esc", t("ai.preview.cancel", "Cancel")})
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

        private static float piece(HudUx.Font font, float x, float y, String text, int color) {
            HudUx.text(font, x, y, text, color);
            return x + HudUx.advance(font, text) + 14.0F;
        }

        private static float keysWidth(List<String[]> keys) {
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

            Flight fly = flight();
            if (fly != null) {
                switch (key) {
                    case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                        StartResult r = ElytraFlight.get().flyTo(fly.pos(), fly.yKnown(), fly.dim(), fly.label());
                        if (r.accepted()) {
                            AiToasts.flightStarted(fly.label());
                            flight = null; // the flight ends its own preview
                        }

                        return true;
                    }
                    case GLFW.GLFW_KEY_ESCAPE -> {
                        ElytraFlight.get().cancelPreview();
                        flight = null;
                        return true;
                    }
                    default -> {
                        return false;
                    }
                }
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
