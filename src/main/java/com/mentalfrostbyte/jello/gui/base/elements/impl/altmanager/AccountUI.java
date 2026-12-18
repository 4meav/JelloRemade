package com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.LoadingIndicator;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class AccountUI extends AnimatedIconPanel {
    public Account selectedAccount;
    private final LoadingIndicator loadingIndicator;
    private boolean refreshing = false;

    private final Animation field20803 = new Animation(814, 114, Animation.Direction.BACKWARDS);
    private float loadingProgress    = 0.0F;
    public Animation field20805 = new Animation(800, 300, Animation.Direction.BACKWARDS);
    private int errorState = 0;
    private int lastErrorState = 0;
    private int color = RenderUtil2.shiftTowardsOther(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor(), 20.0F);

    public AccountUI(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Account var7) {
        super(var1, var2, var3, var4, var5, var6, false);
        this.selectedAccount = var7;
        this.addToList(this.loadingIndicator = new LoadingIndicator(this, "loading", var5 - 50, 35, 30, 30));
        this.loadingIndicator.setHovered(false);
    }

    public void method13166(boolean var1) {
        this.method13167(var1, false);
    }

    public void method13167(boolean var1, boolean var2) {
        this.field20803.changeDirection(!var1 ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);
        if (var2) {
            this.field20803.updateStartTime(1.0F);
        }
    }

    public boolean method13168() {
        return this.field20803.getDirection() == Animation.Direction.FORWARDS;
    }

    @Override
    public void draw(float partialTicks) {
        this.method13225();
        this.color = RenderUtil2.shiftTowardsOther(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.DEEP_TEAL.getColor(), 2.0F);
        int var4 = ((ScrollableContentPanel) this.parent.getParent()).method13513();
        int var5 = Math.max(0, this.yA - var4);
        int var6 = Math.max(0, this.heightA + Math.min(100, this.yA - var4 - var5));
        float var7 = (float) Math.min(50, var6) / 50.0F;
        int var8 = this.getParent().getParent().getHeightA() + this.getParent().getParent().method13272();
        int var9 = 0;
        var5 += var4;
        if (var5 - var4 <= var8) {
            if (var7 != 0.0F) {
                GuiUx.floatingPanel(
                        this.xA,
                        var5,
                        this.widthA,
                        Math.max(20, var6),
                        RenderUtil2.applyAlpha(!this.method13212() ? ClientColors.LIGHT_GREYISH_BLUE.getColor() : this.color, var7)
                );
                RenderUtil.startScissor(this.xA, var5, this.xA + this.widthA + 20, var5 + var6, true);
                if (this.selectedAccount != null) {
                    this.drawAccountHead();
                    this.drawAccountUsername();
                    this.drawProxyTag();
                    this.method13171(var7);
                    if (this.field20803.calcPercent() > 0.0F && var6 > 55) {
                        GuiUx.image(
                                (float) (this.xA + this.getWidthA()),
                                (float) var5 + (float) (26 * var6) / 100.0F,
                                18.0F * this.field20803.calcPercent() * (float) var6 / 100.0F,
                                (float) (47 * var6) / 100.0F,
                                Resources.selectPNG,
                                !this.method13212() ? ClientColors.LIGHT_GREYISH_BLUE.getColor() : this.color
                        );
                    }

                    super.draw(partialTicks * var7);
                    RenderUtil.restoreScissor();
                }
            }
        } else {
            var9++;
        }
    }

    public void drawAccountHead() {
        GuiUx.pixels(
                (float) (this.xA + 13), (float) (this.yA + 13), 75.0F, 75.0F, this.selectedAccount.setHeadTexture(), ClientColors.LIGHT_GREYISH_BLUE.getColor()
        );
        GuiUx.innerShadow((float) (this.xA + 13), (float) (this.yA + 13), 75.0F, 75.0F, 20.0F, 1.0F);
        GuiUx.image(
                (float) (this.xA + 1),
                (float) this.yA,
                100.0F,
                100.0F,
                Resources.cerclePNG,
                !this.method13212() ? ClientColors.LIGHT_GREYISH_BLUE.getColor() : this.color
        );
    }

    public void drawAccountUsername() {
        // PORT: upstream branched on an empty password. Passwords are gone (Microsoft sessions instead), so offline is
        // isEmailAValidEmailFormat(), and the premium lines show the account kind where they showed the masked password.
        if (this.selectedAccount.isEmailAValidEmailFormat()) {
            GuiUx.text(
                    ResourceRegistry.JelloLightFont25, (float) (this.xA + 110), (float) (this.yA + 18), this.selectedAccount.getEmail(), ClientColors.DEEP_TEAL.getColor()
            );
            GuiUx.text(
                    ResourceRegistry.JelloLightFont14,
                    (float) (this.xA + 110),
                    (float) (this.yA + 50),
                    JelloText.t("screens.altmanager.usernameLine", "Username: {0}", this.selectedAccount.getEmail()),
                    ClientColors.MID_GREY.getColor()
            );
            GuiUx.text(
                    ResourceRegistry.JelloLightFont14, (float) (this.xA + 110), (float) (this.yA + 65), JelloText.t("screens.altmanager.offline", "Offline account"), ClientColors.MID_GREY.getColor()
            );
        } else {
            GuiUx.text(
                    ResourceRegistry.JelloLightFont25, (float) (this.xA + 110), (float) (this.yA + 18), this.selectedAccount.getKnownName(), ClientColors.DEEP_TEAL.getColor()
            );
            boolean isEmail = this.selectedAccount.needsMicrosoftLogin() && this.selectedAccount.getEmail().contains("@");
            if (isEmail) {
                GuiUx.text(
                        ResourceRegistry.JelloLightFont14,
                        (float) (this.xA + 110),
                        (float) (this.yA + 50),
                        JelloText.t("screens.altmanager.emailLine", "Email: {0}", this.selectedAccount.getEmail()),
                        ClientColors.MID_GREY.getColor()
                );
            } else {
                GuiUx.text(
                        ResourceRegistry.JelloLightFont14,
                        (float) (this.xA + 110),
                        (float) (this.yA + 50),
                        JelloText.t("screens.altmanager.tokenLine", "Token: {0}", "asdddddddddddddddddddddddddddddddddddddddddddd".replaceAll(".", Character.toString('·'))),
                        ClientColors.MID_GREY.getColor()
                );
            }

            GuiUx.text(
                    ResourceRegistry.JelloLightFont14,
                    (float) (this.xA + 110),
                    (float) (this.yA + 65),
                    this.selectedAccount.needsMicrosoftLogin() ? JelloText.t("screens.altmanager.needsLogin", "Needs Microsoft login") : JelloText.t("screens.altmanager.microsoftAccount", "Microsoft account"),
                    ClientColors.MID_GREY.getColor()
            );
        }
    }

    /** b5-proxy (board 03): "via Home SOCKS" at the right of a row whose account has a proxy; nothing otherwise. */
    private void drawProxyTag() {
        java.util.UUID uuid = Info.uuid(this.selectedAccount);
        if (uuid == null) {
            return;
        }
        com.mentalfrostbyte.jello.network.proxy.ProxyStore store = com.mentalfrostbyte.jello.network.proxy.ProxyStore.get();
        com.mentalfrostbyte.jello.network.proxy.ProxyEntry proxy = store.find(store.accountProxy(uuid));
        if (proxy == null) {
            return;
        }
        org.newdawn.slick.TrueTypeFont font = ResourceRegistry.JelloLightFont14;
        String text = com.mentalfrostbyte.jello.i18n.JelloText.t("proxy.ui.via", "via {0}", proxy.label());
        float h = 24;
        float w = com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi.tagWidth(font, h, text);
        com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi.tag(font, this.xA + this.widthA - 62 - w, this.yA + 50 - h / 2.0F, h, text, true, 1.0F);
    }

    public void method13171(float var1) {
        this.loadingProgress = this.loadingProgress + (this.refreshing ? 0.33333334F : -0.33333334F);
        this.loadingProgress = Math.min(1.0F, Math.max(0.0F, this.loadingProgress));
        this.errorState = Math.max(0, this.errorState - 1);
        float var4 = this.errorState <= 20 ? 20.0F : -20.0F;
        float var5 = (float) this.errorState >= var4 && (float) this.errorState <= (float) this.lastErrorState - var4 ? 1.0F : (float) this.errorState % var4 / var4;
        GuiUx.image(
                (float) (this.xA + this.widthA - 45),
                (float) (this.yA + 42),
                17.0F,
                17.0F,
                Resources.errorsPNG,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var5 * var1)
        );
        GuiUx.image(
                (float) (this.xA + this.widthA - 45),
                (float) (this.yA + 45),
                17.0F,
                13.0F,
                Resources.activePNG,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), this.loadingProgress * var1)
        );
    }

    public void setAccountListRefreshing(boolean refreshing) {
        this.refreshing = refreshing;
    }

    public void setErrorState(int errorCode) {
        this.errorState = errorCode;
        this.lastErrorState = errorCode;
    }

    public void setLoadingIndicator(boolean isLoading) {
        this.loadingIndicator.setHovered(isLoading);
    }
}
