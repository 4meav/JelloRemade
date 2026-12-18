package com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyPicker;
import com.mentalfrostbyte.jello.gui.impl.jello.proxy.ProxyUi;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyStore;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import org.jetbrains.annotations.Nullable;

public class Info extends AnimatedIconPanel {
    private Account field20813 = null;
    private final List<Ban> field20814 = new ArrayList<Ban>();
    private float field20815 = 0.0F;
    /** b5-proxy (board 03): room under the name for the account's proxy; the ban cards start under it. */
    private static final int PROXY_BLOCK = 100;
    private boolean pickerOpen;

    public Info(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
        super(var1, var2, var3, var4, var5, var6, false);
    }

    public void handleSelectedAccount(Account var1) {
        this.field20813 = var1;

        for (Ban var5 : this.field20814) {
            this.method13234(var5);
        }

        if (var1 != null) {
            List<com.mentalfrostbyte.jello.managers.util.account.microsoft.Ban> var11 = new ArrayList();

            for (com.mentalfrostbyte.jello.managers.util.account.microsoft.Ban var6 : var1.getBans()) {
                var11.add(var6);
            }

            Collections.reverse(var11);
            int var13 = 0;
            int var14 = 90;
            int var7 = 14;

            for (com.mentalfrostbyte.jello.managers.util.account.microsoft.Ban var9 : var11) {
                if (var9.getServer() != null && var9.getServer().getIconBytes() != null) {
                    Ban var10 = new Ban(
                            this, var11.get(var13).getServerIP(), 40, 100 + PROXY_BLOCK + var13 * (var14 + var7), this.widthA - 90, var14, var9
                    );
                    this.addToList(var10);
                    this.field20814.add(var10);
                    var13++;
                }
            }

            this.setHeightA(var13 * (var14 + var7) + 116 + PROXY_BLOCK);
        }
    }

    @Override
    public void draw(float partialTicks) {
        this.method13225();
        this.field20815 = (float) ((double) this.field20815 + (this.isSelfVisible() ? 0.33 : -0.33));
        this.field20815 = Math.min(1.0F, Math.max(0.0F, this.field20815));
        if (this.field20813 == null) {
            int var4 = this.widthA - 30;
            int var5 = this.xA + 5;
            GuiUx.image(
                    (float) var5,
                    (float) ((Minecraft.getInstance().getWindow().getScreenHeight() - var4 * 342 / 460) / 2 - 60),
                    (float) var4,
                    (float) (var4 * 342 / 460),
                    Resources.imgPNG
            );
        }

        if (this.field20813 != null) {
            int var7 = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.7F);
            GuiUx.text(
                    ResourceRegistry.JelloLightFont36,
                    (float) (this.xA + (this.widthA - GuiUx.width(ResourceRegistry.JelloLightFont36, this.field20813.getKnownName())) / 2),
                    (float) this.yA,
                    this.field20813.getKnownName(),
                    var7
            );
            this.drawProxy();
            super.draw(partialTicks);
        }
    }

    public @Nullable Account account() {
        return this.field20813;
    }

    /**
     * The account's UUID, which keeps its proxy: an offline account's comes from its name, as its login makes it; a
     * Microsoft account's is known once it has signed in, and null before.
     */
    public static @Nullable UUID uuid(@Nullable Account account) {
        if (account == null) {
            return null;
        }
        if (account.isEmailAValidEmailFormat() && Account.isValidOfflineName(account.getEmail())) {
            return net.minecraft.core.UUIDUtil.createOfflinePlayerUUID(account.getEmail());
        }
        if (account.getUUID() == null || account.getUUID().equals(Account.DEFAULT_UUID)) {
            return null;
        }
        try {
            return UUID.fromString(Account.fixUUID(account.getUUID()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The proxy picker's field on screen (x, y, w, h), or null when there is none to click. */
    public float @Nullable [] proxyField() {
        if (this.field20813 == null || uuid(this.field20813) == null) {
            return null;
        }
        return new float[]{this.method13271() + 40, this.method13272() + 100, this.widthA - 90, 46};
    }

    /** Draws the field with an open look while the screen's menu is open under it. */
    public void setPickerOpen(boolean open) {
        this.pickerOpen = open;
    }

    /** "PROXY FOR THIS ACCOUNT", the picker field and what it does. */
    private void drawProxy() {
        float x = this.xA + 40;
        float w = this.widthA - 90;
        float y = this.yA;
        UxRender.hairline(x, y + 62, w, UxRender.alpha(ClientColors.DEEP_TEAL.getColor(), 0.08F));
        GuiUx.text(ResourceRegistry.JelloLightFont14, x, y + 76, JelloText.t("proxy.account.title", "PROXY FOR THIS ACCOUNT"),
                UxRender.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
        UUID uuid = uuid(this.field20813);
        if (uuid == null) {
            GuiUx.text(ResourceRegistry.JelloLightFont14, x, y + 112, JelloText.t("proxy.account.noUuid",
                    "Sign in with this account once, then choose its proxy here."), UxRender.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            return;
        }
        ProxyEntry proxy = ProxyStore.get().find(ProxyStore.get().accountProxy(uuid));
        String label = proxy == null ? JelloText.t("proxy.ui.none", "No proxy") : proxy.label();
        String hint = proxy == null ? JelloText.t("proxy.ui.direct", "connect directly") : ProxyUi.typeLine(proxy);
        ProxyPicker.field(x, y + 100, w, 46, label, hint, this.pickerOpen, proxy != null, 1.0F);
        GuiUx.text(ResourceRegistry.JelloLightFont14, x, y + 158, ProxyUi.fit(ResourceRegistry.JelloLightFont14, JelloText.t("proxy.account.note",
                "Used for every server this account joins, unless the server has its own choice."), w), UxRender.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
    }
}
