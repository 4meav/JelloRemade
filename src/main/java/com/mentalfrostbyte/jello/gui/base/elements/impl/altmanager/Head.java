package com.mentalfrostbyte.jello.gui.base.elements.impl.altmanager;

import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.managers.util.account.microsoft.Account;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;

/**
 * The alt manager's 3D player model of the selected alt.
 * <p>TODO(C2, P1): the model itself. Upstream built a fake {@code UIClientPlayerEntity} in a dummy {@code ClientWorld}
 * and drew it with {@code InventoryScreen.drawEntityOnScreen} under raw GL (translate to the panel, flip, tilt towards
 * the window centre, limb swing {@code sin(time % 1750 / 278.52)}). 26.3 draws GUI entities as picture-in-picture
 * render states extracted into {@code GuiGraphicsExtractor} ({@code InventoryScreen.extractEntityInInventoryFollowsMouse}
 * takes a {@code LivingEntity}), so this needs a bridge from Sigma's frame to the extractor plus a world-less player
 * render state with the alt's skin. Until then the panel draws nothing, like upstream with no alt selected.
 */
public class Head extends AnimatedIconPanel {
    public static ColorHelper field20821 = new ColorHelper(
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            ClientColors.DEEP_TEAL.getColor(),
            FontSizeAdjust.field14488,
            FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
    );
    public String skin = null;
    public Account account;

    public Head(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, String skinName) {
        super(var1, var2, var3, var4, var5, var6, field20821, false);
        this.skin = skinName;
    }

    @Override
    public void draw(float partialTicks) {
        if (this.account != null) {
            // TODO(C2, P1): draw the player model (see the class comment).
        }
    }

    public void handleSelectedAccount(Account var1) {
        this.account = var1;
    }
}
