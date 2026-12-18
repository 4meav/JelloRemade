package com.mentalfrostbyte.jello.gui.impl.classic.altmanager.submenus;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.impl.classic.altmanager.ClassicAltScreen;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.AltManagerButton;
import com.mentalfrostbyte.jello.gui.impl.classic.clickgui.buttons.Input;
import com.mentalfrostbyte.jello.managers.AccountManager;
import com.mentalfrostbyte.jello.gui.impl.others.MicrosoftLoginFlow;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.MicrosoftLogin;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;

public class AddAltScreen extends Screen {
   public Input field21116;
   public AltManagerButton field21118;
   public AltManagerButton field21119;
   public AltManagerButton field21120;
   public AccountManager field21121 = Client.getInstance().accountManager;
   private String field21122 = "§7Idle...";
   private MicrosoftLoginFlow microsoftLogin;

   public AddAltScreen() {
      super("Alt Manager");
      this.setListening(false);
      int var3 = 400;
      int var4 = 114;
      int var5 = (this.getWidthA() - var3) / 2;
      // PORT: Microsoft dropped password logins. The field takes an offline name; Microsoft alts come from the
      // "Microsoft login" button (was "Import user:pass"), which runs the device code in the browser.
      this.addToList(
         this.field21116 = new Input(this, "username", var5, var4, var3, 45, Input.field20741, "", JelloText.t("screens.classicAlt.username", "Username"), ResourceRegistry.DefaultClientFont)
      );
      var4 += 80;
      var4 += 190;
      this.addToList(this.field21118 = new AltManagerButton(this, "login", var5, var4, var3, 40, JelloText.t("screens.common.login", "Login"), ClientColors.MID_GREY.getColor()));
      var4 += 50;
      this.addToList(this.field21119 = new AltManagerButton(this, "back", var5, var4, var3, 40, JelloText.t("screens.common.back", "Back"), ClientColors.MID_GREY.getColor()));
      var4 += 50;
      this.addToList(this.field21120 = new AltManagerButton(this, "import", var5, var4, var3, 40, JelloText.t("screens.classicAlt.microsoftLogin", "Microsoft login"), ClientColors.MID_GREY.getColor()));
      this.field21118.onClick((var1, var2) -> {
         String name = this.field21116.getText();
         if (!Account.isValidOfflineName(name)) {
            this.field21122 = "§c" + JelloText.t("screens.classicAlt.altFailed", "Alt failed!");
            return;
         }

         Account var3x = Account.offline(name);
         this.field21121.updateAccount(var3x);
         this.field21122 = JelloText.t("screens.classicAlt.altAddedOffline", "Alt added. ({0} - offline name)", var3x.getEmail());
      });
      this.field21119.onClick((var0, var1) -> this.close());
      this.field21120.onClick((var1, var2) -> {
         if (this.microsoftLogin != null) {
            this.microsoftLogin.cancel();
         }

         this.field21122 = "§b" + JelloText.t("screens.classicAlt.openingLogin", "Opening Microsoft login...");
         this.microsoftLogin = MicrosoftLoginFlow.start(true, new MicrosoftLoginFlow.Listener() {
            @Override
            public void onCode(MicrosoftLogin.DeviceCode code) {
               AddAltScreen.this.field21122 = "§b" + JelloText.t("screens.classicAlt.enterCode", "Enter {0} at {1}", code.userCode(), code.verificationUri());
            }

            @Override
            public void onSuccess(Account account) {
               AddAltScreen.this.field21122 = JelloText.t("screens.classicAlt.altAdded", "Alt added. ({0})", account.getKnownName());
            }

            @Override
            public void onFailure(String message) {
               AddAltScreen.this.field21122 = "§c" + message;
            }
         });
      });
   }

   private void close() {
      if (this.microsoftLogin != null) {
         this.microsoftLogin.cancel();
      }

      Client.getInstance().guiManager.handleScreen(new ClassicAltScreen());
   }

   @Override
   public void draw(float partialTicks) {
      RenderUtil.drawImage(0.0F, 0.0F, (float)this.getWidthA(), (float)this.getHeightA(), Resources.mainmenubackground);
      RenderUtil.drawRoundedRect(0.0F, 0.0F, (float)this.getWidthA(), (float)this.getHeightA(), RenderUtil2.applyAlpha(ClientColors.PALE_RED.getColor(), 0.1F));
      RenderUtil.drawRoundedRect(0.0F, 0.0F, (float)this.getWidthA(), (float)this.getHeightA(), RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.95F));
      RenderUtil.drawString(
         ResourceRegistry.DefaultClientFont, (float)(this.getWidthA() / 2), 38.0F, JelloText.t("screens.classicAlt.addAlt", "Add Alt"), ClientColors.LIGHT_GREYISH_BLUE.getColor(), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.field14488
      );
      RenderUtil.drawString(
         ResourceRegistry.DefaultClientFont,
         (float)(this.getWidthA() / 2),
         58.0F,
         this.field21122,
         ClientColors.LIGHT_GREYISH_BLUE.getColor(),
         FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
         FontSizeAdjust.field14488,
         true
      );
      super.draw(partialTicks);
   }

   @Override
   public void keyPressed(int keyCode) {
      super.keyPressed(keyCode);
      if (keyCode == 256) {
         this.close();
      }
   }
}
