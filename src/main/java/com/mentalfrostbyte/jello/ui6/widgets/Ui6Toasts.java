package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.NotificationManager;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.layout.Ui6Rect;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.compat.HudCompat;
import com.mentalfrostbyte.compat.ScreenCompat;

/**
 * The one queue of {@link Ui6Toast}s. In game they draw on the HUD. With a screen open they draw on top of it, with working
 * buttons: a {@link Ui6Screen} draws them itself; over any other screen (chat, inventory, menus) they are drawn after it and
 * take the clicks that land on a card. A toast's clock stops while the pointer is on it. Use from the render thread.
 *
 * <p><b>Size.</b> In game (the HUD and over vanilla screens) a toast is sized in window pixels, as the HUD and Jello's 5.1
 * notifications in the same corner are, whatever the GUI scale. Over a {@link Ui6Screen} it follows that screen's scale.
 */
public final class Ui6Toasts {
    private static final int MAX = 4;
    private static final Identifier ID = Identifier.fromNamespaceAndPath("sigma", "ui6_toasts");
    private static final List<Ui6Toast> QUEUE = new ArrayList<>();
    private static final Ui6Context HUD = new Ui6Context();
    /** The cards as drawn last frame, for clicks over a screen that is not a UI 6 one. */
    private static final List<Ui6Rect> HIT = new ArrayList<>();
    private static boolean registered;
    private static boolean pressed;
    /** How far up the bottom stack reached when last drawn, in window pixels from the bottom edge. */
    private static int bottomStack;

    private record Card(Ui6Toast toast) {
    }

    private record ActionId(Ui6Toast toast, int index) {
    }

    private Ui6Toasts() {
    }

    public static void show(Ui6Toast toast) {
        toast.age = 0.0F;
        toast.leaving = false;
        QUEUE.remove(toast);
        QUEUE.add(0, toast);
        while (QUEUE.size() > MAX) {
            QUEUE.remove(QUEUE.size() - 1);
        }
    }

    public static void dismiss(Ui6Toast toast) {
        toast.leaving = true;
    }

    public static boolean isEmpty() {
        return QUEUE.isEmpty();
    }

    /**
     * Window pixels (the HUD's units) from the bottom edge up to the top of the bottom-right stack, counting what it sits on
     * (the 5.1 notifications, the chat input); 0 when no bottom toast shows. Anything else in that corner goes above this.
     * As of the last frame drawn.
     */
    public static int bottomStackHeight() {
        for (Ui6Toast toast : QUEUE) {
            if (toast.bottom) {
                return bottomStack;
            }
        }

        return 0;
    }

    public static void register() {
        if (!registered) {
            registered = true;
            HudCompat.addLast(ID, Ui6Toasts::extract);
            ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> overScreen(screen));
        }
    }

    private static void overScreen(Screen screen) {
        if (screen instanceof Ui6Screen) {
            return;
        }

        pressed = false;
        HIT.clear();
        ScreenCompat.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> {
            HIT.clear();
            if (QUEUE.isEmpty()) {
                return;
            }

            graphics.nextStratum();
            float density = Ui6Hud.density();
            if (HUD.begin(graphics, density, Ui6Scale.mouseX() / density, Ui6Scale.mouseY() / density)) {
                draw(HUD, true, 0.0F);
            }

            HUD.end();
        });
        ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
            if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !overCard()) {
                return true;
            }

            pressed = true;
            HUD.input.mouseDown();
            return false;
        });
        ScreenMouseEvents.allowMouseRelease(screen).register((s, event) -> {
            if (!pressed || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
                return true;
            }

            pressed = false;
            HUD.input.mouseUp();
            return false;
        });
    }

    private static boolean overCard() {
        float density = Ui6Hud.density();
        for (Ui6Rect card : HIT) {
            if (card.contains(Ui6Scale.mouseX() / density, Ui6Scale.mouseY() / density)) {
                return true;
            }
        }

        return false;
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (QUEUE.isEmpty() || Minecraft.getInstance().gui.screen() != null) {
            return;
        }

        if (HUD.begin(graphics, Ui6Hud.density(), -1.0F, -1.0F)) {
            draw(HUD, false, 0.0F);
        }

        HUD.end();
    }

    private static float width() {
        return Ui6Tokens.size("toastWidth");
    }

    private static float kicker(float s) {
        return (Ui6Tokens.type("micro").size() - 0.5F) * s;
    }

    private static float title(float s) {
        return Ui6Tokens.type("button").size() * s;
    }

    private static float body(float s) {
        return (Ui6Tokens.type("small").size() + 0.5F) * s;
    }

    private static float hint(float s) {
        return (Ui6Tokens.type("small").size() - 0.5F) * s;
    }

    /** {@code insetRight}: how far in from the right edge the stack sits, in {@code ui}'s units. */
    static void draw(Ui6Context ui, boolean interactive, float insetRight) {
        if (QUEUE.isEmpty()) {
            return;
        }

        // Toasts are designed at board size (1.5 units a board pixel): window pixels in game, a UI 6 screen's logical units
        // over one, whatever units that screen draws in.
        float s = ui == HUD ? 1.5F : 1.5F / ui.density();
        float top = 16.0F * s;
        // The bottom right is shared with Jello's 5.1 notifications: the bottom stack starts above them.
        float bottom = ui.height() - Math.max(16.0F * s, notificationsHeight(ui) + 8.0F * s);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof ChatScreen) {
            // And clear of the chat's input line, the lowest 14 GUI units.
            bottom = Math.min(bottom, ui.height() - 16.0F * (float) minecraft.getWindow().getGuiScale() / Ui6Scale.get() / ui.density());
        }
        float highest = ui.height();
        for (int i = 0; i < QUEUE.size(); i++) {
            Ui6Toast toast = QUEUE.get(i);
            float t = ui.anim.appear(toast, 0, !toast.leaving, Ui6Tokens.spring("snappy"));
            if (toast.leaving && t <= 0.01F) {
                QUEUE.remove(i--);
                continue;
            }

            float height = height(ui, toast, s);
            float y;
            if (toast.bottom) {
                bottom -= height;
                y = bottom;
                bottom -= 8.0F * s;
            } else {
                y = top;
                top += height + 8.0F * s;
            }

            y = ui.anim.length(toast, 1, y, Ui6Tokens.spring("snappy"));
            if (toast.bottom) {
                highest = Math.min(highest, y);
            }

            float x = ui.width() - insetRight - (width() + 16.0F) * s * t;
            card(ui, toast, x, y, width() * s, height, s, t, interactive && !toast.leaving);
        }

        bottomStack = Math.round((ui.height() - highest) * ui.density() * Ui6Hud.windowPxPerUnit());
    }

    /** How far up Jello's 5.1 notifications reach from the bottom edge, in {@code ui}'s units. */
    private static float notificationsHeight(Ui6Context ui) {
        Client client = Client.getInstance();
        NotificationManager notifications = client == null ? null : client.getNotificationManager();
        return notifications == null ? 0.0F : notifications.stackHeight() / Ui6Hud.windowPxPerUnit() / ui.density();
    }

    private static boolean hasArt(Ui6Toast toast) {
        return toast.art != null || toast.icon != null;
    }

    private static float textWidth(Ui6Toast toast, float s) {
        return (width() - 24.0F - (hasArt(toast) ? 50.0F : 0.0F)) * s;
    }

    private static float height(Ui6Context ui, Ui6Toast toast, float s) {
        float text = 17.0F * s;
        if (toast.kicker != null) {
            text += 14.0F * s;
        }

        if (toast.body != null) {
            text += 15.0F * s * ui.canvas().wrap(Ui6Context.regular(), toast.body, body(s), textWidth(toast, s), 2).size();
        }

        if (toast.hint != null) {
            text += 16.0F * s;
        }

        if (hasArt(toast)) {
            text = Math.max(text, 40.0F * s);
        }

        return 24.0F * s + text + (toast.actions.isEmpty() ? 0.0F : 34.0F * s);
    }

    private static void card(Ui6Context ui, Ui6Toast toast, float x, float y, float w, float h, float s, float t,
                             boolean interactive) {
        boolean hovered = false;
        if (interactive) {
            hovered = ui.input.block(new Card(toast), x, y, w, h).hovered()
                    || ui.input.pointerX() >= x && ui.input.pointerX() < x + w && ui.input.pointerY() >= y && ui.input.pointerY() < y + h;
        }

        if (!toast.leaving && !hovered) {
            toast.age += ui.seconds();
            if (toast.age >= toast.duration) {
                toast.leaving = true;
            }
        }

        if (interactive && ui == HUD) {
            HIT.add(new Ui6Rect(x, y, w, h));
        }

        Ui6Canvas c = ui.canvas();
        Ui6Palette p = Ui6Palette.glass();
        c.push();
        c.opacity(t);
        GlassStyle glass = Ui6Theme.glassDark();
        c.glass(x, y, w, h, Ui6Tokens.radius("toast") * s, glass);

        float tx = x + 12.0F * s;
        float ty = y + 12.0F * s;
        if (toast.art != null) {
            toast.art.accept(ui, new Ui6Rect(tx, ty, 40.0F * s, 40.0F * s));
            tx += 50.0F * s;
        } else if (toast.icon != null) {
            c.roundRect(tx, ty, 40.0F * s, 40.0F * s, Ui6Tokens.radius("control") * s, Ui6Color.withAlpha(Ui6Theme.accent(), 0.9F));
            toast.icon.draw(c, tx + 20.0F * s, ty + 20.0F * s, 18.0F * s, Ui6Theme.onAccent());
            tx += 50.0F * s;
        }

        float tw = textWidth(toast, s);
        if (toast.kicker != null) {
            c.text(Ui6Context.medium(), c.fit(Ui6Context.medium(), toast.kicker, kicker(s), tw), tx, ty, kicker(s), p.faint());
            ty += 14.0F * s;
        }

        c.text(Ui6Context.medium(), c.fit(Ui6Context.medium(), toast.title, title(s), tw), tx, ty, title(s), p.ink());
        ty += 17.0F * s;
        if (toast.body != null) {
            for (String line : c.wrap(Ui6Context.regular(), toast.body, body(s), tw, 2)) {
                c.text(Ui6Context.regular(), line, tx, ty, body(s), p.muted());
                ty += 15.0F * s;
            }
        }

        if (toast.hint != null) {
            c.text(Ui6Context.regular(), c.fit(Ui6Context.regular(), toast.hint, hint(s), tw), tx, ty + 2.0F * s,
                    hint(s), p.faint());
        }

        float buttonY = y + h - 36.0F * s;
        float buttonW = toast.actions.isEmpty() ? 0.0F : (w - 24.0F * s - 8.0F * s * (toast.actions.size() - 1)) / toast.actions.size();
        for (int i = 0; i < toast.actions.size(); i++) {
            Ui6Toast.Action action = toast.actions.get(i);
            float bx = x + 12.0F * s + (buttonW + 8.0F * s) * i;
            ActionId id = new ActionId(toast, i);
            Ui6Input.State state = interactive
                    ? ui.input.widget(id, bx, buttonY, buttonW, 26.0F * s, false)
                    : new Ui6Input.State(false, false, false, false, false, false, false, false, false);
            Ui6Widgets.draw(c, ui.anim, p, state, id, null, action.label(), bx, buttonY, buttonW, 26.0F * s,
                    Math.min(Ui6Tokens.radius("button"), 13.0F * s), (Ui6Tokens.type("control").size() - 1.0F) * s, action.primary() ? Ui6Widgets.ButtonKind.PRIMARY : Ui6Widgets.ButtonKind.GLASS);
            if (state.clicked()) {
                toast.leaving = true;
                if (ui == HUD) {
                    // Over someone else's screen the action may replace it: not while that screen is being extracted.
                    Minecraft.getInstance().schedule(action.run());
                } else {
                    action.run().run();
                }
            }
        }

        float left = 1.0F - Math.min(1.0F, toast.age / Math.max(0.1F, toast.duration));
        c.roundRect(x + 14.0F * s, y + h - 3.0F * s, (w - 28.0F * s) * left, 2.0F * s, s, Ui6Theme.accent());
        c.pop();
    }
}
