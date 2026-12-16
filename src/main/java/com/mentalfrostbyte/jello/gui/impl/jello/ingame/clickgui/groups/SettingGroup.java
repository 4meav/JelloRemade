package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups;

import com.mentalfrostbyte.jello.gui.base.animations.Spring;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels.SettingPanel;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class SettingGroup extends Element {
   /** The popup's alpha and scale (0.8 + 0.2 * value): springs open with overshoot, settles closed on field20671. */
   public final Spring presence = new Spring(Spring.BOUNCY);
   /** How far the ClickGUI panels behind recede (ClickGuiScreen.draw). */
   public final Spring backdrop = new Spring(Spring.BOUNCY);
   public int y;
   public int x;
   public int width;
   public int height;
   public SettingPanel field20668;
   public final Module module;
   public boolean field20671 = false;

   public SettingGroup(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Module var7) {
      super(var1, var2, var3, var4, var5, var6, false);
      this.width = 500;
      this.height = (int)Math.min(600.0F, (float)var6 * 0.7F);
      this.x = (var5 - this.width) / 2;
      this.y = (var6 - this.height) / 2 + 20;
      this.module = var7;
      int var10 = 10;
      int var11 = 59;
      this.addToList(
         this.field20668 = new SettingPanel(
            this, "mods", this.x + var10, this.y + var11, this.width - var10 * 2, this.height - var11 - var10, var7
         )
      );
      this.setListening(false);
      // Start the open here, after building the settings (which can take a frame or more), so it plays from 0.
      this.presence.setTarget(1.0F);
      this.backdrop.setTarget(1.0F);
   }

   @Override
   public void updatePanelDimensions(int newHeight, int newWidth) {
      if (this.method13212()
         && (newHeight < this.x || newWidth < this.y || newHeight > this.x + this.width || newWidth > this.y + this.height)) {
         this.field20671 = true;
      }

      if (this.field20671) {
         this.presence.setTarget(0.0F, Spring.SNAPPY);
         this.backdrop.setTarget(0.0F, Spring.SNAPPY);
         this.morph.setTarget(0.0F);
      }

      super.updatePanelDimensions(newHeight, newWidth);
   }

   /**
    * Shared-element transition (user polish list): the screen rectangle of the module row the popup grows out of
    * and shrinks back into, or null for the old scale-and-fade.
    */
   private int[] source;
   /** 0 = the popup box covers the source row, 1 = the box is at its full size. */
   private final Spring morph = new Spring(Spring.GENTLE);

   /** Grows the popup out of a module row at (x, y, width, height) in screen coordinates. */
   public void expandFrom(int x, int y, int width, int height) {
      this.source = new int[]{x, y, width, height};
      this.morph.snapTo(0.0F);
      this.morph.setTarget(1.0F);
   }

   /** True once a closing popup has faded out (and shrunk back into its row) and can be removed. */
   public boolean isClosed() {
      return this.field20671 && this.presence.get() <= 0.02F && (this.source == null || this.morph.get() <= 0.02F);
   }

   private boolean method13084(String var1, String var2) {
      return var1 == null || var1 == "" || var2 == null || var2.toLowerCase().contains(var1.toLowerCase());
   }

   private boolean method13085(String var1, String var2) {
      return var1 == null || var1 == "" || var2 == null || var2.toLowerCase().startsWith(var1.toLowerCase());
   }

   @Override
   public void draw(float partialTicks) {
      if (this.source != null) {
         this.drawFromRow();
         return;
      }

      float var4 = this.presence.get();
      partialTicks = Math.max(0.0F, Math.min(1.0F, var4));
      this.method13279(0.8F + var4 * 0.2F, 0.8F + var4 * 0.2F);
      GuiUx.rect(
         (float)this.xA,
         (float)this.yA,
         (float)this.widthA,
         (float)this.heightA,
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F * partialTicks)
      );
      super.method13224();
      this.drawCard(this.x, this.y, this.width, this.height, 10.0F, partialTicks);
      GuiUx.text(
         ResourceRegistry.JelloMediumFont40,
         (float)this.x,
         (float)(this.y - 60),
         this.module.getName(),
              RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks)
      );
      RenderUtil.startScissor((float)this.x, (float)this.y, (float)(this.width - 30), (float)this.height);
      GuiUx.text(
         ResourceRegistry.JelloLightFont20,
         (float)(30 + this.x),
         (float)(30 + this.y),
         this.module.getDescription(),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), partialTicks * 0.7F)
      );
      RenderUtil.restoreScissor();
      super.draw(partialTicks);
   }

   /**
    * {@link #draw} for a popup opened from a module row: the white box morphs from the row's rectangle to its own
    * (corners rounding up to the old 10 px), the backdrop darkens with it, and the title, description and settings
    * fade in over the last 30% of the morph. Closing runs the same motion backwards into the row.
    */
   private void drawFromRow() {
      float m = Math.max(0.0F, Math.min(1.0F, this.morph.get()));
      float content = Math.max(0.0F, Math.min(1.0F, (m - 0.7F) / 0.3F));
      this.method13279(1.0F, 1.0F);
      GuiUx.rect(
         (float)this.xA,
         (float)this.yA,
         (float)this.widthA,
         (float)this.heightA,
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F * m)
      );
      super.method13224();
      float boxX = lerp(this.source[0], this.x, m);
      float boxY = lerp(this.source[1], this.y, m);
      float boxWidth = lerp(this.source[2], this.width, m);
      float boxHeight = lerp(this.source[3], this.height, m);
      this.drawCard(boxX, boxY, boxWidth, boxHeight, Math.max(1.0F, 10.0F * m), Math.min(1.0F, m * 4.0F));
      if (content <= 0.0F) {
         return;
      }

      GuiUx.text(
         ResourceRegistry.JelloMediumFont40,
         (float)this.x,
         (float)(this.y - 60),
         this.module.getName(),
              RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), content)
      );
      RenderUtil.startScissor((float)this.x, (float)this.y, (float)(this.width - 30), (float)this.height);
      GuiUx.text(
         ResourceRegistry.JelloLightFont20,
         (float)(30 + this.x),
         (float)(30 + this.y),
         this.module.getDescription(),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), content * 0.7F)
      );
      RenderUtil.restoreScissor();
      super.draw(content);
   }

   /** The popup's card: white with corners of {@code round} (up to 10); in Jello 6 rounder, over a popover shadow. */
   private void drawCard(float x, float y, float width, float height, float round, float alpha) {
      if (GuiUx.six()) {
         float radius = Math.max(1.0F, round / 10.0F * GuiUx.radius("glass"));
         GuiUx.shadow(x, y, width, height, radius, "popover", alpha);
         GuiUx.round(x, y, width, height, radius, GuiUx.alpha(GuiUx.palette().surface(), alpha));
      } else {
         GuiUx.round(x, y, width, height, round, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
      }
   }

   private static float lerp(float from, float to, float t) {
      return from + (to - from) * t;
   }
}
