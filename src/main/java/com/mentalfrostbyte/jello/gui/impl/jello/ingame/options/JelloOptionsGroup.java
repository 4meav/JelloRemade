package com.mentalfrostbyte.jello.gui.impl.jello.ingame.options;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.CreditsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.network.chat.Component;

public class JelloOptionsGroup extends CustomGuiScreen {
   public JelloOptionsGroup(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
      super(var1, var2, var3, var4, var5, var6);
      this.setListening(false);
      ColorHelper var9 = ColorHelper.field27961.clone();
      var9.setPrimaryColor(ClientColors.LIGHT_GREYISH_BLUE.getColor());
      TextButton var10;
      this.addToList(var10 = new TextButton(this, "openKeybinds", var5 / 2 - 300, var6 - 80, 300, 38, var9, JelloText.t("screens.jelloOptions.openKeybinds", "Open Keybind Manager"), ResourceRegistry.JelloLightFont24));
      TextButton var11;
      this.addToList(var11 = new TextButton(this, "openGui", var5 / 2, var6 - 80, 300, 38, var9, JelloText.t("screens.jelloOptions.openGui", "Open Jello's Click GUI"), ResourceRegistry.JelloLightFont24));
      TextButton var12;
      this.addToList(var12 = new TextButton(this, "credits", var5 / 2 - 100, var6 - 280, 200, 38, var9, JelloText.t("screens.jelloOptions.credits", "Credits"), ResourceRegistry.JelloLightFont18));
      var10.onClick((var0, var1x) -> JelloOptions.showGUI(new KeyboardHolder(Component.literal("Keybind Manager"))));
      var11.onClick((var0, var1x) -> JelloOptions.showGUI(new ClickGuiHolder(Component.literal("Click GUI"))));
      var12.onClick((var0, var1x) -> JelloOptions.showGUI(new CreditsHolder(Component.literal("GuiCredits"))));
      this.row = checkboxRow(var5);
      Checkbox var13;
      this.addToList(var13 = new Checkbox(this, "guiBlurCheckBox", this.row[1], var6 - 220, 25, 25));
      var13.method13705(Client.getInstance().guiManager.getGuiBlur(), false);
      var13.onPress(var1x -> Client.getInstance().guiManager.setGuiBlur(var13.method13703()));
      Checkbox var14;
      this.addToList(var14 = new Checkbox(this, "guiBlurIngameCheckBox", this.row[3], var6 - 220, 25, 25));
      var14.method13705(Client.getInstance().guiManager.getHqIngameBlur(), false);
      var14.onPress(var1x -> Client.getInstance().guiManager.setHqIngameBlur(var14.method13703()));
      Checkbox menuBlur;
      this.addToList(menuBlur = new Checkbox(this, "menuBlurCheckBox", this.row[5], var6 - 220, 25, 25));
      menuBlur.method13705(Client.getInstance().guiManager.getMenuBlur(), false);
      menuBlur.onPress(var1x -> Client.getInstance().guiManager.setMenuBlur(menuBlur.method13703()));
      this.uiRow = uiRow(var5);
      this.uiRowTop = var6 - 32;
      UiChoice jello5;
      this.addToList(jello5 = new UiChoice(this, "jelloStyle5", this.uiRow[1], this.uiRowTop, var9, JelloUi.Style.JELLO5));
      jello5.onClick((var0, var1x) -> JelloUi.setStyle(JelloUi.Style.JELLO5));
      UiChoice jello6;
      this.addToList(jello6 = new UiChoice(this, "jelloStyle6", this.uiRow[2], this.uiRowTop, var9, JelloUi.Style.JELLO6));
      jello6.onClick((var0, var1x) -> JelloUi.setStyle(JelloUi.Style.JELLO6));
      Checkbox glass;
      this.addToList(glass = new Checkbox(this, "glassTintedCheckBox", this.uiRow[4], this.uiRowTop + 2, 25, 25));
      glass.method13705(JelloUi.isGlassTinted(), false);
      glass.onPress(var1x -> JelloUi.setGlassTinted(glass.method13703()));
   }

   private static String[] rowLabels() {
      return new String[]{JelloText.t("screens.jelloOptions.guiBlur", "GUI Blur: "), JelloText.t("screens.jelloOptions.gpu", "GPU Accelerated: "), JelloText.t("screens.jelloOptions.menuBlur", "Menu Blur: ")};
   }

   private static String uiLabel() {
      return JelloText.t("screens.jelloOptions.uiStyle", "Jello UI style: ");
   }

   private static String glassLabel() {
      return JelloText.t("screens.jelloOptions.glass", "Glass Tinted: ");
   }
   private static final int CHOICE_WIDTH = 78;
   private static final int CHOICE_HEIGHT = 28;

   /** x of: the "Jello UI style" label, the Jello 5 and Jello 6 choices, the "Glass Tinted" label and its box. */
   private final int[] uiRow;
   private final int uiRowTop;

   /** The row under the two bottom buttons, centred: which style, then whether its glass is tinted. */
   private static int[] uiRow(int width) {
      int label = ResourceRegistry.JelloLightFont20.getWidth(uiLabel()) + 2;
      int glass = ResourceRegistry.JelloLightFont20.getWidth(glassLabel()) + 2;
      int at = (width - (label + CHOICE_WIDTH * 2 + 4 + 24 + glass + 25)) / 2;
      int choices = at + label;
      int glassAt = choices + CHOICE_WIDTH * 2 + 4 + 24;
      return new int[]{at, choices, choices + CHOICE_WIDTH + 4, glassAt, glassAt + glass};
   }

   /** One half of the "Jello UI style" choice: a pill, filled when it is the chosen one, that clicks like a text button. */
   private static final class UiChoice extends TextButton {
      private final JelloUi.Style style;

      UiChoice(CustomGuiScreen parent, String name, int x, int y, ColorHelper color, JelloUi.Style style) {
         super(parent, name, x, y, CHOICE_WIDTH, CHOICE_HEIGHT, color, style.label(), ResourceRegistry.JelloLightFont18);
         this.style = style;
      }

      @Override
      public void updatePanelDimensions(int newHeight, int newWidth) {
         super.updatePanelDimensions(newHeight, newWidth);
         // The pill shows hover itself; the text button's underline would sit below it.
         this.lineAnim.changeDirection(Animation.Direction.BACKWARDS);
      }

      @Override
      public void draw(float partialTicks) {
         boolean chosen = JelloUi.style() == this.style;
         int fill = chosen ? -14047489 : ClientColors.LIGHT_GREYISH_BLUE.getColor();
         float alpha = chosen ? 1.0F : (this.method13298() ? 0.18F : 0.08F);
         RenderUtil.drawRoundedRect(
            (float)this.getXA(), (float)this.getYA(), (float)this.getWidthA(), (float)this.getHeightA(), 10.0F,
            RenderUtil2.applyAlpha(fill, alpha * partialTicks)
         );
         super.draw(partialTicks);
      }
   }

   /** Label and checkbox x for each entry of the checkbox row ({@link #rowLabels()}). */
   private final int[] row;

   /**
    * The checkbox row, centred: 1.16's "GUI Blur" and "GPU Accelerated", then "Menu Blur" (Sigma's blur behind the
    * pause menu and container screens). Each entry is its label, 2 px, the 25 px box; 16 px between entries.
    * Returns label x, box x for each, relative to the group.
    */
   private static int[] checkboxRow(int width) {
      int[] x = new int[rowLabels().length * 2];
      int total = 16 * (rowLabels().length - 1);
      for (String label : rowLabels()) {
         total += ResourceRegistry.JelloLightFont20.getWidth(label) + 2 + 25;
      }

      int at = (width - total) / 2;
      for (int i = 0; i < rowLabels().length; i++) {
         x[i * 2] = at;
         at += ResourceRegistry.JelloLightFont20.getWidth(rowLabels()[i]) + 2;
         x[i * 2 + 1] = at;
         at += 25 + 16;
      }

      return x;
   }

   @Override
   public void draw(float partialTicks) {
      this.method13463(this.xA + (this.getWidthA() - ResourceRegistry.JelloMediumFont40.getWidth("Jello")) / 2, this.yA + 10, partialTicks);
      Client.getInstance();
      String var4 = JelloText.t("screens.jelloOptions.version", "You're currently using Jello {0}", Client.FULL_VERSION);
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont20,
         (float)(this.xA + (this.getWidthA() - ResourceRegistry.JelloLightFont20.getWidth(var4)) / 2),
         (float)(this.yA + 70),
         var4,
         RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.4F * partialTicks)
      );
      String var5 = JelloText.t("screens.jelloOptions.guiBound", "Click GUI is currently bound to: {0} Key", RenderUtil.getKeyName(KeyManager.toGlfwKey(Client.getInstance().moduleManager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN))));
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont20,
         (float)(this.getXA() + (this.getWidthA() - ResourceRegistry.JelloLightFont20.getWidth(var5)) / 2),
         (float)(this.getYA() + this.getHeightA() - 180),
         var5,
              RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.6F * partialTicks)
      );
      String var6 = JelloText.t("screens.jelloOptions.configure", "Configure all your keybinds in the keybind manager!");
      RenderUtil.drawString(
         ResourceRegistry.JelloLightFont14,
         (float)(this.getXA() + (this.getWidthA() - ResourceRegistry.JelloLightFont14.getWidth(var6)) / 2),
         (float)(this.getYA() + this.getHeightA() - 150),
         var6,
              RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.4F * partialTicks)
      );
      for (int i = 0; i < rowLabels().length; i++) {
         RenderUtil.drawString(
            ResourceRegistry.JelloLightFont20,
            (float)(this.getXA() + this.row[i * 2]),
            (float)(this.getYA() + this.getHeightA() - 221),
            rowLabels()[i],
            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F * partialTicks)
         );
      }
      for (int[] label : new int[][]{{this.uiRow[0], 0}, {this.uiRow[3], 1}}) {
         RenderUtil.drawString(
            ResourceRegistry.JelloLightFont20,
            (float)(this.getXA() + label[0]),
            (float)(this.getYA() + this.uiRowTop + 2),
            label[1] == 0 ? uiLabel() : glassLabel(),
            RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F * partialTicks)
         );
      }
      super.draw(partialTicks);
   }

   private void method13463(int var1, int var2, float var3) {
      // just "Jello" (1.16 drew "for Sigma" after it), centred by the caller
      RenderUtil.drawString(ResourceRegistry.JelloMediumFont40, (float)var1, (float)(var2 + 1), "Jello", RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var3));
   }
}
