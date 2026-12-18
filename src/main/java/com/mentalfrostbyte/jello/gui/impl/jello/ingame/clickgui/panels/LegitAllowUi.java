package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Text;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.combat.crystal.LegitAllowance;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello Legit's "Allowed here" flow for a Jello-only module (legit-allow mockup boards 15 and 16; {@link LegitAllowance}):
 * the "Jello only" header and locked rows in the module list, the block at the top of the module's settings (server
 * chip, "Allowed here" switch, warning), the wash over its settings while it is not allowed, the one-time confirm and
 * the footer with the allowed servers and "Forget". Jello 6 rounds what Jello 5 keeps square.
 */
public final class LegitAllowUi {
    static final int WARNING_FILL = 0xFFFFF1E3;
    static final int WARNING_EDGE = 0xFFF5D9BB;
    static final int WARNING_ICON = 0xFFE08A1E;
    static final int CHIP = 0xFFEFF1F4;
    static final int DANGER = 0xFFE5484D;
    static final int SOFT_BUTTON = 0xFFEFF1F4;
    private static String warning() {
        return JelloText.t("clickgui.legit.warning", "Only turn this on if this server's rules allow automated combat. Anti-cheat can "
                + "detect it, and you can be banned. Jello cannot check a server's rules for you.");
    }

    private LegitAllowUi() {
    }

    /** The settings popup's description of a Jello-only module, for its state. */
    public static String description(Module module) {
        return LegitAllowance.allowedHere(module)
                ? JelloText.t("clickgui.legit.onHere", "On for this server only. Everywhere else it is off again.")
                : JelloText.t("clickgui.legit.offElsewhere", "A Jello module. Jello Legit keeps it off unless you allow it here.");
    }

    static float corner(float six) {
        return GuiUx.six() ? six : 0.0F;
    }

    static int ink(float alpha) {
        return GuiUx.alpha(GuiUx.six() ? GuiUx.palette().ink() : ClientColors.DEEP_TEAL.getColor(), alpha);
    }

    /** The palette's hairline at {@code alpha} of its own opacity. */
    static int divider(float alpha) {
        int color = GuiUx.palette().divider();
        return GuiUx.alpha(color, (color >>> 24) / 255.0F * alpha);
    }

    static int muted(float alpha) {
        return GuiUx.alpha(GuiUx.palette().muted(), alpha);
    }

    /** {@code text} broken into lines no wider than {@code width}. */
    public static List<String> wrap(TrueTypeFont font, String text, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && GuiUx.width(font, next) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private static SettingGroup group(CustomGuiScreen screen) {
        for (CustomGuiScreen parent = screen; parent != null; parent = parent.getParent()) {
            if (parent instanceof SettingGroup group) {
                return group;
            }
        }
        return null;
    }

    // ---- module list ------------------------------------------------------------------------------------------------

    /** "JELLO ONLY" under a hairline, above the locked rows of a Legit ClickGUI panel. */
    static final class Header extends CustomGuiScreen {
        Header(CustomGuiScreen parent, int y, int width) {
            super(parent, "jelloOnlyHeader", 0, y, width, 30);
        }

        @Override
        public void draw(float partialTicks) {
            GuiUx.rect(this.getXA() + 8.0F, this.getYA() + 4.0F, this.getXA() + this.getWidthA() - 8.0F, this.getYA() + 5.0F,
                    divider(partialTicks));
            GuiUx.text(ResourceRegistry.JelloLightFont12, this.getXA() + 19.0F, this.getYA() + 14.0F, JelloText.t("clickgui.legit.jelloOnly.caps", "JELLO ONLY"), muted(partialTicks));
        }
    }

    /** The lock at the right of a locked module row. */
    static void lock(float right, float cy, float alpha) {
        int color = ink(alpha * 0.45F);
        GuiUx.draw(c -> Ui6Icon.LOCK.draw(c, right - 10.0F, cy, 18.0F, color));
    }

    // ---- settings popup ---------------------------------------------------------------------------------------------

    /**
     * Adds the block at the top of a Jello-only module's settings (server chip, "Allowed here" and its switch, and the
     * warning while it is not allowed) and returns where the settings start.
     */
    public static int addBlock(CustomGuiScreen panel, Module module) {
        boolean allowed = LegitAllowance.allowedHere(module);
        int width = panel.getWidthA();
        List<String> warning = wrap(ResourceRegistry.JelloLightFont14, warning(), width - 40 - 66);
        int warningHeight = allowed ? 0 : 28 + warning.size() * 22;
        int bottom = allowed ? 92 : 104 + warningHeight;
        panel.addToList(new Block(panel, module, width, bottom, warning));
        panel.addToList(new Text(panel, "allowedHereLbl", 20, 50, 200, 24, Text.defaultColorHelper, JelloText.t("clickgui.legit.allowedHere", "Allowed here")));
        Switch toggle = new Switch(panel, module, width - 20 - Switch.W, 50);
        toggle.setSize((self, parent) -> self.setXA(parent.getWidthA() - 20 - Switch.W));
        panel.addToList(toggle);
        return bottom;
    }

    /** The server chip and the warning. */
    private static final class Block extends CustomGuiScreen {
        private final Module module;
        private final List<String> warning;

        Block(CustomGuiScreen parent, Module module, int width, int height, List<String> warning) {
            super(parent, "allowBlock", 0, 0, width, height);
            this.module = module;
            this.warning = warning;
        }

        @Override
        public void draw(float partialTicks) {
            float x = this.getXA() + 20.0F;
            float y = this.getYA() + 4.0F;
            String server = LegitAllowance.display(LegitAllowance.server());
            float chipWidth = 46.0F + GuiUx.width(ResourceRegistry.JelloLightFont14, server);
            GuiUx.round(x, y, chipWidth, 30.0F, corner(15.0F), GuiUx.alpha(CHIP, partialTicks));
            int ink = ink(partialTicks);
            GuiUx.draw(c -> {
                float cx = x + 20.0F;
                float cy = y + 15.0F;
                c.ring(cx, cy, 6.5F, 1.3F, ink);
                c.polyline(new float[]{cx - 6.5F, cy, cx + 6.5F, cy}, 1.3F, 0.0F, 0.0F, ink);
                float[] meridian = new float[26];
                for (int i = 0; i < 13; i++) {
                    double a = Math.PI * 2.0 * i / 12.0;
                    meridian[i * 2] = cx + (float) Math.sin(a) * 3.0F;
                    meridian[i * 2 + 1] = cy - (float) Math.cos(a) * 6.5F;
                }
                c.polyline(meridian, 1.3F, 0.0F, 0.0F, ink);
            });
            GuiUx.text(ResourceRegistry.JelloLightFont14, x + 36.0F, y + 7.0F, server, ink);

            if (LegitAllowance.allowedHere(this.module)) {
                return;
            }
            float wy = this.getYA() + 92.0F;
            float ww = this.getWidthA() - 40.0F;
            float wh = 28.0F + this.warning.size() * 22.0F;
            GuiUx.round(x, wy, ww, wh, corner(10.0F), GuiUx.alpha(WARNING_FILL, partialTicks));
            if (!GuiUx.six()) {
                GuiUx.outline(x, wy, x + ww, wy + wh, 1.0F, GuiUx.alpha(WARNING_EDGE, partialTicks));
            }
            int icon = GuiUx.alpha(WARNING_ICON, partialTicks);
            GuiUx.draw(c -> {
                float ix = x + 27.0F;
                float iy = wy + 26.0F;
                c.polyline(new float[]{ix, iy - 9.0F, ix + 10.0F, iy + 8.0F, ix - 10.0F, iy + 8.0F, ix, iy - 9.0F}, 1.6F, 0.0F, 0.0F, icon);
                c.polyline(new float[]{ix, iy - 3.0F, ix, iy + 2.5F}, 1.6F, 0.0F, 0.0F, icon);
                c.circle(ix, iy + 5.2F, 1.1F, icon);
            });
            float ty = wy + 14.0F;
            for (String line : this.warning) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, x + 50.0F, ty, line, ink);
                ty += 22.0F;
            }
        }
    }

    /** The "Allowed here" switch: turning it on asks first; turning it off takes the allowance back at once. */
    private static final class Switch extends CustomGuiScreen {
        static final int W = 46;
        static final int H = 26;
        private final Module module;
        private final Spring knob;

        Switch(CustomGuiScreen parent, Module module, int x, int y) {
            super(parent, "allowedHereSwitch", x, y, W, H);
            this.module = module;
            this.knob = new Spring(LegitAllowance.allowedHere(module) ? 1.0F : 0.0F, Spring.SOFT_OMEGA);
            this.onClick((screen, button) -> {
                if (button != 0 || LegitAllowance.server() == null) {
                    return;
                }
                SettingGroup group = group(this);
                if (LegitAllowance.allowedHere(this.module)) {
                    LegitAllowance.disallowHere(this.module);
                    if (group != null) {
                        group.rebuildSettings();
                    }
                } else if (group != null) {
                    group.confirmAllow();
                }
            });
        }

        @Override
        public void draw(float partialTicks) {
            this.knob.target(LegitAllowance.allowedHere(this.module) ? 1.0F : 0.0F);
            float t = Math.max(0.0F, Math.min(1.0F, this.knob.get()));
            float x = this.getXA();
            float y = this.getYA();
            int off = GuiUx.palette().track();
            int on = GuiUx.accent();
            int track = mix(off, on, t);
            GuiUx.round(x, y, W, H, H / 2.0F, GuiUx.alpha(track, partialTicks * (LegitAllowance.server() == null ? 0.5F : 1.0F)));
            float knobX = x + H / 2.0F + (W - H) * t;
            GuiUx.circle(knobX, y + H / 2.0F, H - 6.0F, GuiUx.alpha(0xFFFFFFFF, partialTicks));
        }

        private static int mix(int a, int b, float t) {
            int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
            int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
            int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
            return 0xFF000000 | r << 16 | g << 8 | bl;
        }
    }

    /** Fades a Jello-only module's settings while it is not allowed here, and keeps clicks off them. */
    public static final class Wash extends CustomGuiScreen {
        public Wash(CustomGuiScreen parent, int top, int bottom) {
            super(parent, "allowWash", 0, top, parent.getWidthA(), Math.max(0, bottom - top));
            this.setSize((self, p) -> self.setWidthA(p.getWidthA()));
        }

        @Override
        public void draw(float partialTicks) {
            GuiUx.rect(this.getXA(), this.getYA(), this.getXA() + this.getWidthA(), this.getYA() + this.getHeightA(),
                    GuiUx.alpha(GuiUx.palette().surface(), 0.55F * partialTicks));
        }
    }

    // ---- confirm and footer -----------------------------------------------------------------------------------------

    /** A button of the confirm and the footer: soft grey or the accent. */
    static final class Pill extends CustomGuiScreen {
        private final boolean primary;
        private final int textColor;
        private final Spring hover = new Spring(0.0F, Spring.SOFT_OMEGA);

        Pill(CustomGuiScreen parent, String name, String label, int x, int y, int width, int height, boolean primary,
             int textColor, Runnable action) {
            super(parent, name, x, y, width, height);
            this.text = label;
            this.primary = primary;
            this.textColor = textColor;
            this.onClick((screen, button) -> {
                if (button == 0) {
                    action.run();
                }
            });
        }

        @Override
        public void draw(float partialTicks) {
            this.hover.target(this.method13298() ? 1.0F : 0.0F);
            float h = Math.max(0.0F, Math.min(1.0F, this.hover.get()));
            int fill = this.primary ? GuiUx.accent() : SOFT_BUTTON;
            GuiUx.round(this.getXA(), this.getYA(), this.getWidthA(), this.getHeightA(), corner(this.getHeightA() / 2.0F),
                    GuiUx.alpha(fill, partialTicks * (1.0F - 0.1F * h)));
            GuiUx.text(ResourceRegistry.JelloMediumFont20, this.getXA() + this.getWidthA() / 2.0F,
                    this.getYA() + this.getHeightA() / 2.0F, this.text, GuiUx.alpha(this.textColor, partialTicks),
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        }
    }

    /** "Allow Surround on smp.example.net?" over the greyed card, with "Allow here" and "Keep off". */
    public static final class Confirm extends CustomGuiScreen {
        private final int boxX;
        private final int boxY;
        private final int boxWidth;
        private final int boxHeight;
        private final List<String> title;
        private final List<String> body;

        public Confirm(SettingGroup group, Module module, int cardX, int cardY, int cardWidth, int cardHeight, Runnable allow, Runnable keepOff) {
            super(group, "allowConfirm", cardX, cardY, cardWidth, cardHeight);
            // stays above the settings list, which a click inside it brings to the front
            this.setReAddChildren(true);
            String server = LegitAllowance.display(LegitAllowance.server());
            this.boxWidth = cardWidth - 60;
            this.title = wrap(ResourceRegistry.JelloMediumFont20, JelloText.t("clickgui.legit.confirm.title", "Allow {0} on {1}?", module.getName(), server), this.boxWidth - 48);
            this.body = wrap(ResourceRegistry.JelloLightFont14, JelloText.t("clickgui.legit.confirm.body", "You are saying this server's rules allow it. If they do not, your "
                    + "account can be banned there. This applies to this server only."), this.boxWidth - 48);
            this.boxHeight = 24 + this.title.size() * 28 + 10 + this.body.size() * 22 + 22 + 40 + 24;
            this.boxX = 30;
            this.boxY = 178;
            int buttonY = this.boxY + this.boxHeight - 24 - 40;
            int right = this.boxX + this.boxWidth - 24;
            this.addToList(new Pill(this, "keepOff", JelloText.t("clickgui.legit.keepOff", "Keep off"), right - 130, buttonY, 130, 40, true, 0xFFFFFFFF, keepOff));
            this.addToList(new Pill(this, "allowHere", JelloText.t("clickgui.legit.allowHere", "Allow here"), right - 270, buttonY, 130, 40, false, DANGER, allow));
        }

        @Override
        public void draw(float partialTicks) {
            float x = this.getXA();
            float y = this.getYA();
            GuiUx.round(x, y, this.getWidthA(), this.getHeightA(), corner(GuiUx.radius("glass")),
                    GuiUx.alpha(0xFF6E7681, 0.45F * partialTicks));
            float bx = x + this.boxX;
            float by = y + this.boxY;
            if (GuiUx.six()) {
                GuiUx.shadow(bx, by, this.boxWidth, this.boxHeight, 14.0F, "popover", partialTicks);
            }
            GuiUx.round(bx, by, this.boxWidth, this.boxHeight, corner(14.0F), GuiUx.alpha(GuiUx.palette().surface(), partialTicks));
            float ty = by + 24.0F;
            for (String line : this.title) {
                GuiUx.text(ResourceRegistry.JelloMediumFont20, bx + 24.0F, ty, line, ink(partialTicks));
                ty += 28.0F;
            }
            ty += 10.0F;
            for (String line : this.body) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, bx + 24.0F, ty, line, ink(partialTicks * 0.8F));
                ty += 22.0F;
            }
            this.drawChildren(partialTicks);
        }
    }

    /** "Allowed on 1 server: smp.example.net" and "Forget", at the foot of the card while any server is allowed. */
    public static final class Footer extends CustomGuiScreen {
        private final Module module;

        public Footer(SettingGroup group, Module module, int x, int y, int width, int height, Runnable forget) {
            super(group, "allowFooter", x, y, width, height);
            this.module = module;
            this.addToList(new Pill(this, "forget", JelloText.t("clickgui.legit.forget", "Forget"), width - 100, (height - 40) / 2 + 6, 100, 40, false,
                    GuiUx.six() ? GuiUx.palette().ink() : ClientColors.DEEP_TEAL.getColor(), forget));
        }

        @Override
        public void draw(float partialTicks) {
            List<String> servers = LegitAllowance.servers(this.module);
            if (servers.isEmpty()) {
                return;
            }
            float x = this.getXA();
            float y = this.getYA();
            GuiUx.rect(x, y, x + this.getWidthA(), y + 1.0F, divider(partialTicks));
            String count = servers.size() == 1 ? JelloText.t("clickgui.legit.allowedOn.one", "Allowed on 1 server:")
                    : JelloText.t("clickgui.legit.allowedOn.many", "Allowed on {0} servers:", servers.size());
            List<String> shown = new ArrayList<>();
            servers.forEach(server -> shown.add(LegitAllowance.display(server)));
            String list = GuiUx.fit(ResourceRegistry.JelloLightFont14, String.join(", ", shown), this.getWidthA() - 130.0F);
            float mid = y + this.getHeightA() / 2.0F + 6.0F;
            GuiUx.text(ResourceRegistry.JelloLightFont14, x, mid - 20.0F, count, muted(partialTicks));
            GuiUx.text(ResourceRegistry.JelloLightFont14, x, mid + 1.0F, list, muted(partialTicks));
            this.drawChildren(partialTicks);
        }
    }
}
