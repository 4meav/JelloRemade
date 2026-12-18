package com.mentalfrostbyte.jello.gui.combined.holders;

import com.mentalfrostbyte.jello.gui.combined.impl.SwitchScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The vanilla title screen used in NOADDONS mode, with Jello's corner label. The label opens the mode-select screen
 * (lane b5-splash): with "Remember my choice" on, it is the No Addons player's way back to Jello.
 */
public class NoAddonHolder extends TitleScreen {
   private static final int LABEL_X = 87;

   private String label() {
      return JelloText.t("noaddons.label", "No Addons - JELLO");
   }

   private boolean overLabel(double x, double y) {
      return x >= LABEL_X && x < LABEL_X + this.font.width(this.label()) && y >= this.height - 11 && y < this.height;
   }

   @Override
   public void extractRenderState(GuiGraphicsExtractor graphics, int var2, int var3, float delta) {
      super.extractRenderState(graphics, var2, var3, delta);
      float alpha = this.overLabel(var2, var3) ? 0.8F : 0.4F;
      graphics.text(this.font, this.label(), LABEL_X, this.height - 10, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
      // PORT: the old GL11 push/translate/scale wrapped a vanilla drawString, so it moves to the
      // vanilla pose stack.
      graphics.pose().pushMatrix();
      graphics.pose().translate(88.0F, (float)(this.height - 10));
      graphics.pose().scale(0.5F, 0.5F);
      graphics.pose().translate(-88.0F, (float)(-(this.height - 10)));
      graphics.text(this.font, "PROD", 280, this.height - 10, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
      graphics.pose().popMatrix();
   }

   @Override
   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (event.button() == 0 && this.overLabel(event.x(), event.y())) {
         SigmaScreenHost.open(new SwitchScreen());
         return true;
      }
      return super.mouseClicked(event, doubleClick);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }
}
