package com.mentalfrostbyte.jello.gui.impl.jello.b5screens;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.FriendManager;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.MenuRing;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.PlayerMenu;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.RecapText;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.TradeText;
import com.mentalfrostbyte.jello.network.NetworkClient;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Player Menu's ring (board 10): the actions around the middle of the screen, where the target is, and a card with its
 * name below. Point toward an action and let go of the key, or click one. Letting go while pointing at nothing keeps the
 * ring open for a click; the key again, a click on nothing or Escape closes it.
 * <p>Board units are converted with {@link #K} (the boards draw 1.75 board pixels per GUI unit, as board 06). With more
 * than seven actions the ring grows so the labels keep their spacing.
 */
public final class PlayerMenuScreen extends Screen {
    private static final float K = 1.0F / 1.75F;
    private static final float RING = 200.0F * K;
    private static final float BAND = 64.0F * K;
    private static final float LABEL_X = 213.0F * K;
    private static final float LABEL_Y = 200.0F * K;
    private static final float PILL_TEXT = 16.0F * K;
    private static final float PILL_PAD_X = 14.0F * K;
    private static final float PILL_H = 37.0F * K;
    private static final float DOT = 8.0F * K;
    private static final float DOT_GAP = 8.0F * K;
    private static final float CARD_W = 300.0F * K;
    private static final float CARD_GAP = 32.0F * K;
    private static final float CARD_PAD_X = 14.0F * K;
    private static final float CARD_PAD_Y = 12.0F * K;
    private static final float NAME = 22.0F * K;
    private static final float SUB = 15.0F * K;
    /** Closer to the middle than this, the pointer picks nothing. */
    private static final float DEAD = 30.0F * K;

    private final PlayerMenu module;
    private final Entity target;
    private final List<PlayerMenu.Action> actions;
    private final List<float[]> pills = new ArrayList<>();
    private boolean released;
    private int picked = -1;

    public PlayerMenuScreen(PlayerMenu module, Entity target, List<PlayerMenu.Action> actions) {
        super(Component.literal(target.getName().getString()));
        this.module = module;
        this.target = target;
        this.actions = actions;
    }

    private record Style(Ui6Font face, int ring, int pill, int pillHi, float pillRadius, int ink, int jello, int dot,
                         int jelloDot, int card, float cardRadius, int cardInk, int sub) {
        static Style now() {
            return VanillaUi.six()
                    ? new Style(Ui6Context.medium(), 0x29FFFFFF, 0xEBFFFFFF, 0xFF3D99F6, 20.0F * K, 0xFF1B1E23, 0xFF9AA1AC,
                    0xFF3D99F6, 0xFFC9CCD3, 0xFFFFFFFF, 14.0F * K, 0xFF1B1E23, 0xFF9AA1AC)
                    : new Style(Ui6Context.light(), 0x1FFEFEFE, 0xF0FEFEFE, 0xFF3B99FD, 2.0F * K, 0xFF1B1E23, 0xFF9AA1AC,
                    0xFF3D99F6, 0xFFC9CCD3, 0xFFFEFEFE, 6.0F * K, 0xFF010101, 0xFF888888);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        // the world stays sharp behind the ring, as on the board
        this.minecraft.gui.hud.extractDeferredSubtitles();
    }

    @Override
    public void tick() {
        if (!PlayerMenu.stillThere(this.target)) {
            this.onClose();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
        super.extractRenderState(graphics);
        Style st = Style.now();
        int n = this.actions.size();
        float grow = Math.max(1.0F, n / 7.0F);
        float cx = this.width / 2.0F;
        float cy = this.height / 2.0F;
        VanillaUi.draw(graphics, c -> {
            this.layout(c, st, cx, cy, grow);
            this.picked = this.pick(mouseX, mouseY, cx, cy);
            c.ring(cx, cy, RING * grow, BAND, st.ring());
            for (int i = 0; i < n; i++) {
                this.pill(c, st, i);
            }
            this.card(c, st, cx, cy + RING * grow + CARD_GAP);
        });
    }

    /** Each action's label box, centred on the ring's ellipse. */
    private void layout(Ui6Canvas c, Style st, float cx, float cy, float grow) {
        this.pills.clear();
        for (int i = 0; i < this.actions.size(); i++) {
            double angle = Math.toRadians(MenuRing.angle(i, this.actions.size()));
            float w = PILL_PAD_X * 2.0F + DOT + DOT_GAP + c.textWidth(st.face(), this.label(i), PILL_TEXT);
            float x = cx + (float) Math.cos(angle) * LABEL_X * grow;
            float y = cy + (float) Math.sin(angle) * LABEL_Y * grow;
            this.pills.add(new float[]{x - w / 2.0F, y - PILL_H / 2.0F, w, PILL_H});
        }
    }

    private int pick(double mouseX, double mouseY, float cx, float cy) {
        for (int i = 0; i < this.pills.size(); i++) {
            float[] p = this.pills.get(i);
            if (mouseX >= p[0] && mouseX < p[0] + p[2] && mouseY >= p[1] && mouseY < p[1] + p[3]) {
                return i;
            }
        }
        return MenuRing.pick(mouseX - cx, mouseY - cy, this.actions.size(), DEAD);
    }

    private String label(int i) {
        PlayerMenu.Action action = this.actions.get(i);
        return action.jello() ? JelloText.t("b5screens.menu.jello", "{0} · Jello", action.label()) : action.label();
    }

    private void pill(Ui6Canvas c, Style st, int i) {
        float[] p = this.pills.get(i);
        boolean hi = i == this.picked;
        boolean jello = this.actions.get(i).jello();
        float radius = Math.min(st.pillRadius(), p[3] / 2.0F);
        c.shadow(p[0], p[1], p[2], p[3], radius, new ShadowStyle(0.0F, 2.0F * K, 12.0F * K, 0.0F, 0x40000000));
        c.roundRect(p[0], p[1], p[2], p[3], radius, hi ? st.pillHi() : st.pill());
        float dotX = p[0] + PILL_PAD_X + DOT / 2.0F;
        float mid = p[1] + p[3] / 2.0F;
        c.circle(dotX, mid, DOT / 2.0F, hi ? 0xFFFFFFFF : jello ? st.jelloDot() : st.dot());
        float lineH = c.lineHeight(st.face(), PILL_TEXT);
        c.text(st.face(), this.label(i), p[0] + PILL_PAD_X + DOT + DOT_GAP, mid - lineH / 2.0F, PILL_TEXT,
                hi ? 0xFFFFFFFF : jello ? st.jello() : st.ink(), Ui6Canvas.Align.LEFT);
    }

    /** The name and one line about the target: friend or mob kind, distance, your party. */
    private void card(Ui6Canvas c, Style st, float cx, float top) {
        String name = this.target.getName().getString();
        String sub = this.about();
        float nameH = c.lineHeight(st.face(), NAME);
        float subH = c.lineHeight(st.face(), SUB);
        float w = Math.max(CARD_W, Math.max(c.textWidth(st.face(), name, NAME), c.textWidth(st.face(), sub, SUB)) + CARD_PAD_X * 2.0F);
        float h = CARD_PAD_Y * 2.0F + nameH + subH;
        float x = cx - w / 2.0F;
        c.shadow(x, top, w, h, st.cardRadius(), new ShadowStyle(0.0F, 2.0F * K, 20.0F * K, 0.0F, 0x38000000));
        c.roundRect(x, top, w, h, st.cardRadius(), st.card());
        c.text(st.face(), name, cx, top + CARD_PAD_Y, NAME, st.cardInk(), Ui6Canvas.Align.CENTER);
        c.text(st.face(), sub, cx, top + CARD_PAD_Y + nameH, SUB, st.sub(), Ui6Canvas.Align.CENTER);
    }

    private String about() {
        List<String> parts = new ArrayList<>();
        if (this.target instanceof Player player) {
            String name = player.getName().getString();
            NetworkClient client = BuiltInFeature.ORBIT.isEnabled() ? NetworkClient.get() : null;
            FriendManager friends = Client.getInstance().friendManager;
            if (client != null && client.friend(player.getUUID()) != null) {
                parts.add(JelloText.t("b5screens.menu.orbitFriend", "Orbit friend"));
            } else if (friends != null && friends.isFriend(name)) {
                parts.add(JelloText.t("b5screens.menu.isFriend", "Friend"));
            }
        } else {
            parts.add(this.target.getType().getDescription().getString());
        }
        if (this.minecraft.player != null) {
            parts.add(TradeText.distance(this.minecraft.player.distanceTo(this.target)));
        }
        if (this.target instanceof Player player && BuiltInFeature.ORBIT.isEnabled()) {
            NetworkClient client = NetworkClient.get();
            if (client.party() != null && client.party().members().stream().anyMatch(m -> m.uuid().equals(player.getUUID()))) {
                parts.add(JelloText.t("b5screens.menu.inParty", "in your party"));
            }
        }
        return String.join(RecapText.DOT, parts);
    }

    // ------------------------------------------------------------------------------------------------ input

    private void run(int i) {
        PlayerMenu.Action action = this.actions.get(i);
        this.onClose();
        action.run().run();
    }

    /** The menu key was let go: runs what it points at, or keeps the ring open for a click. */
    private void letGo() {
        if (!this.released) {
            this.released = true;
            if (this.picked >= 0) {
                this.run(this.picked);
            }
        }
    }

    private boolean isKey(InputConstants.Key key) {
        return this.module.key().isBound() && this.module.key().getKey().equals(key);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.isKey(InputConstants.Type.MOUSE.getOrCreate(event.button()))) {
            this.letGo();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (this.isKey(InputConstants.getKey(event))) {
            this.letGo();
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.isKey(InputConstants.Type.MOUSE.getOrCreate(event.button()))) {
            this.onClose();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int i = this.pick(event.x(), event.y(), this.width / 2.0F, this.height / 2.0F);
            if (i >= 0) {
                this.run(i);
            } else {
                this.onClose();
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.released && this.isKey(InputConstants.getKey(event))) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}
