package com.mentalfrostbyte.jello.util.client.render;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.RenderSystem116;
import org.newdawn.slick.Color;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.opengl.TextureLoader;

import javax.imageio.ImageIO;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * The vanilla 1.16 font drawn at {@code field31945}x scale (Classic alt manager and setting rows).
 * <p>
 * 1.16 drew through the vanilla {@code FontRenderer}. The 26.x default font has different glyph art and widths, so
 * this class reproduces 1.16's {@code ascii.png} bitmap provider (height 8, ascent 7) on the compat layer: the same
 * width rule, advances, glyph quads, NEAREST sampling and text render state. Only the glyphs of {@code ascii.png}
 * exist; other characters advance like 1.16's missing glyph (6) and draw nothing. Section-sign codes are zero width,
 * and color codes change the color as in 1.16.
 */
public class DefaultClientFont extends TrueTypeFont {
   private static final String ASCII_SHEET = "assets/sigma/textures/font/ascii.png";
   /** The {@code chars} grid of the 1.16 {@code ascii.png} provider, 16 per row; {@code \0} marks an unused cell. */
   private static final String ASCII_CHARS =
      "\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0"
         + "\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0"
         + " !\"#$%&'()*+,-./"
         + "0123456789:;<=>?"
         + "@ABCDEFGHIJKLMNO"
         + "PQRSTUVWXYZ[\\]^_"
         + "`abcdefghijklmno"
         + "pqrstuvwxyz{|}~\0"
         + "\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0\0"
         + "\0\0\0\0\0\0\0\0\0\0\0\0£\0\0ƒ"
         + "\0\0\0\0\0\0ªº\0\0¬\0\0\0«»"
         + "░▒▓│┤╡╢╖╕╣║╗╝╜╛┐"
         + "└┴┬├─┼╞╟╚╔╩╦╠═╬╧"
         + "╨╤╥╙╘╒╓╫╪┘┌█▄▌▐▀"
         + "\0\0\0\0\0\0\0\0\0\0\0\0\0∅∈\0"
         + "≡±≥≤⌠⌡÷≈°∙·√ⁿ²■\0";
   /** RGB of the 16 color codes ({@code 0-9a-f}), from 1.16 {@code TextFormatting}. */
   private static final int[] CODE_COLORS = {
      0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
      0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
   };
   private static final int SPACE_ADVANCE = 4;
   private static final int MISSING_ADVANCE = 6;

   private static Texture sheet;
   private static int cellWidth;
   private static int cellHeight;
   private static int[] advances;

   public final int field31945;

   public DefaultClientFont(int var1) {
      super(new Font("Arial", 0, var1), false);
      this.field31945 = var1;
   }

   @Override
   public int getWidth(String var1) {
      return vanillaWidth(var1) * this.field31945;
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
      GL11.glPushMatrix();
      GL11.glScalef((float)this.field31945, (float)this.field31945, 0.0F);
      GL11.glTranslatef(-x / (float)this.field31945, -y / (float)this.field31945 + 1.0F, 0.0F);
      renderString(string, x, y, new java.awt.Color(color.r, color.g, color.b, color.a).getRGB());
      GL11.glPopMatrix();
   }

   @Override
   public void drawString(float x, float y, String string) {
      this.drawString(x, y, string, Color.white);
   }

   /** 1.16 {@code FontRenderer.getStringWidth}: sum of advances, section-sign pairs excluded. */
   private static int vanillaWidth(String text) {
      if (text == null) {
         return 0;
      }

      ensureLoaded();
      int width = 0;
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '§') {
            i++;
         } else {
            width += advance(c);
         }
      }

      return width;
   }

   /** 1.16 {@code FontRenderer.renderString(text, x, y, color, identity, false, false)} with the "text" render type. */
   private static void renderString(String text, float x, float y, int argb) {
      ensureLoaded();
      if ((argb & 0xFC000000) == 0) {
         argb |= 0xFF000000;
      }

      float alpha = (float)(argb >> 24 & 0xFF) / 255.0F;
      float red = (float)(argb >> 16 & 0xFF) / 255.0F;
      float green = (float)(argb >> 8 & 0xFF) / 255.0F;
      float blue = (float)(argb & 0xFF) / 255.0F;

      RenderSystem116.enableTexture();
      sheet.bind();
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
      RenderSystem116.enableAlphaTest();
      RenderSystem116.alphaFunc(GL11.GL_GREATER, 0.003921569F);
      RenderSystem116.enableBlend();
      RenderSystem116.blendFuncSeparate(
         RenderSystem116.SourceFactor.SRC_ALPHA, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA,
         RenderSystem116.SourceFactor.ONE, RenderSystem116.DestFactor.ONE_MINUS_SRC_ALPHA
      );

      float sheetWidth = (float)sheet.getTextureWidth();
      float sheetHeight = (float)sheet.getTextureHeight();
      float penX = x;
      GL11.glBegin(GL11.GL_QUADS);
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '§') {
            if (i + 1 < text.length()) {
               int code = "0123456789abcdef".indexOf(Character.toLowerCase(text.charAt(i + 1)));
               int rgb = code >= 0 ? CODE_COLORS[code] : (Character.toLowerCase(text.charAt(i + 1)) == 'r' ? argb : -1);
               if (rgb != -1) {
                  red = (float)(rgb >> 16 & 0xFF) / 255.0F;
                  green = (float)(rgb >> 8 & 0xFF) / 255.0F;
                  blue = (float)(rgb & 0xFF) / 255.0F;
               }
            }

            i++;
            continue;
         }

         int cell = c == 0 || c == ' ' ? -1 : ASCII_CHARS.indexOf(c);
         if (cell >= 0) {
            // TexturedGlyph.render: x .. x + cellWidth, y + (bearingY - 3) .. + cellHeight, bearingY = 3 + 7 - ascent.
            float u0 = ((float)(cell % 16 * cellWidth) + 0.01F) / sheetWidth;
            float v0 = ((float)(cell / 16 * cellHeight) + 0.01F) / sheetHeight;
            float u1 = ((float)(cell % 16 * cellWidth) + 0.01F + (float)cellWidth) / sheetWidth;
            float v1 = ((float)(cell / 16 * cellHeight) + 0.01F + (float)cellHeight) / sheetHeight;
            GL11.glColor4f(red, green, blue, alpha);
            GL11.glTexCoord2f(u0, v0);
            GL11.glVertex2f(penX, y);
            GL11.glTexCoord2f(u0, v1);
            GL11.glVertex2f(penX, y + (float)cellHeight);
            GL11.glTexCoord2f(u1, v1);
            GL11.glVertex2f(penX + (float)cellWidth, y + (float)cellHeight);
            GL11.glTexCoord2f(u1, v0);
            GL11.glVertex2f(penX + (float)cellWidth, y);
         }

         penX += (float)advance(c);
      }

      GL11.glEnd();
      RenderSystem116.disableAlphaTest();
      RenderSystem116.defaultAlphaFunc();
      RenderSystem116.disableBlend();
      RenderSystem116.defaultBlendFunc();
   }

   private static int advance(char c) {
      if (c == ' ') {
         return SPACE_ADVANCE;
      }

      int cell = c == 0 ? -1 : ASCII_CHARS.indexOf(c);
      return cell >= 0 ? advances[cell] : MISSING_ADVANCE;
   }

   private static synchronized void ensureLoaded() {
      if (advances != null) {
         return;
      }

      BufferedImage image;
      try (InputStream in = DefaultClientFont.class.getClassLoader().getResourceAsStream(ASCII_SHEET)) {
         if (in == null) {
            throw new IllegalStateException("Missing " + ASCII_SHEET);
         }

         image = ImageIO.read(in);
      } catch (IOException e) {
         throw new IllegalStateException("Unable to read " + ASCII_SHEET, e);
      }

      try (InputStream in = DefaultClientFont.class.getClassLoader().getResourceAsStream(ASCII_SHEET)) {
         sheet = TextureLoader.getTexture("PNG", in);
      } catch (IOException e) {
         throw new IllegalStateException("Unable to load " + ASCII_SHEET, e);
      }

      cellWidth = image.getWidth() / 16;
      cellHeight = image.getHeight() / 16;
      // Scale is height 8 / cell height, 1 for the 128x128 sheet; advance = (int) (0.5 + width * scale) + 1.
      float scale = 8.0F / (float)cellHeight;
      int[] result = new int[256];
      for (int cell = 0; cell < 256; cell++) {
         result[cell] = (int)(0.5 + (double)((float)glyphWidth(image, cell % 16, cell / 16) * scale)) + 1;
      }

      advances = result;
   }

   /** 1.16 {@code TextureGlyphProvider.Factory.getCharacterWidth}: rightmost column with alpha above 16, plus one. */
   private static int glyphWidth(BufferedImage image, int column, int row) {
      int i;
      for (i = cellWidth - 1; i >= 0; i--) {
         int x = column * cellWidth + i;
         for (int k = 0; k < cellHeight; k++) {
            int y = row * cellHeight + k;
            if ((image.getRGB(x, y) >>> 24 & 255) > 16) {
               return i + 1;
            }
         }
      }

      return i + 1;
   }
}
