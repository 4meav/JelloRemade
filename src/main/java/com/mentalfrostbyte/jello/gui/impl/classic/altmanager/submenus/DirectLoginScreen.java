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

public class DirectLoginScreen extends Screen {
   public Input emailOrUsername;
   public AltManagerButton loginButton;
   public AltManagerButton backButton;
   public AltManagerButton importButton;
   public AccountManager accountManager = Client.getInstance().accountManager;
   private String status = "§7Idle...";
   private MicrosoftLoginFlow microsoftLogin;

   public DirectLoginScreen() {
      super("Alt Manager");
      this.setListening(false);
      int var3 = 400;
      int var4 = 114;
      int var5 = (this.getWidthA() - var3) / 2;
      // PORT: as AddAltScreen: an offline name, or "Microsoft login" (was "Import user:pass") with the device code.
      this.addToList(
         this.emailOrUsername = new Input(this, "username", var5, var4, var3, 45, Input.field20741, "", JelloText.t("screens.classicAlt.username", "Username"), ResourceRegistry.DefaultClientFont)
      );
      var4 += 80;
      var4 += 190;
      this.addToList(this.loginButton = new AltManagerButton(this, "login", var5, var4, var3, 40, JelloText.t("screens.common.login", "Login"), ClientColors.MID_GREY.getColor()));
      var4 += 50;
      this.addToList(this.backButton = new AltManagerButton(this, "back", var5, var4, var3, 40, JelloText.t("screens.common.back", "Back"), ClientColors.MID_GREY.getColor()));
      var4 += 50;
      this.addToList(this.importButton = new AltManagerButton(this, "import", var5, var4, var3, 40, JelloText.t("screens.classicAlt.microsoftLogin", "Microsoft login"), ClientColors.MID_GREY.getColor()));
      this.loginButton.onClick((var1, var2) -> {
         this.status = "§b" + JelloText.t("screens.classicAlt.loggingIn", "Logging in...");
         Account account = Account.offline(this.emailOrUsername.getText());
         new Thread(() -> {
            if (!this.accountManager.login(account)) {
               this.status = "§c" + JelloText.t("screens.classicAlt.loginFailed", "Login failed!");
            } else {
               this.status = JelloText.t("screens.classicAlt.loggedInOffline", "Logged in. ({0} - offline name)", account.getEmail());
            }
         }).start();
      });
      this.backButton.onClick((var0, var1) -> this.close());
      this.importButton.onClick((var1, var2) -> {
         if (this.microsoftLogin != null) {
            this.microsoftLogin.cancel();
         }

         this.status = "§b" + JelloText.t("screens.classicAlt.openingLogin", "Opening Microsoft login...");
         // PORT: a Microsoft login is also saved as an alt (its session is the only way to log in again).
         this.microsoftLogin = MicrosoftLoginFlow.start(true, new MicrosoftLoginFlow.Listener() {
            @Override
            public void onCode(MicrosoftLogin.DeviceCode code) {
               DirectLoginScreen.this.status = "§b" + JelloText.t("screens.classicAlt.enterCode", "Enter {0} at {1}", code.userCode(), code.verificationUri());
            }

            @Override
            public void onSuccess(Account account) {
               DirectLoginScreen.this.status = "§b" + JelloText.t("screens.classicAlt.loggingIn", "Logging in...");
               new Thread(() -> DirectLoginScreen.this.status = DirectLoginScreen.this.accountManager.login(account)
                  ? JelloText.t("screens.classicAlt.loggedIn", "Logged in. ({0})", account.getKnownName())
                  : "§c" + JelloText.t("screens.classicAlt.loginFailed", "Login failed!")).start();
            }

            @Override
            public void onFailure(String message) {
               DirectLoginScreen.this.status = "§c" + message;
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
         ResourceRegistry.DefaultClientFont, (float)(this.getWidthA() / 2), 38.0F, JelloText.t("screens.classicAlt.addLogin", "Add Login"), ClientColors.LIGHT_GREYISH_BLUE.getColor(), FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.field14488
      );
      RenderUtil.drawString(
         ResourceRegistry.DefaultClientFont,
         (float)(this.getWidthA() / 2),
         58.0F,
         this.status,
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
