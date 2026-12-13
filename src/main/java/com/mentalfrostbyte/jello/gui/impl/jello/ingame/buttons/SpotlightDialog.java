package com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.client.render.Resources;

/**
 * The 1.16 Spotlight bar: a rounded white bar with the search icon and the "Search..." field, drawn as in 1.16. The
 * results, Return and the rest live in {@code SpotlightScreen}; the bar only draws the ghost completion it is given.
 */
public class SpotlightDialog extends Element {
   public TextField query;
   /** The grey completion drawn under the typed text ("KillAura - Enabled"), or null. Set by the Spotlight. */
   public String ghost;

   public SpotlightDialog(CustomGuiScreen screen, String iconName, int var3, int var4, int width, int height, boolean var7) {
      super(screen, iconName, var3, var4, width, height, var7);
      this.addToList(this.query = new TextField(this, "search", 50, 0, width - 60, height - 2, TextField.field20741, "", "Search..."));
      this.query.setRoundedThingy(false);
   }

   @Override
   public void draw(float partialTicks) {
      this.query.setFocused(true);
      int var4 = 10;
      RenderUtil.drawRoundedRect(
         (float)(this.xA + var4 / 2),
         (float)(this.yA + var4 / 2),
         (float)(this.widthA - var4),
         (float)(this.heightA - var4),
         9.0F,
         partialTicks * 0.9F
      );
      RenderUtil.drawRoundedRect(
         (float)(this.xA + var4 / 2),
         (float)(this.yA + var4 / 2),
         (float)(this.widthA - var4),
         (float)(this.heightA - var4),
         30.0F,
         partialTicks * 0.4F
      );
      RenderUtil.drawRoundedRect(
         (float)this.xA,
         (float)this.yA,
         (float)this.widthA,
         (float)this.heightA,
         (float)var4,
         RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.97F)
      );
      RenderUtil.drawImage(
         (float)(this.xA + 20),
         (float)(this.yA + 20),
         20.0F,
         20.0F,
         Resources.searchPNG,
         RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.3F)
      );
      if (this.ghost != null && !this.ghost.isEmpty()) {
         RenderUtil.drawString(
            this.query.getFont(),
            (float)(this.xA + 54),
            (float)(this.yA + 14),
            this.ghost,
            RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.25F)
         );
      }

      super.draw(partialTicks);
   }
}
