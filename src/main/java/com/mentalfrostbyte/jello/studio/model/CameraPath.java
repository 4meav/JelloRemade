package com.mentalfrostbyte.jello.studio.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Interpolates a camera path. Positions follow a Catmull-Rom (Hermite) spline through the keys, with tangents taken
 * over time so an uneven spacing does not overshoot; angles take the short way round; every segment is eased by its
 * first key's easing. Plain Java, no Minecraft types.
 */
public final class CameraPath {
	private CameraPath() {
	}

	public record Pose(double x, double y, double z, float yaw, float pitch, float roll, float fov, boolean focus,
					   double focusDistance, float aperture) {
	}

	public static double ease(String kind, double u) {
		u = Math.max(0.0, Math.min(1.0, u));
		return switch (kind == null ? "linear" : kind) {
			case "in" -> u * u;
			case "out" -> 1.0 - (1.0 - u) * (1.0 - u);
			case "outsoft" -> Math.sin(u * Math.PI / 2.0);
			case "inout" -> 0.5 - 0.5 * Math.cos(Math.PI * u);
			case "inout3" -> u < 0.5 ? 4.0 * u * u * u : 1.0 - Math.pow(-2.0 * u + 2.0, 3) / 2.0;
			default -> u;
		};
	}

	/** Yaws rewritten so each is within 180 degrees of the one before (no spinning the long way). */
	private static float[] unwrap(List<StudioProject.CameraKey> keys) {
		float[] yaws = new float[keys.size()];
		for (int i = 0; i < keys.size(); i++) {
			float yaw = keys.get(i).yaw;
			if (i > 0) {
				float delta = wrap(yaw - yaws[i - 1]);
				yaw = yaws[i - 1] + delta;
			}
			yaws[i] = yaw;
		}
		return yaws;
	}

	private static float wrap(float degrees) {
		float d = degrees % 360.0F;
		if (d > 180.0F) {
			d -= 360.0F;
		}
		if (d < -180.0F) {
			d += 360.0F;
		}
		return d;
	}

	/** Null when the path has no keys. */
	public static Pose sample(List<StudioProject.CameraKey> keys, double t) {
		if (keys.isEmpty()) {
			return null;
		}
		int n = keys.size();
		float[] yaws = unwrap(keys);
		StudioProject.CameraKey first = keys.get(0);
		StudioProject.CameraKey last = keys.get(n - 1);
		if (t <= first.t || n == 1) {
			return pose(first, first.yaw);
		}
		if (t >= last.t) {
			return pose(last, last.yaw);
		}
		int i = 0;
		while (i < n - 2 && t >= keys.get(i + 1).t) {
			i++;
		}
		StudioProject.CameraKey a = keys.get(i);
		StudioProject.CameraKey b = keys.get(i + 1);
		double span = Math.max(1.0e-4, b.t - a.t);
		double local = t - a.t;
		double held = Math.min(a.hold, span - 1.0e-4);
		double u = local <= held ? 0.0 : (local - held) / (span - held);
		u = ease(a.easing, u);

		double x = hermite(u, span, i, keys, k -> k.x);
		double y = hermite(u, span, i, keys, k -> k.y);
		double z = hermite(u, span, i, keys, k -> k.z);
		float yaw = (float) (yaws[i] + (yaws[i + 1] - yaws[i]) * u);
		float pitch = (float) hermite(u, span, i, keys, k -> (double) k.pitch);
		float roll = (float) (a.roll + (b.roll - a.roll) * u);
		float fov = (float) (a.fov + (b.fov - a.fov) * u);
		double focus = a.focusDistance + (b.focusDistance - a.focusDistance) * u;
		float aperture = (float) (a.aperture + (b.aperture - a.aperture) * u);
		return new Pose(x, y, z, yaw, pitch, roll, fov, a.focus || b.focus, focus, aperture);
	}

	private static Pose pose(StudioProject.CameraKey k, float yaw) {
		return new Pose(k.x, k.y, k.z, yaw, k.pitch, k.roll, k.fov, k.focus, k.focusDistance, k.aperture);
	}

	private interface Field {
		double of(StudioProject.CameraKey key);
	}

	private static double tangent(List<StudioProject.CameraKey> keys, int i, Field f) {
		int prev = Math.max(0, i - 1);
		int next = Math.min(keys.size() - 1, i + 1);
		double dt = keys.get(next).t - keys.get(prev).t;
		return dt <= 1.0e-4 ? 0.0 : (f.of(keys.get(next)) - f.of(keys.get(prev))) / dt;
	}

	private static double hermite(double u, double span, int i, List<StudioProject.CameraKey> keys, Field f) {
		double p0 = f.of(keys.get(i));
		double p1 = f.of(keys.get(i + 1));
		double m0 = tangent(keys, i, f) * span;
		double m1 = tangent(keys, i + 1, f) * span;
		double u2 = u * u;
		double u3 = u2 * u;
		return (2 * u3 - 3 * u2 + 1) * p0 + (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2) * p1 + (u3 - u2) * m1;
	}

	// ---- presets ----

	public record Preset(String kind, double centerX, double centerY, double centerZ, double radius, double height,
						 double wobble, double sweep, boolean clockwise, double rollStart, double rollEnd,
						 double startAngle) {
	}

	/** Yaw and pitch (Minecraft angles) looking from {@code from} at {@code to}. */
	public static float[] lookAt(double fx, double fy, double fz, double tx, double ty, double tz) {
		double dx = tx - fx;
		double dy = ty - fy;
		double dz = tz - fz;
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		float pitch = (float) Math.toDegrees(-Math.atan2(dy, horizontal));
		return new float[]{yaw, pitch};
	}

	/**
	 * The keys of a preset shape over {@code [from, to]}. Orbit circles the centre; dolly pushes toward it; crane rises;
	 * reveal pulls back and tilts; dutch tilts the horizon in place; fly-through keeps the existing keys and smooths them.
	 */
	public static List<StudioProject.CameraKey> build(Preset p, double from, double to, float fov) {
		List<StudioProject.CameraKey> out = new ArrayList<>();
		int steps = p.kind().equals("orbit") ? Math.max(4, (int) Math.ceil(p.sweep() / 45.0)) : 2;
		for (int i = 0; i <= steps; i++) {
			double u = i / (double) steps;
			StudioProject.CameraKey k = new StudioProject.CameraKey();
			k.t = from + (to - from) * u;
			k.fov = fov;
			k.easing = "linear";
			double a = Math.toRadians(p.startAngle() + (p.clockwise() ? 1 : -1) * p.sweep() * u);
			switch (p.kind()) {
				case "dolly" -> {
					double r = p.radius() * (1.6 - u);
					double start = Math.toRadians(p.startAngle());
					k.x = p.centerX() + Math.cos(start) * r;
					k.z = p.centerZ() + Math.sin(start) * r;
					k.y = p.centerY() + p.height();
				}
				case "crane" -> {
					double start = Math.toRadians(p.startAngle());
					k.x = p.centerX() + Math.cos(start) * p.radius();
					k.z = p.centerZ() + Math.sin(start) * p.radius();
					k.y = p.centerY() + p.height() * u + 1.5;
				}
				case "reveal" -> {
					double start = Math.toRadians(p.startAngle());
					double r = p.radius() * (0.4 + 1.1 * u);
					k.x = p.centerX() + Math.cos(start) * r;
					k.z = p.centerZ() + Math.sin(start) * r;
					k.y = p.centerY() + 1.5 + p.height() * 1.4 * u;
				}
				case "dutch" -> {
					double start = Math.toRadians(p.startAngle());
					k.x = p.centerX() + Math.cos(start) * p.radius();
					k.z = p.centerZ() + Math.sin(start) * p.radius();
					k.y = p.centerY() + p.height();
				}
				default -> {
					k.x = p.centerX() + Math.cos(a) * p.radius();
					k.z = p.centerZ() + Math.sin(a) * p.radius();
					k.y = p.centerY() + p.height() + Math.sin(u * Math.PI * 2.0) * p.wobble();
				}
			}
			float[] look = lookAt(k.x, k.y, k.z, p.centerX(), p.centerY(), p.centerZ());
			k.yaw = look[0];
			k.pitch = look[1];
			k.roll = (float) (p.rollStart() + (p.rollEnd() - p.rollStart()) * u);
			out.add(k);
		}
		if (!out.isEmpty()) {
			out.get(0).easing = "inout";
		}
		return out;
	}
}
