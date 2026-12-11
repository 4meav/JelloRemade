package com.mentalfrostbyte.jello.util.client.render;

import java.awt.Font;

import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.Color;
import net.minecraft.client.Minecraft;

/**
 * The vanilla 1.16 font drawn at {@code field31945}x scale (Classic alt manager and setting rows).
 * <p>
 * 1.16 drew through the vanilla {@code FontRenderer}. The 26.x default font differs in glyph art and widths, so the
 * port draws the 1.16 {@code ascii.png} bitmap font through the compat layer instead (asset migration step).
 * Until then widths come from the 26.x font and nothing is drawn.
 */
public class DefaultClientFont extends TrueTypeFont {
   public final int field31945;

   public DefaultClientFont(int var1) {
      super(new Font("Arial", 0, var1), false);
      this.field31945 = var1;
   }

   @Override
   public int getWidth(String var1) {
      return Minecraft.getInstance().font.width(var1) * this.field31945;
   }

   @Override
   public int getHeight() {
      return 9 * this.field31945;
   }

   @Override
   public int getHeight(String var1) {
      return 9 * this.field31945;
   }

   @Override
   public int getLineHeight() {
      return 9 * this.field31945;
   }

   @Override
   public void drawString(float x, float y, String string, Color color) {
      this.drawString(x, y, string, color, 0, string.length() - 1);
   }

   @Override
   public void drawString(float x, float y, String string, Color color, int startIndex, int endIndex) {
   }

   @Override
   public void drawString(float x, float y, String string) {
      this.drawString(x, y, string, Color.white);
   }
}
