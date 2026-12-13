package com.mentalfrostbyte.jello.module.impl.render.beacons;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world half of {@link Beacons}, run in the shared world pass ({@link UxRender#onWorldPass}): every beam in one
 * batched quad draw plus one triangle draw for the ground glows, depth tested against the level. It also reads this
 * frame's matrices once, projects each beam's tag anchor for {@link BeaconHud} and finds the beam you look at.
 * <p>A beam is two camera-facing strips fading to clear at the top: a bright core (alpha blended, whitened in the
 * middle) and a soft glow six times as wide added on top as light, plus an added glow disc on the ground. The core is
 * 0.16 blocks wide plus 0.005 per block of distance (about 6 px at 34 m and 4 px at 400 m on a 900 px tall window) and
 * fades to 55% by 600 blocks. Beams past 1.5 render distances are drawn scaled toward the camera along their line of
 * sight, which looks the same but stays inside the far plane. Three draws in all: cores, glows, ground glows.
 */
final class BeaconWorld {
    /** How tall a beam is (blocks), and where its tag sits: 2.5 blocks plus a tenth of the distance up. */
    static final double HEIGHT = 256.0;
    private static final int SEGMENTS = 16;
    private static final float[] COS = new float[SEGMENTS + 1];
    private static final float[] SIN = new float[SEGMENTS + 1];
    /** A beam within this many degrees of the crosshair (plus its half width) is looked at. */
    private static final double LOOK_DEGREES = 3.0;

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            COS[i] = (float) Math.cos(Math.PI * 2 * i / SEGMENTS);
            SIN[i] = (float) Math.sin(Math.PI * 2 * i / SEGMENTS);
        }
    }

    /** This frame's world matrices (GL column-major) and screen size in Sigma units. */
    private static final float[] MV = new float[16];
    private static final float[] PR = new float[16];
    static float screenW;
    static float screenH;
    /** Set by a world pass that drew beams, cleared by the HUD pass that used them. */
    static boolean frameReady;

    // project() results
    private static float outX;
    private static float outY;
    private static boolean outFront;
    private static float outDirX;
    private static float outDirY;

    private BeaconWorld() {
    }

    static void draw(Beacons module) {
        Minecraft mc = Minecraft.getInstance();
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, MV);
        GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, PR);
        screenW = SigmaFrame.getWindowWidth();
        screenH = SigmaFrame.getWindowHeight();
        Vec3 cam = UxRender.camera();
        double renderBlocks = mc.options.getEffectiveRenderDistance() * 16.0;
        double hideWithin = module.hideWithin();
        double max = module.maxDistance();
        if (module.renderDistanceOnly()) {
            max = Math.min(max, renderBlocks);
        }

        int visible = 0;
        for (int i = 0; i < module.count; i++) {
            Beam beam = module.beams[i];
            beam.dx = beam.x - cam.x;
            beam.dy = beam.y - cam.y;
            beam.dz = beam.z - cam.z;
            beam.flat = Math.sqrt(beam.dx * beam.dx + beam.dz * beam.dz);
            beam.dist = Math.sqrt(beam.flat * beam.flat + beam.dy * beam.dy);
            float near = smoothstep(hideWithin, hideWithin + 4.0, beam.flat);
            float far = 1.0F - smoothstep(max * 0.9, max, beam.dist);
            beam.alpha = beam.dist > max ? 0.0F : near * far;
            beam.width = (float) (0.16 + beam.dist * 0.005);
            beam.onScreen = false;
            if (beam.alpha <= 0.0F) {
                continue;
            }
            visible++;
            project(beam.dx, beam.dy + Math.min(HEIGHT * 0.6, 2.5 + beam.dist * 0.1), beam.dz);
            beam.sx = outX;
            beam.sy = outY;
            beam.onScreen = outFront && outX >= 0 && outX <= screenW && outY >= 0 && outY <= screenH;
            beam.dirX = outDirX;
            beam.dirY = outDirY;
        }
        module.updateLook(visible == 0 ? null : looked(module));
        frameReady = true;
        if (visible == 0) {
            return;
        }

        double clamp = renderBlocks * 1.5;
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(false);
        GL11.glShadeModel(GL11.GL_SMOOTH);

        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < module.count; i++) {
            Beam beam = module.beams[i];
            if (beam.alpha > 0.0F) {
                strips(beam, beam.dist > clamp ? clamp / beam.dist : 1.0, false);
            }
        }
        GL11.glEnd();

        // glows add light
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int i = 0; i < module.count; i++) {
            Beam beam = module.beams[i];
            if (beam.alpha > 0.0F) {
                strips(beam, beam.dist > clamp ? clamp / beam.dist : 1.0, true);
            }
        }
        GL11.glEnd();

        GL11.glBegin(GL11.GL_TRIANGLES);
        for (int i = 0; i < module.count; i++) {
            Beam beam = module.beams[i];
            if (beam.alpha > 0.0F) {
                groundGlow(beam, beam.dist > clamp ? clamp / beam.dist : 1.0);
            }
        }
        GL11.glEnd();

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDepthMask(true);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** The core or the glow strip of one beam, {@code s} = scale toward the camera. */
    private static void strips(Beam beam, double s, boolean glowStrip) {
        double bx = beam.dx * s, by = beam.dy * s, bz = beam.dz * s;
        // the strips face the camera: across = horizontal, perpendicular to the line of sight
        double px, pz;
        if (beam.flat > 1.0E-3) {
            px = -beam.dz / beam.flat;
            pz = beam.dx / beam.flat;
        } else {
            px = MV[0];
            pz = MV[8];
        }
        float fade = beam.alpha * (1.0F - 0.45F * smoothstep(16.0, 600.0, beam.dist));
        double mid = by + HEIGHT * 0.4 * s, top = by + HEIGHT * s;
        if (glowStrip) {
            strip(beam, bx, bz, px, pz, beam.width * 3.0 * s, by, mid, top, 0.0F, 0.0F, 0.32F * fade);
        } else {
            strip(beam, bx, bz, px, pz, beam.width * 0.5 * s, by, mid, top, 0.45F, 0.6F * fade, 0.95F * fade);
        }
    }

    /**
     * Two quads across (edge, centre, edge) by two rows up (base, 40%, top): {@code edgeAlpha} at the sides,
     * {@code centreAlpha} in the middle, mixed {@code whiten} toward white there; clear at the top.
     */
    private static void strip(Beam beam, double bx, double bz, double px, double pz, double half, double y0, double y1,
                              double y2, float whiten, float edgeAlpha, float centreAlpha) {
        double lx = bx - px * half, lz = bz - pz * half, rx = bx + px * half, rz = bz + pz * half;
        // bottom row to 40%
        quad(beam, lx, lz, bx, bz, y0, y1, whiten, edgeAlpha, centreAlpha, 1.0F, 0.85F);
        quad(beam, bx, bz, rx, rz, y0, y1, whiten, centreAlpha, edgeAlpha, 1.0F, 0.85F, true);
        // 40% to the top
        quad(beam, lx, lz, bx, bz, y1, y2, whiten, edgeAlpha, centreAlpha, 0.85F, 0.0F);
        quad(beam, bx, bz, rx, rz, y1, y2, whiten, centreAlpha, edgeAlpha, 0.85F, 0.0F, true);
    }

    private static void quad(Beam beam, double ax, double az, double bx, double bz, double y0, double y1, float whiten,
                             float alphaA, float alphaB, float bottom, float top) {
        quad(beam, ax, az, bx, bz, y0, y1, whiten, alphaA, alphaB, bottom, top, false);
    }

    /** One quad from column a to column b; the centre column (b, or a when {@code centreFirst}) is whitened. */
    private static void quad(Beam beam, double ax, double az, double bx, double bz, double y0, double y1, float whiten,
                             float alphaA, float alphaB, float bottom, float top, boolean centreFirst) {
        float wa = centreFirst ? whiten : 0.0F, wb = centreFirst ? 0.0F : whiten;
        vertex(beam, wa, alphaA * bottom, ax, y0, az);
        vertex(beam, wb, alphaB * bottom, bx, y0, bz);
        vertex(beam, wb, alphaB * top, bx, y1, bz);
        vertex(beam, wa, alphaA * top, ax, y1, az);
    }

    /** A soft disc of the beam's colour on the ground around its base. */
    private static void groundGlow(Beam beam, double s) {
        double cx = beam.dx * s, cy = (beam.dy + 0.03) * s, cz = beam.dz * s;
        double radius = Math.max(1.0, beam.width * 4.0) * s;
        float a = 0.55F * beam.alpha;
        for (int i = 0; i < SEGMENTS; i++) {
            vertex(beam, 0.3F, a, cx, cy, cz);
            vertex(beam, 0.0F, 0.0F, cx + COS[i] * radius, cy, cz + SIN[i] * radius);
            vertex(beam, 0.0F, 0.0F, cx + COS[i + 1] * radius, cy, cz + SIN[i + 1] * radius);
        }
    }

    private static void vertex(Beam beam, float whiten, float alpha, double x, double y, double z) {
        GL11.glColor4f(beam.red + (1.0F - beam.red) * whiten, beam.green + (1.0F - beam.green) * whiten,
                beam.blue + (1.0F - beam.blue) * whiten, alpha);
        GL11.glVertex3d(x, y, z);
    }

    // ---- looking ----

    /**
     * The beam nearest the crosshair within {@link #LOOK_DEGREES} plus its half width (more for the beam already
     * looked at), or null. The angle is to the closest point of the beam, base to top, so looking up the beam counts.
     */
    private static @Nullable Beam looked(Beacons module) {
        // camera forward, camera-relative world space: the view rotation's third row, negated
        double fx = -MV[2], fy = -MV[6], fz = -MV[10];
        Beam best = null;
        double bestAngle = Double.MAX_VALUE;
        for (int i = 0; i < module.count; i++) {
            Beam beam = module.beams[i];
            double ahead = fx * beam.dx + fz * beam.dz;
            if (beam.alpha < 0.25F || ahead <= 0.0 || beam.flat < 1.0E-3) {
                continue;
            }
            double h2 = beam.flat * beam.flat;
            double y = Math.max(beam.dy, Math.min(beam.dy + HEIGHT, fy * h2 / ahead));
            double cos = (ahead + fy * y) / Math.sqrt(h2 + y * y);
            double angle = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, cos))));
            double limit = LOOK_DEGREES + Math.toDegrees(Math.atan(beam.width * 0.5 / beam.flat));
            if (beam == module.cardBeam) {
                limit *= 1.7;
            }
            if (angle < limit && angle < bestAngle) {
                best = beam;
                bestAngle = angle;
            }
        }
        return best;
    }

    // ---- projection ----

    /**
     * Projects a camera-relative point with this frame's matrices into {@link #outX}/{@link #outY} (Sigma units) and
     * {@link #outFront}; {@link #outDirX}/{@link #outDirY} point from the screen centre toward it, also when it is
     * behind the camera.
     */
    private static void project(double x, double y, double z) {
        float vx = (float) (MV[0] * x + MV[4] * y + MV[8] * z + MV[12]);
        float vy = (float) (MV[1] * x + MV[5] * y + MV[9] * z + MV[13]);
        float vz = (float) (MV[2] * x + MV[6] * y + MV[10] * z + MV[14]);
        float vw = (float) (MV[3] * x + MV[7] * y + MV[11] * z + MV[15]);
        float cx = PR[0] * vx + PR[4] * vy + PR[8] * vz + PR[12] * vw;
        float cy = PR[1] * vx + PR[5] * vy + PR[9] * vz + PR[13] * vw;
        float cw = PR[3] * vx + PR[7] * vy + PR[11] * vz + PR[15] * vw;
        outDirX = vx * PR[0];
        outDirY = -vy * PR[5];
        outFront = cw > 1.0E-4F;
        if (outFront) {
            outX = (cx / cw * 0.5F + 0.5F) * screenW;
            outY = (0.5F - cy / cw * 0.5F) * screenH;
        } else {
            outX = -1.0F;
            outY = -1.0F;
        }
    }

    private static float smoothstep(double edge0, double edge1, double x) {
        if (edge1 <= edge0) {
            return x < edge0 ? 0.0F : 1.0F;
        }
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return (float) (t * t * (3.0 - 2.0 * t));
    }
}
