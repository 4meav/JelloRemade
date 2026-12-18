package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels.Invite;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The small card centred under the main menu's round buttons while a party invite waits (board "Button states", Party
 * invite waiting): who invited you and to which server, Accept and a close cross. In a small window the server is left
 * out so the card stays clear of the copyright and version lines.
 */
public class OrbitInviteCard extends CustomGuiScreen {
    private static final float H = 40.0F;
    private int mouseX;
    private int mouseY;
    private float acceptX;
    private float acceptW;
    private float closeX;
    private @Nullable Invite shown;

    public OrbitInviteCard(CustomGuiScreen parent) {
        super(parent, "orbitInvite", 0, 0, 0, 0);
    }

    private static @Nullable Invite invite() {
        NetworkClient client = NetworkClient.get();
        if (OrbitMenuButton.look(client) != OrbitMenuButton.Look.ONLINE) {
            return null;
        }

        List<Invite> invites = client.invites();
        return invites.isEmpty() ? null : invites.getFirst();
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        super.updatePanelDimensions(mouseX, mouseY);
    }

    @Override
    public void draw(float partialTicks) {
        Invite invite = invite();
        this.shown = invite;
        CustomGuiScreen menu = this.getParent();
        if (invite == null || menu == null) {
            this.setWidthA(0);
            this.setHeightA(0);
            return;
        }

        Ui6Font medium = Ui6Font.get("bodyMedium");
        Ui6Font body = Ui6Font.get("body");
        float size = 15.0F;
        String who = JelloText.t("orbit.invite.invitedYou", "{0} invited you", invite.from().name());
        String where = invite.server() == null ? "" : " · " + invite.server().name();
        float avatar = 24.0F;
        this.acceptW = Math.max(68.0F, body.width(JelloText.t("orbit.invite.accept", "Accept"), size) + 30.0F);
        float fixed = 8.0F + avatar + 10.0F + medium.width(who, size) + 14.0F + this.acceptW + 10.0F + 24.0F + 8.0F;
        // Clear of "© Meav Prod" on the left and the version line on the right, each about a fifth of a small window; a small
        // window (board "Fit": 854 x 480) shows no server name at all.
        float room = menu.getWidthA() - 2.0F * Math.max(150.0F, menu.getWidthA() * 0.22F);
        if (!where.isEmpty() && (menu.getWidthA() < 1100 || fixed + body.width(where, size) > room)) {
            where = "";
        }

        float w = fixed + (where.isEmpty() ? 0.0F : body.width(where, size));
        float row = menu.getHeightA() / 2.0F + 14.0F;
        float y = Math.min(row + 128.0F + 40.0F, menu.getHeightA() - H - 8.0F);
        float x = Math.round(menu.getWidthA() / 2.0F + 3.0F - w / 2.0F);
        this.setXA((int) x);
        this.setYA((int) y);
        this.setWidthA((int) Math.ceil(w));
        this.setHeightA((int) H);
        this.acceptX = x + w - 8.0F - 24.0F - 10.0F - this.acceptW;
        this.closeX = x + w - 8.0F - 24.0F;
        boolean six = GuiUx.six();
        boolean overAccept = inside(this.acceptX, y + 6.0F, this.acceptW, H - 12.0F);
        boolean overClose = inside(this.closeX, y + 8.0F, 24.0F, 24.0F);
        String server = where;
        float alpha = Math.max(0.0F, Math.min(1.0F, partialTicks));
        GuiUx.draw(c -> {
            c.push();
            c.opacity(alpha);
            if (six) {
                c.roundRect(x, y, w, H, H / 2.0F, 0x40FFFFFF, 1.0F, 0x66FFFFFF);
            } else {
                c.rect(x, y, w, H, 0xE01E2126);
            }

            Avatars.draw(c, invite.from().uuid(), x + 8.0F, y + (H - avatar) / 2.0F, avatar,
                    six ? NetStyle.avatarRadius(avatar) : 2.0F, -1);
            float tx = x + 8.0F + avatar + 10.0F;
            float ty = y + H / 2.0F - c.lineHeight(medium, size) / 2.0F;
            float name = c.text(medium, who, tx, ty, size, 0xFFFFFFFF);
            if (!server.isEmpty()) {
                c.text(body, server, tx + name, ty, size, 0xC8FFFFFF);
            }

            int fill = overAccept ? Ui6Color.lighten(GuiUx.accent(), 0.12F) : GuiUx.accent();
            float bh = H - 12.0F;
            c.roundRect(this.acceptX, y + 6.0F, this.acceptW, bh, six ? bh / 2.0F : 3.0F, fill);
            c.text(medium, JelloText.t("orbit.invite.accept", "Accept"), this.acceptX + this.acceptW / 2.0F, y + H / 2.0F - c.lineHeight(medium, size) / 2.0F,
                    size, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
            int cross = overClose ? 0xFFFFFFFF : 0xB0FFFFFF;
            float mx = this.closeX + 12.0F;
            float my = y + H / 2.0F;
            c.line(mx - 5.0F, my - 5.0F, mx + 5.0F, my + 5.0F, 1.6F, cross);
            c.line(mx - 5.0F, my + 5.0F, mx + 5.0F, my - 5.0F, 1.6F, cross);
            c.pop();
        });
    }

    private boolean inside(float x, float y, float w, float h) {
        return this.mouseX >= x && this.mouseX < x + w && this.mouseY >= y && this.mouseY < y + h;
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        Invite invite = this.shown;
        if (invite == null || mouseButton != 0) {
            return false;
        }

        if (inside(this.acceptX, this.getYA() + 6.0F, this.acceptW, H - 12.0F)) {
            NetworkClient.get().acceptInvite(invite);
            return true;
        }

        if (inside(this.closeX, this.getYA() + 8.0F, 24.0F, 24.0F)) {
            NetworkClient.get().declineInvite(invite);
            return true;
        }

        return true;
    }
}
