package com.mentalfrostbyte.jello.studio.export;

import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.DirectColorModel;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Everything that sits over the world in a video: UI planes, the music visualizer, titles, fades and flashes. Drawn on
 * the CPU into ARGB pixels, so the editor's preview and the exported frames come from the same code.
 */
public final class Overlay {
	private static final Map<String, Font> FONTS = new HashMap<>();
	private static final Map<String, BufferedImage> PICTURES = new HashMap<>();

	private Overlay() {
	}

	/** Draws the overlays of output time {@code t} onto {@code pixels} (ARGB, {@code width} by {@code height}). */
	public static synchronized void draw(int[] pixels, int width, int height, StudioProject project, double t,
										 boolean visualizer) {
		DirectColorModel model = (DirectColorModel) ColorModel.getRGBdefault();
		WritableRaster raster = Raster.createPackedRaster(new DataBufferInt(pixels, pixels.length), width, height, width,
				model.getMasks(), null);
		BufferedImage image = new BufferedImage(model, raster, false, null);
		Graphics2D g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			for (StudioProject.Plane plane : project.planes) {
				if (plane.visible && t >= plane.start && t < plane.end) {
					plane(g, pixels, width, height, project, plane, t);
				}
			}
			if (visualizer && project.music != null && !project.music.file.isEmpty()) {
				visualizer(g, width, height, project.music, t);
			}
			for (StudioProject.Title title : project.titles) {
				if (t >= title.start && t < title.end) {
					title(g, width, height, project, title, t);
				}
			}
			for (StudioProject.Fx fx : project.fx) {
				effect(g, width, height, fx, t);
			}
		} finally {
			g.dispose();
		}
	}

	/** True when {@link #draw} would change anything at {@code t}. */
	public static boolean anything(StudioProject project, double t, boolean visualizer) {
		if (visualizer && project.music != null && !project.music.file.isEmpty()) {
			return true;
		}
		for (StudioProject.Plane plane : project.planes) {
			if (plane.visible && t >= plane.start && t < plane.end) {
				return true;
			}
		}
		for (StudioProject.Title title : project.titles) {
			if (t >= title.start && t < title.end) {
				return true;
			}
		}
		for (StudioProject.Fx fx : project.fx) {
			if (t >= fx.start && t < fx.end && !fx.type.equals("dof") && !fx.type.equals("roll")) {
				return true;
			}
		}
		return false;
	}

	/** 0..1 fade in and out at the ends of [start, end]. */
	public static float fade(double start, double end, double fade, double t) {
		if (fade <= 0.0) {
			return 1.0F;
		}
		double in = (t - start) / fade;
		double out = (end - t) / fade;
		double a = Math.max(0.0, Math.min(1.0, Math.min(in, out)));
		return (float) (a * a * (3.0 - 2.0 * a));
	}

	private static Color alpha(int rgb, float a) {
		return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Math.round(Math.max(0.0F, Math.min(1.0F, a)) * 255));
	}

	private static Font font(String name, float size) {
		Font base = FONTS.computeIfAbsent(name, key -> {
			try (InputStream in = Overlay.class.getResourceAsStream("/assets/sigma/gui/font/" + key + ".ttf")) {
				if (in != null) {
					return Font.createFont(Font.TRUETYPE_FONT, in);
				}
			} catch (IOException | FontFormatException ignored) {
				// The fallback below.
			}
			return new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		});
		return base.deriveFont(size);
	}

	private static void shadowed(Graphics2D g, String text, float x, float y, float alpha, float unit) {
		g.setColor(alpha(0x000000, 0.10F * alpha));
		for (int r = 3; r >= 1; r--) {
			float d = r * unit;
			g.drawString(text, x - d, y + d);
			g.drawString(text, x + d, y + d);
			g.drawString(text, x, y + d * 1.6F);
		}
		g.setColor(alpha(0xFFFFFF, alpha));
		g.drawString(text, x, y);
	}

	private static void title(Graphics2D g, int w, int h, StudioProject project, StudioProject.Title title, double t) {
		float a = fade(title.start, title.end, title.fade, t);
		float size = (float) (title.size * h);
		float unit = h / 1080.0F;
		float rise = (1.0F - a) * 14.0F * unit;
		float x = (float) (title.x * w);
		float y = (float) (title.y * h) + rise;
		switch (title.kind) {
			case "beat" -> {
				// The word lands on every beat of the music.
				float pop = 1.0F;
				double since = sinceBeat(project, t);
				if (since >= 0.0) {
					pop += (float) (0.16 * Math.exp(-since * 14.0));
				}
				g.setFont(font("helvetica-neue-medium", size * pop));
				float tw = g.getFontMetrics().stringWidth(title.text);
				shadowed(g, title.text, x - tw / 2.0F, y + size * 0.35F, a, unit);
			}
			case "lower" -> {
				g.setFont(font("helvetica-neue-medium", size * 0.62F));
				float tw = g.getFontMetrics().stringWidth(title.text);
				g.setFont(font("helvetica-neue-light", size * 0.36F));
				float sw = title.sub.isEmpty() ? 0.0F : g.getFontMetrics().stringWidth(title.sub);
				float bw = Math.max(tw, sw) + size * 0.8F;
				float bh = title.sub.isEmpty() ? size : size * 1.45F;
				float left = x - (1.0F - a) * 30.0F * unit;
				g.setColor(alpha(0x0B0F14, 0.66F * a));
				g.fill(new RoundRectangle2D.Float(left, y - bh / 2.0F, bw, bh, 14.0F * unit, 14.0F * unit));
				g.setColor(alpha(0x3D99F6, a));
				g.fill(new RoundRectangle2D.Float(left + size * 0.18F, y - bh * 0.32F, 5.0F * unit, bh * 0.64F, 5.0F * unit, 5.0F * unit));
				g.setFont(font("helvetica-neue-medium", size * 0.62F));
				g.setColor(alpha(0xFFFFFF, a));
				g.drawString(title.text, left + size * 0.45F, title.sub.isEmpty() ? y + size * 0.22F : y - size * 0.06F);
				if (!title.sub.isEmpty()) {
					g.setFont(font("helvetica-neue-light", size * 0.36F));
					g.setColor(alpha(0xFFFFFF, 0.75F * a));
					g.drawString(title.sub, left + size * 0.45F, y + size * 0.46F);
				}
			}
			default -> {
				g.setFont(font("helvetica-neue-light", size));
				shadowed(g, title.text, x, y, a, unit);
				if (!title.sub.isEmpty()) {
					g.setFont(font("helvetica-neue-medium", size * 0.30F));
					shadowed(g, title.sub, x + size * 0.04F, y + size * 0.52F, a * 0.9F, unit);
				}
			}
		}
	}

	private static double sinceBeat(StudioProject project, double t) {
		if (project.music == null || project.music.file.isEmpty()) {
			return -1.0;
		}
		AudioTrack track = AudioTrack.of(Library.resolve(project.music.file));
		double song = t + project.music.offset;
		double last = -1.0;
		for (double beat : track.beats()) {
			if (beat > song) {
				break;
			}
			last = beat;
		}
		return last < 0.0 ? -1.0 : song - last;
	}

	private static void visualizer(Graphics2D g, int w, int h, StudioProject.Music music, double t) {
		AudioTrack track = AudioTrack.of(Library.resolve(music.file));
		int bands = 96;
		float[] levels = track.spectrum(t + music.offset, bands);
		float step = w / (float) bands;
		float tall = h * 0.16F;
		for (int i = 0; i < bands; i++) {
			float height = 2.0F + levels[i] * tall;
			g.setColor(alpha(0xFFFFFF, 0.42F));
			g.fill(new java.awt.geom.Rectangle2D.Float(i * step + 1.0F, h - height, Math.max(1.0F, step - 2.0F), height));
		}
		float unit = h / 1080.0F;
		if (!music.title.isEmpty()) {
			g.setFont(font("helvetica-neue-medium", 24.0F * unit));
			shadowed(g, music.title, 36.0F * unit, h - 62.0F * unit, 1.0F, unit);
		}
		if (!music.artist.isEmpty()) {
			g.setFont(font("helvetica-neue-light", 18.0F * unit));
			shadowed(g, music.artist, 36.0F * unit, h - 34.0F * unit, 0.85F, unit);
		}
	}

	private static void effect(Graphics2D g, int w, int h, StudioProject.Fx fx, double t) {
		if (t < fx.start || t >= fx.end) {
			return;
		}
		float u = (float) ((t - fx.start) / Math.max(1.0e-4, fx.end - fx.start));
		switch (fx.type.toLowerCase(Locale.ROOT)) {
			case "fadein" -> {
				g.setColor(alpha(0x000000, 1.0F - u));
				g.fillRect(0, 0, w, h);
			}
			case "fadeout" -> {
				g.setColor(alpha(0x000000, u));
				g.fillRect(0, 0, w, h);
			}
			case "flash" -> {
				g.setColor(alpha(0xFFFFFF, (1.0F - u) * (1.0F - u)));
				g.fillRect(0, 0, w, h);
			}
			default -> {
				// Depth of field and dutch roll are done by the camera.
			}
		}
	}

	// ---- UI planes ----

	private static @Nullable BufferedImage picture(String name) {
		if (name.isEmpty()) {
			return null;
		}
		BufferedImage have = PICTURES.get(name);
		if (have == null) {
			Path file = StudioPaths.root().resolve(name);
			if (!Files.isRegularFile(file)) {
				return null;
			}
			try {
				BufferedImage read = ImageIO.read(file.toFile());
				if (read == null) {
					return null;
				}
				have = new BufferedImage(read.getWidth(), read.getHeight(), BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = have.createGraphics();
				g.drawImage(read, 0, 0, null);
				g.dispose();
				PICTURES.put(name, have);
			} catch (IOException e) {
				return null;
			}
		}
		return have;
	}

	/** Forgets cached plane pictures (one was captured again). */
	public static synchronized void forgetPictures() {
		PICTURES.clear();
	}

	/**
	 * Where a plane's corners land in a {@code w} by {@code h} frame (top left, top right, bottom right, bottom left as
	 * x, y pairs), or null when it is behind the camera. Also used by the editor to outline the selected plane.
	 */
	public static double @Nullable [] corners(StudioProject project, StudioProject.Plane plane, double t, int w, int h,
											  double aspect) {
		double halfW = plane.size * w / 2.0;
		double halfH = halfW / aspect;
		double yaw = Math.toRadians(plane.yaw);
		double pitch = Math.toRadians(plane.pitch);
		double roll = Math.toRadians(plane.roll);
		double[][] local = {{-halfW, -halfH, 0}, {halfW, -halfH, 0}, {halfW, halfH, 0}, {-halfW, halfH, 0}};
		for (double[] p : local) {
			double x = p[0] * Math.cos(roll) - p[1] * Math.sin(roll);
			double y = p[0] * Math.sin(roll) + p[1] * Math.cos(roll);
			double z = 0.0;
			double y2 = y * Math.cos(pitch) - z * Math.sin(pitch);
			double z2 = y * Math.sin(pitch) + z * Math.cos(pitch);
			double x3 = x * Math.cos(yaw) - z2 * Math.sin(yaw);
			double z3 = x * Math.sin(yaw) + z2 * Math.cos(yaw);
			p[0] = x3;
			p[1] = y2;
			p[2] = z3;
		}
		// A virtual lens one frame width away.
		double f = w;
		double forward = f - plane.depth * w / 1920.0;
		double cx = plane.offsetX * w;
		double cy = plane.offsetY * h;
		double[] out = new double[8];
		CameraPath.Pose then = plane.orbit ? project.cameraAt(project.camera, plane.start) : null;
		CameraPath.Pose now = plane.orbit ? project.cameraAt(project.camera, t) : null;
		for (int i = 0; i < 4; i++) {
			double x = local[i][0] + cx;
			double y = local[i][1] + cy;
			double z = local[i][2] + forward;
			if (then != null && now != null) {
				// The plane stays where it was in the world when it appeared: out of the old camera, into the new one.
				// About six blocks away, placed so the old camera sees exactly the flat layout.
				double focal = h / 2.0 / Math.tan(Math.toRadians(then.fov()) / 2.0);
				double px = x * 6.0 / focal;
				double py = y * 6.0 / focal;
				double pz = z * 6.0 / f;
				double[][] from = basis(then);
				double wx = then.x() + from[0][0] * px + from[1][0] * py + from[2][0] * pz;
				double wy = then.y() + from[0][1] * px + from[1][1] * py + from[2][1] * pz;
				double wz = then.z() + from[0][2] * px + from[1][2] * py + from[2][2] * pz;
				double[][] to = basis(now);
				double dx = wx - now.x();
				double dy = wy - now.y();
				double dz = wz - now.z();
				double vx = dx * to[0][0] + dy * to[0][1] + dz * to[0][2];
				double vy = dx * to[1][0] + dy * to[1][1] + dz * to[1][2];
				double vz = dx * to[2][0] + dy * to[2][1] + dz * to[2][2];
				if (vz < 0.2) {
					return null;
				}
				double nowFocal = h / 2.0 / Math.tan(Math.toRadians(now.fov()) / 2.0);
				out[i * 2] = w / 2.0 + nowFocal * vx / vz;
				out[i * 2 + 1] = h / 2.0 + nowFocal * vy / vz;
			} else {
				if (z < f * 0.1) {
					return null;
				}
				out[i * 2] = w / 2.0 + f * x / z;
				out[i * 2 + 1] = h / 2.0 + f * y / z;
			}
		}
		return out;
	}

	/** The camera's right, down and forward directions in world axes. */
	public static double[][] basis(CameraPath.Pose pose) {
		double yaw = Math.toRadians(pose.yaw());
		double pitch = Math.toRadians(pose.pitch());
		double[] forward = {-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
		double[] right = {-Math.cos(yaw), 0.0, -Math.sin(yaw)};
		double[] down = {
				forward[1] * right[2] - forward[2] * right[1],
				forward[2] * right[0] - forward[0] * right[2],
				forward[0] * right[1] - forward[1] * right[0]
		};
		double roll = Math.toRadians(pose.roll());
		double[] r = new double[3];
		double[] d = new double[3];
		for (int i = 0; i < 3; i++) {
			r[i] = right[i] * Math.cos(roll) - down[i] * Math.sin(roll);
			d[i] = right[i] * Math.sin(roll) + down[i] * Math.cos(roll);
		}
		return new double[][]{r, d, forward};
	}

	private static void plane(Graphics2D g, int[] pixels, int w, int h, StudioProject project, StudioProject.Plane plane,
							  double t) {
		BufferedImage picture = picture(plane.image);
		float a = fade(plane.start, plane.end, plane.fade, t);
		double aspect = picture == null ? 16.0 / 9.0 : picture.getWidth() / (double) picture.getHeight();
		double[] q = corners(project, plane, t, w, h, aspect);
		if (q == null || a <= 0.0F) {
			return;
		}
		if (plane.shadow > 0.0) {
			// A soft drop shadow: the outline, grown and faded in a few steps.
			double cx = (q[0] + q[2] + q[4] + q[6]) / 4.0;
			double cy = (q[1] + q[3] + q[5] + q[7]) / 4.0;
			for (int step = 6; step >= 1; step--) {
				double grow = 1.0 + step * 0.012;
				Path2D.Double path = new Path2D.Double();
				for (int i = 0; i < 4; i++) {
					double x = cx + (q[i * 2] - cx) * grow;
					double y = cy + (q[i * 2 + 1] - cy) * grow + h * 0.018;
					if (i == 0) {
						path.moveTo(x, y);
					} else {
						path.lineTo(x, y);
					}
				}
				path.closePath();
				g.setColor(alpha(0x000000, (float) plane.shadow * a / 5.0F));
				g.setStroke(new BasicStroke(1.0F));
				g.fill(path);
			}
		}
		if (picture == null) {
			Path2D.Double path = new Path2D.Double();
			path.moveTo(q[0], q[1]);
			path.lineTo(q[2], q[3]);
			path.lineTo(q[4], q[5]);
			path.lineTo(q[6], q[7]);
			path.closePath();
			g.setColor(alpha(0xF4F5F7, 0.9F * a));
			g.fill(path);
			return;
		}
		warp(pixels, w, h, plane.focusBlur > 0.01 ? soften(picture, plane.focusBlur) : picture, q, a);
	}

	/** Out of focus: the picture drawn small, to be sampled back up. */
	private static BufferedImage soften(BufferedImage picture, double amount) {
		double factor = 1.0 + Math.min(1.0, amount) * 9.0;
		int w = Math.max(32, (int) (picture.getWidth() / factor));
		int h = Math.max(18, (int) (picture.getHeight() / factor));
		BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = small.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(picture.getScaledInstance(w, h, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
		g.dispose();
		return small;
	}

	/** Maps a picture onto the four corners {@code q} with perspective, rounded and anti-aliased, over {@code out}. */
	private static void warp(int[] out, int w, int h, BufferedImage picture, double[] q, float alpha) {
		int sw = picture.getWidth();
		int sh = picture.getHeight();
		int[] source = ((DataBufferInt) picture.getRaster().getDataBuffer()).getData();
		// The projective map from the unit square to the quad (Heckbert), inverted to walk destination pixels.
		double dx1 = q[2] - q[4];
		double dx2 = q[6] - q[4];
		double dx3 = q[0] - q[2] + q[4] - q[6];
		double dy1 = q[3] - q[5];
		double dy2 = q[7] - q[5];
		double dy3 = q[1] - q[3] + q[5] - q[7];
		double den = dx1 * dy2 - dx2 * dy1;
		if (Math.abs(den) < 1.0e-9) {
			return;
		}
		double g = (dx3 * dy2 - dx2 * dy3) / den;
		double k = (dx1 * dy3 - dx3 * dy1) / den;
		double a = q[2] - q[0] + g * q[2];
		double b = q[6] - q[0] + k * q[6];
		double c = q[0];
		double d = q[3] - q[1] + g * q[3];
		double e = q[7] - q[1] + k * q[7];
		double f = q[1];
		double[] m = {
				e - f * k, c * k - b, b * f - c * e,
				f * g - d, a - c * g, c * d - a * f,
				d * k - e * g, b * g - a * k, a * e - b * d
		};
		int minX = Math.max(0, (int) Math.floor(Math.min(Math.min(q[0], q[2]), Math.min(q[4], q[6]))));
		int maxX = Math.min(w - 1, (int) Math.ceil(Math.max(Math.max(q[0], q[2]), Math.max(q[4], q[6]))));
		int minY = Math.max(0, (int) Math.floor(Math.min(Math.min(q[1], q[3]), Math.min(q[5], q[7]))));
		int maxY = Math.min(h - 1, (int) Math.ceil(Math.max(Math.max(q[1], q[3]), Math.max(q[5], q[7]))));
		// Size of the quad on screen, for one pixel of edge smoothing and the corner radius.
		double across = Math.max(8.0, Math.hypot(q[2] - q[0], q[3] - q[1]));
		double upright = Math.max(8.0, Math.hypot(q[6] - q[0], q[7] - q[1]));
		double radius = across * 0.012;
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				double px = x + 0.5;
				double py = y + 0.5;
				double z = m[6] * px + m[7] * py + m[8];
				double u = (m[0] * px + m[1] * py + m[2]) / z;
				double v = (m[3] * px + m[4] * py + m[5]) / z;
				if (u < 0.0 || u > 1.0 || v < 0.0 || v > 1.0) {
					continue;
				}
				double ex = Math.min(u, 1.0 - u) * across;
				double ey = Math.min(v, 1.0 - v) * upright;
				double coverage = Math.min(1.0, Math.min(ex, ey) + 0.5);
				if (ex < radius && ey < radius) {
					coverage = Math.max(0.0, Math.min(1.0, radius - Math.hypot(radius - ex, radius - ey) + 0.5));
				}
				if (coverage <= 0.0) {
					continue;
				}
				int argb = sample(source, sw, sh, u * sw - 0.5, v * sh - 0.5);
				blend(out, y * w + x, argb, (float) coverage * alpha * ((argb >>> 24) / 255.0F));
			}
		}
	}

	private static int sample(int[] source, int w, int h, double x, double y) {
		int x0 = Math.max(0, Math.min(w - 1, (int) Math.floor(x)));
		int y0 = Math.max(0, Math.min(h - 1, (int) Math.floor(y)));
		int x1 = Math.min(w - 1, x0 + 1);
		int y1 = Math.min(h - 1, y0 + 1);
		int fx = (int) (Math.max(0.0, Math.min(1.0, x - x0)) * 256.0);
		int fy = (int) (Math.max(0.0, Math.min(1.0, y - y0)) * 256.0);
		int top = lerp(source[y0 * w + x0], source[y0 * w + x1], fx);
		int bottom = lerp(source[y1 * w + x0], source[y1 * w + x1], fx);
		return lerp(top, bottom, fy);
	}

	private static int lerp(int a, int b, int t) {
		int rb = ((a & 0x00FF00FF) * (256 - t) + (b & 0x00FF00FF) * t >>> 8) & 0x00FF00FF;
		int ag = ((a >>> 8 & 0x00FF00FF) * (256 - t) + (b >>> 8 & 0x00FF00FF) * t) & 0xFF00FF00;
		return rb | ag;
	}

	/** Source over destination, both straight alpha, so it works on a transparent preview layer too. */
	private static void blend(int[] out, int i, int color, float a) {
		if (a <= 0.0F) {
			return;
		}
		int under = out[i];
		float below = (under >>> 24) / 255.0F * (1.0F - a);
		float total = a + below;
		int r = (int) (((color >> 16 & 255) * a + (under >> 16 & 255) * below) / total + 0.5F);
		int g = (int) (((color >> 8 & 255) * a + (under >> 8 & 255) * below) / total + 0.5F);
		int b = (int) (((color & 255) * a + (under & 255) * below) / total + 0.5F);
		out[i] = (int) (total * 255.0F + 0.5F) << 24 | r << 16 | g << 8 | b;
	}
}
