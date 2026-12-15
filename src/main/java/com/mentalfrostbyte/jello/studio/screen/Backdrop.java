package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;

/** Behind the light Studio screens: the blurred, darkened world, or Jello's background picture without one. */
final class Backdrop {
	private static final String PICTURE = "assets/sigma/gui/background/background.png";
	private static final GlassStyle BLUR = new GlassStyle(0xFF000000, 0.45F, 1.1F, 0.0F, 0.0F, null);

	private Backdrop() {
	}

	static void draw(Ui ui, float width, float height) {
		if (Minecraft.getInstance().level != null) {
			ui.canvas.glass(0.0F, 0.0F, width * ui.s, height * ui.s, 0.0F, BLUR);
			return;
		}
		ui.rect(0.0F, 0.0F, width, height, 0xFF05090C);
		Ui6Texture picture = Ui6Texture.resource(PICTURE);
		if (picture != null) {
			ui.image(picture, 0.0F, 0.0F, width, height, 0.0F);
			ui.rect(0.0F, 0.0F, width, height, 0x73000000);
		}
	}
}
