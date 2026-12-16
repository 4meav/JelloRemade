package com.mentalfrostbyte.jello.studio.ui;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Studio's line icons, drawn with Java2D at the exact pixel size and tinted when drawn, so they are sharp at any scale.
 * A path is on a 24 by 24 grid: {@code M x y}, {@code L x y}, {@code C x1 y1 x2 y2 x y}, {@code Z} and {@code O cx cy r}
 * (a circle); {@code F ...} parts are filled, the rest is stroked.
 */
public enum Icons {
	PLAY("F M 8 5 L 19 12 L 8 19 Z"),
	PAUSE("F M 7 5 L 10 5 L 10 19 L 7 19 Z M 14 5 L 17 5 L 17 19 L 14 19 Z"),
	TO_START("F M 6 5 L 8 5 L 8 19 L 6 19 Z M 19 5 L 9 12 L 19 19 Z"),
	TO_END("F M 16 5 L 18 5 L 18 19 L 16 19 Z M 5 5 L 15 12 L 5 19 Z"),
	BACK("M 15 6 L 9 12 L 15 18"),
	FORWARD("M 9 6 L 15 12 L 9 18"),
	DOWN("M 6 9 L 12 15 L 18 9"),
	LOOP("M 17 2 L 21 6 L 17 10 M 3 12 C 3 8 5 6 8 6 L 21 6 M 7 22 L 3 18 L 7 14 M 21 12 C 21 16 19 18 16 18 L 3 18"),
	UNDO("M 9 14 L 4 9 L 9 4 M 4 9 L 15 9 C 18 9 20 12 20 14.5 C 20 18 18 20 15 20 L 11 20"),
	REDO("M 15 14 L 20 9 L 15 4 M 20 9 L 9 9 C 6 9 4 12 4 14.5 C 4 18 6 20 9 20 L 13 20"),
	SEARCH("O 11 11 7 M 16.5 16.5 L 21 21"),
	IMPORT("M 12 3 L 12 15 M 7 10 L 12 15 L 17 10 M 4 17 L 4 20 L 20 20 L 20 17"),
	EXPORT("M 12 15 L 12 3 M 7 8 L 12 3 L 17 8 M 4 14 L 4 20 L 20 20 L 20 14"),
	PLUS("M 12 5 L 12 19 M 5 12 L 19 12"),
	HEART("M 12 20 C 5 15 3 12 3 8.5 C 3 6 5 4 7.5 4 C 9.5 4 11 5 12 7 C 13 5 14.5 4 16.5 4 C 19 4 21 6 21 8.5 C 21 12 19 15 12 20 Z"),
	HEART_FULL("F M 12 20 C 5 15 3 12 3 8.5 C 3 6 5 4 7.5 4 C 9.5 4 11 5 12 7 C 13 5 14.5 4 16.5 4 C 19 4 21 6 21 8.5 C 21 12 19 15 12 20 Z"),
	FOLDER("M 3 6 L 9 6 L 11 8 L 21 8 L 21 19 L 3 19 Z"),
	CHECK("M 5 13 L 10 18 L 19 7"),
	CLOSE("M 6 6 L 18 18 M 18 6 L 6 18"),
	TRASH("M 4 7 L 20 7 M 9 7 L 9 4 L 15 4 L 15 7 M 6 7 L 7 20 L 17 20 L 18 7"),
	MUSIC("M 9 18 L 9 5 L 19 3 L 19 16 F O 7 18 2.6 O 17 16 2.6"),
	VIDEO("M 3 7 L 15 7 L 15 17 L 3 17 Z M 15 11 L 21 8 L 21 16 L 15 13"),
	SCISSORS("O 6 6 3 O 6 18 3 M 8.5 8 L 20 18 M 8.5 16 L 20 6"),
	TYPE("M 5 6 L 19 6 M 12 6 L 12 19"),
	LAYERS("M 12 3 L 21 8 L 12 13 L 3 8 Z M 3 12.5 L 12 17.5 L 21 12.5 M 3 16.5 L 12 21.5 L 21 16.5"),
	PIN("M 12 21 C 7 15 5 12 5 9 C 5 5.5 8 3 12 3 C 16 3 19 5.5 19 9 C 19 12 17 15 12 21 Z O 12 9 2.4"),
	EYE("M 2 12 C 5 7 8 5 12 5 C 16 5 19 7 22 12 C 19 17 16 19 12 19 C 8 19 5 17 2 12 Z O 12 12 3"),
	CLOCK("O 12 12 9 M 12 7 L 12 12 L 16 14"),
	FILM("M 4 5 L 20 5 L 20 19 L 4 19 Z M 8 5 L 8 19 M 16 5 L 16 19 M 4 10 L 8 10 M 4 14 L 8 14 M 16 10 L 20 10 M 16 14 L 20 14"),
	TILES("M 4 4 L 10 4 L 10 10 L 4 10 Z M 14 4 L 20 4 L 20 10 L 14 10 Z M 4 14 L 10 14 L 10 20 L 4 20 Z M 14 14 L 20 14 L 20 20 L 14 20 Z"),
	GRID("M 4 4 L 20 4 L 20 20 L 4 20 Z M 4 12 L 20 12 M 12 4 L 12 20"),
	RING("O 12 12 8 F O 12 12 3"),
	DOT("F O 12 12 6"),
	PENCIL("M 4 20 L 5 15 L 16 4 L 20 8 L 9 19 Z"),
	FLASH("F M 13 2 L 5 14 L 11 14 L 10 22 L 19 9 L 13 9 Z"),
	GEAR("O 12 12 3 O 12 12 8 M 12 1.5 L 12 4 M 12 20 L 12 22.5 M 1.5 12 L 4 12 M 20 12 L 22.5 12 M 4.6 4.6 L 6.4 6.4 M 17.6 17.6 L 19.4 19.4 M 19.4 4.6 L 17.6 6.4 M 6.4 17.6 L 4.6 19.4");

	private final String path;
	private static final Map<String, Ui6Texture> CACHE = new HashMap<>();

	Icons(String path) {
		this.path = path;
	}

	/** A white texture of this icon at {@code px} pixels square. */
	Ui6Texture texture(int px) {
		int size = Math.max(4, Math.min(256, px));
		return CACHE.computeIfAbsent(this.name() + "@" + size, k -> Ui6Texture.of("studio icon " + k, this.render(size)));
	}

	/** Also used by the video compositor. */
	public BufferedImage render(int px) {
		BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.scale(px / 24.0, px / 24.0);
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(1.9F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		String[] t = this.path.split(" ");
		Path2D.Float shape = new Path2D.Float(Path2D.WIND_NON_ZERO);
		boolean fill = false;
		for (int i = 0; i < t.length; ) {
			String op = t[i++];
			switch (op) {
				case "F" -> {
					g.draw(shape);
					shape = new Path2D.Float(Path2D.WIND_NON_ZERO);
					fill = true;
				}
				case "M" -> shape.moveTo(num(t[i++]), num(t[i++]));
				case "L" -> shape.lineTo(num(t[i++]), num(t[i++]));
				case "C" -> shape.curveTo(num(t[i++]), num(t[i++]), num(t[i++]), num(t[i++]), num(t[i++]), num(t[i++]));
				case "Z" -> shape.closePath();
				case "O" -> {
					float cx = num(t[i++]);
					float cy = num(t[i++]);
					float r = num(t[i++]);
					shape.append(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2), false);
				}
				default -> throw new IllegalStateException("Bad icon " + this.name() + " at " + op);
			}
		}
		if (fill) {
			g.fill(shape);
		} else {
			g.draw(shape);
		}
		g.dispose();
		return image;
	}

	private static float num(String s) {
		return Float.parseFloat(s);
	}
}
