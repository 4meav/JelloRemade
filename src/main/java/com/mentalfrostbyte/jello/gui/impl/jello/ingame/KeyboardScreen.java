package com.mentalfrostbyte.jello.gui.impl.jello.ingame;

import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Keyboard;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.system.math.smoothing.EasingFunctions;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.keybind.*;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.panels.ModsPanel;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import org.newdawn.slick.opengl.Texture;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Date;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class KeyboardScreen extends Screen {
   private static final Minecraft field20953 = Minecraft.getInstance();
   private Texture field20954;
   public Date field20955;
   public PopOver field20956;
   public Keyboard field20957;
   public boolean field20958 = false;
   public boolean field20959;
   public ModsPanel field20960;
   public int field20961;
   public boolean field20962;
   private boolean field20963;
   private boolean field20964;

   public KeyboardScreen() {
      super("KeybindManager");
      this.field20955 = new Date();
      this.addToList(this.field20957 = new Keyboard(this, "keyboard", (this.widthA - 1060) / 2, (this.heightA - 357) / 2));
      this.field20957.method13279(0.4F, 0.4F);
      this.field20957
         .onPress(
            var2 -> {
               boolean var5 = false;

               for (CustomGuiScreen var7 : this.getChildren()) {
				   if (var7 instanceof PopOver) {
					   var5 = true;
					   break;
				   }
               }

               if (this.field20957.field20696 == this.field20961 && var5) {
                  this.method13333();
               } else {
                  int[] var8 = this.field20957.method13105(this.field20957.field20696);
                  String var9 = RenderUtil.getKeyName(this.field20957.field20696);
                  this.field20956 = new PopOver(
                     this, "popover", this.field20957.getXA() + var8[0], this.field20957.getYA() + var8[1], this.field20957.field20696, var9
                  );
                  this.field20956.onPress(var1x -> this.method13329(this.field20957));
                  this.field20956.method13713(var1x -> {
                     var1x.setReAddChildren(false);
                     this.method13331();
                  });
                  this.field20961 = this.field20957.field20696;
               }
            }
         );
      RenderUtil2.blur();
   }

   public static ArrayList<Class6984> method13328() {
      ArrayList var2 = new ArrayList();

      for (Module var4 : Client.getInstance().moduleManager.getModuleMap().values()) {
         var2.add(new Class6984(var4));
      }

      for (String screen : GuiManager.bindableScreenNames()) {
         var2.add(new Class6984(screen));
      }

      for (String profile : bindableProfiles()) {
         var2.add(Class6984.forProfile(profile));
      }

      return var2;
   }

   /**
    * Profiles offered as bind targets: none while there is only one (nothing to switch to), so a user without extra
    * profiles sees the old list. A profile that already has a key is always listed, so its bind shows on the keyboard.
    */
   public static java.util.List<String> bindableProfiles() {
      java.util.List<String> names = new ArrayList<>();
      com.mentalfrostbyte.jello.managers.ProfileManager profiles = com.mentalfrostbyte.jello.managers.ProfileManager.current();
      if (profiles == null) {
         return names;
      }
      boolean several = profiles.getAllConfigs().size() > 1;
      for (com.mentalfrostbyte.jello.managers.util.profile.Profile profile : profiles.getAllConfigs()) {
         if (several || Client.getInstance().moduleManager.getKeyManager().getKeybindForProfile(profile.profileName) != null) {
            names.add(profile.profileName);
         }
      }
      return names;
   }

   private void method13329(Keyboard var1) {
      this.runThisOnDimensionUpdate(new Class635(this, var1));
   }

   private void method13330() {
      this.runThisOnDimensionUpdate(new Class544(this, this));
   }

   private void method13331() {
      this.runThisOnDimensionUpdate(new Class1533(this, this));
   }

   private void method13332() {
      this.runThisOnDimensionUpdate(new Class543(this, this));
   }

   private void method13333() {
      this.runThisOnDimensionUpdate(new Class1376(this, this));
   }

   @Override
   public void updatePanelDimensions(int newHeight, int newWidth) {
      if (this.method13212()) {
         this.field20957.method13242();
         this.clearChildren();
         this.field20961 = 0;
         this.field20956 = null;
      }

      if (this.field20956 != null) {
         this.field20957.method13242();
         this.clearChildren();
         this.addToList(this.field20956);
         this.field20956 = null;
      }

      super.updatePanelDimensions(newHeight, newWidth);
      this.setListening(false);
   }

   @Override
   public int getFPS() {
      return 60;
   }

   @Override
   public void keyPressed(int keyCode) {
      super.keyPressed(keyCode);
      if (keyCode == 256) {
         RenderUtil2.resetShaders();
         if (!KeyboardHolder.goBack()) {
            field20953.gui.setScreen(null);
         }
      }
   }

   @Override
   public void draw(float partialTicks) {
      partialTicks = (float)Math.min(200L, new Date().getTime() - this.field20955.getTime()) / 200.0F;
      float var4 = EasingFunctions.easeOutBack(partialTicks, 0.0F, 1.0F, 1.0F);
      this.method13279(0.8F + var4 * 0.2F, 0.8F + var4 * 0.2F);
      float var5 = 0.25F * partialTicks;
      GuiUx.rect(
         (float)this.xA,
         (float)this.yA,
         (float)(this.xA + this.widthA),
         (float)(this.yA + this.heightA),
              RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), var5)
      );
      super.method13224();
      GuiUx.text(
         ResourceRegistry.JelloMediumFont40,
         (float)((this.widthA - 1060) / 2),
         (float)((this.heightA - 357) / 2 - 90),
         JelloText.t("screens.keybinds.title", "Keybind Manager"),
         ClientColors.LIGHT_GREYISH_BLUE.getColor()
      );
      super.draw(partialTicks);
   }

   // $VF: synthetic method
   public static int method13337(KeyboardScreen var0) {
      return var0.widthA;
   }

   // $VF: synthetic method
   public static int method13338(KeyboardScreen var0) {
      return var0.heightA;
   }

   // $VF: synthetic method
   public static void method13339(KeyboardScreen var0) {
      var0.method13332();
   }
}
