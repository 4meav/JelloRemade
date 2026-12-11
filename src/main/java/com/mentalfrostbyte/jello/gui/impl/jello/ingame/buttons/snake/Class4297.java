package com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.snake;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.util.system.render.ScreenDimension;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class Class4297 extends AnimatedIconPanel {
   private static String[] field20816;
   public Minecraft field20817 = Minecraft.getInstance();
   public Class8455 field20818;
   /** When the snake last stepped (SigmaClock, so capture mode steps it on the capture clock). */
   public long field20819 = SigmaClock.millis();
   public int field20820;

   public Class4297(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, int var7) {
      super(var1, var2, var3, var4, 100, 100, false);
      this.field20818 = new Class8455(var5, var6);
      this.widthA = var5 * var7;
      this.heightA = var6 * var7;
      this.field20820 = var7;
   }

   @Override
   public void draw(float partialTicks) {
      if (SigmaClock.millis() - this.field20819 > 70L) {
         this.field20819 = SigmaClock.millis();
         this.field20818.method29728();
      }

      GL11.glPushMatrix();
      GL11.glTranslatef((float)this.xA, (float)this.yA, 0.0F);
      RenderUtil.drawRoundedRect2(0.0F, 0.0F, (float)this.getWidthA(), (float)this.getHeightA(), ClientColors.DEEP_TEAL.getColor());
      RenderUtil.drawRoundedButton(
         (float)(this.field20818.method29736().width * this.field20820),
         (float)(this.field20818.method29736().height * this.field20820),
         (float)this.field20820,
         (float)this.field20820,
         5.0F,
         ClientColors.PALE_ORANGE.getColor()
      );

      for (ScreenDimension var5 : this.field20818.method29737().method29655()) {
         RenderUtil.drawRoundedRect2(
            (float)(var5.width * this.field20820),
            (float)(var5.height * this.field20820),
            (float)this.field20820,
            (float)this.field20820,
            ClientColors.LIGHT_GREYISH_BLUE.getColor()
         );
      }

      GL11.glPopMatrix();
      super.draw(partialTicks);
   }

   /** The mapping's bound key in the old GLFW codes Sigma screens receive (the host converts with {@link GLFW#fromSdlKey}). */
   private static int boundKey(KeyMapping mapping) {
      InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
      return bound.getType() == InputConstants.Type.KEYBOARD ? GLFW.fromSdlKey(bound.getValue()) : GLFW.GLFW_KEY_UNKNOWN;
   }

   public int method13179() {
      return this.field20818.method29737().method29655().size();
   }

   @Override
   public void keyPressed(int keyCode) {
      super.keyPressed(keyCode);
      if (keyCode != boundKey(this.field20817.options.keyUp)) {
         if (keyCode != boundKey(this.field20817.options.keyDown)) {
            if (keyCode != boundKey(this.field20817.options.keyLeft)) {
               if (keyCode == boundKey(this.field20817.options.keyRight)) {
                  this.field20818.method29737().method29653(Class2097.field13664);
               }
            } else {
               this.field20818.method29737().method29653(Class2097.field13663);
            }
         } else {
            this.field20818.method29737().method29653(Class2097.field13662);
         }
      } else {
         this.field20818.method29737().method29653(Class2097.field13661);
      }
   }
}
