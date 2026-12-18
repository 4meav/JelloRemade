package com.mentalfrostbyte.jello.gui.impl.jello.b5screens;

import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.atlas.hud.party.Heads;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.gui.ui6.vanilla.VanillaUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.DeathRecap;
import com.mentalfrostbyte.jello.module.impl.gui.b5screens.RecapText;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiPipeline;

/**
 * Death Recap on vanilla's death screen (board 04, Jello 6 and Jello 5): the title and score in the Jello face, the card
 * (killer, last hits, time alive, totems, armour, place with Copy and Show on Atlas), and Respawn / Title screen as the
 * board's two buttons below it, with Atlas's "Go back" between them when it is there.
 * <p>Vanilla's buttons stay the game's (their timer, their actions, the draft-report mark): the board's buttons stand in
 * for them and press them. Vanilla's own lines of text are hidden by {@code mixin.b5screens.DeathScreenMixin} while the
 * card is up. A screen too small for the card keeps vanilla's layout.
 */
public final class DeathRecapScreen {
    /** The board's frame: 1080p at GUI scale 2. */
    private static final float FRAME_H = 540.0F;
    private static final float CARD_W = 330.0F;
    private static final float PAD = 13.0F;
    private static final float ROW = 19.0F;
    private static final float SMALLEST = 0.55F;
    private static final Identifier HEART = Identifier.withDefaultNamespace("hud/heart/full");
    private static final int RED = 0xFFE5534B;

    private static boolean installed;
    private static @Nullable Screen covering;

    private DeathRecapScreen() {
    }

    /** Hooks the death screen once; the recap shows only while the module is on and has a death. */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        // After Atlas's "Go back" (default phase), so it joins the row.
        Identifier late = Identifier.fromNamespaceAndPath("sigma", "b5_death_recap");
        ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
        ScreenEvents.AFTER_INIT.register(late, (client, screen, width, height) -> {
            if (covering == screen) {
                covering = null;
            }
            if (screen instanceof DeathScreen death) {
                attach(death, width, height);
            }
        });
    }

    /** True while the card covers this death screen: vanilla's own lines of text are not drawn. */
    public static boolean covers(Screen screen) {
        return covering == screen && DeathRecap.shown() != null;
    }

    private record Style(boolean six, Ui6Font face, Ui6Font label, int card, float cardRadius, int ink, int muted, int sub,
                         int line, int stat, float statRadius, int statLabel, int ghost, float buttonRadius) {
        static Style now() {
            return VanillaUi.six()
                    ? new Style(true, Ui6Context.medium(), Ui6Context.medium(), 0xFFFFFFFF, 7.0F, 0xFF1B1E23, 0xFF9AA1AC,
                    0xFF9AA1AC, 0x0F000000, 0xFFF5F6F8, 5.0F, 0xFF69707C, 0xFFEEF0F3, 9.0F)
                    : new Style(false, Ui6Context.light(), Ui6Context.light(), 0xFFFEFEFE, 3.0F, 0xFF010101, 0xFF9AA1AC,
                    0xFF888888, 0x1A000000, 0xFFF5F5F5, 1.5F, 0xFF69707C, 0xFFF0F0F0, 2.5F);
        }
    }

    /** Where everything goes, in GUI units: the board's frame scaled by {@code s} and centred. */
    private record Layout(float s, float cx, float top, int rows) {
        float y(float boardY) {
            return this.top + boardY * this.s;
        }

        float cardX() {
            return this.cx - CARD_W / 2.0F * this.s;
        }

        float cardY() {
            return this.y(98.0F);
        }

        /** The card's own height, in board units: 202.5 with four hits (board 04), 19 less for each one missing. */
        float cardHeight() {
            return this.statsTop() + 68.0F;
        }

        float rowsTop() {
            return this.rows == 0 ? 40.0F : 50.5F;
        }

        float statsTop() {
            return this.rowsTop() + this.rows * ROW + 8.0F;
        }

        float placeCenter() {
            return this.statsTop() + 32.5F + 15.5F;
        }

        float buttonsY() {
            float below = this.y(98.0F + this.cardHeight() + 16.0F);
            return Math.max(below, this.y(395.0F));
        }
    }

    private static @Nullable Layout layout(int width, int height, int rows) {
        float s = Math.min(1.0F, Math.min(height / FRAME_H, (width - 20.0F) / CARD_W));
        if (s < SMALLEST) {
            return null;
        }
        return new Layout(s, width / 2.0F, (height - FRAME_H * s) / 2.0F, rows);
    }

    private static void attach(DeathScreen screen, int width, int height) {
        DeathRecap.Recap recap = DeathRecap.shown();
        if (recap == null) {
            return;
        }
        Layout layout = layout(width, height, recap.hits().size());
        if (layout == null) {
            return;
        }
        List<AbstractWidget> widgets = Screens.getWidgets(screen);
        List<Button> buttons = new ArrayList<>();
        for (AbstractWidget widget : widgets) {
            if (widget instanceof Button button) {
                buttons.add(button);
            }
        }
        if (buttons.size() < 2) {
            return; // not the death screen we know
        }
        covering = screen;
        float s = layout.s();
        // Respawn, anything another part of Jello added (Atlas's "Go back"), Title screen.
        List<Button> row = new ArrayList<>();
        row.add(buttons.get(0));
        row.addAll(buttons.subList(2, buttons.size()));
        row.add(buttons.get(1));
        int w = Math.round(120.0F * s);
        int h = Math.round(22.0F * s);
        int gap = Math.round(8.0F * s);
        int total = row.size() * w + (row.size() - 1) * gap;
        int x = Math.round(width / 2.0F - total / 2.0F);
        int y = Math.round(layout.buttonsY());
        for (int i = 0; i < row.size(); i++) {
            Button vanilla = row.get(i);
            widgets.remove(widgets.indexOf(vanilla));
            vanilla.setPosition(x, y);
            vanilla.setSize(w, h);
            widgets.add(new Stand(vanilla, i == 0, s, x, y, w, h));
            x += w + gap;
        }
        // Copy and Show on Atlas, on the place line, right-aligned.
        float bh = 18.0F * s;
        float by = layout.cardY() + (layout.placeCenter() - 9.0F) * s;
        float right = layout.cardX() + (CARD_W - PAD) * s;
        String atlasLabel = JelloText.t("b5screens.recap.showOnAtlas", "Show on Atlas");
        String copyLabel = JelloText.t("b5screens.recap.copy", "Copy");
        float atlasW = buttonWidth(atlasLabel, s);
        float copyW = buttonWidth(JelloText.t("b5screens.recap.copied", "Copied"), s);
        Own atlas = new Own(Component.literal(atlasLabel), true, s, right - atlasW, by, atlasW, bh, () -> showOnAtlas(recap));
        long[] copiedAt = {0L};
        Own copy = new Own(Component.literal(copyLabel), false, s, right - atlasW - 5.0F * s - copyW, by, copyW, bh, () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(RecapText.copied(recap.pos().getX(), recap.pos().getY(), recap.pos().getZ()));
            copiedAt[0] = System.currentTimeMillis();
        });
        copy.label = () -> System.currentTimeMillis() - copiedAt[0] < 1500L ? JelloText.t("b5screens.recap.copied", "Copied") : copyLabel;
        widgets.add(copy);
        widgets.add(atlas);
        ScreenEvents.afterBackground(screen).register((s2, graphics) -> {
            DeathRecap.Recap live = DeathRecap.shown();
            if (live != null && covering == screen) {
                draw(graphics, screen, live, layout);
            }
        });
        ScreenEvents.remove(screen).register(removed -> {
            if (covering == removed) {
                covering = null;
            }
        });
    }

    private static float buttonWidth(String label, float s) {
        return (measure(Style.now().face(), label, 8.0F) + 18.0F) * s;
    }

    private static float measure(Ui6Font font, String text, float size) {
        return font.layout(text, Math.max(1, Math.round(size * 4.0F))).widthPx() / 4.0F;
    }

    private static void showOnAtlas(DeathRecap.Recap recap) {
        Waypoint death = AutoWaypoints.latestDeath();
        if (death != null && death.dim().equals(recap.dimension()) && death.pos().distManhattan(recap.pos()) <= 3) {
            AtlasEntry.show(death);
        } else {
            AtlasEntry.show(recap.dimension(), recap.pos().getX() + 0.5, recap.pos().getZ() + 0.5);
        }
    }

    private static String dimensionName(net.minecraft.resources.ResourceKey<Level> dimension) {
        if (dimension == Level.OVERWORLD) {
            return JelloText.t("b5screens.recap.overworld", "Overworld");
        } else if (dimension == Level.NETHER) {
            return JelloText.t("b5screens.recap.nether", "The Nether");
        } else if (dimension == Level.END) {
            return JelloText.t("b5screens.recap.end", "The End");
        }
        String path = dimension.identifier().getPath().replace('_', ' ');
        return path.isEmpty() ? path : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    private static void draw(GuiGraphicsExtractor graphics, DeathScreen screen, DeathRecap.Recap recap, Layout layout) {
        Style style = Style.now();
        float s = layout.s();
        float x0 = layout.cardX();
        float y0 = layout.cardY();
        float w = CARD_W * s;
        float h = layout.cardHeight() * s;
        List<DeathRecap.Hit> hits = recap.hits();
        boolean face = recap.face() != null || spawnEgg(recap) != null;
        VanillaUi.draw(graphics, c -> {
            // Title and score, as the board: the Jello face over vanilla's red.
            c.text(Ui6Context.medium(), screen.getTitle().getString(), layout.cx(), layout.y(35.0F), 28.0F * s, 0xFFFFFFFF,
                    Ui6Canvas.Align.CENTER);
            Minecraft mc = Minecraft.getInstance();
            int score = mc.player == null ? 0 : mc.player.getScore();
            String scoreText = Component.translatable("deathScreen.score.value", String.format(Locale.ROOT, "%,d", score)).getString();
            c.text(Ui6Context.light(), scoreText, layout.cx(), layout.y(71.0F), 10.0F * s, 0xD9FFFFFF, Ui6Canvas.Align.CENTER);

            // The card.
            c.shadow(x0, y0, w, h, style.cardRadius() * s, new ShadowStyle(0.0F, 1.0F * s, 10.0F * s, 0.0F, 0x38000000));
            c.roundRect(x0, y0, w, h, style.cardRadius() * s, style.card());
            float textX = x0 + (face ? PAD + 22.0F + 7.0F : PAD) * s;
            float textW = x0 + w - PAD * s - textX;
            if (recap.face() != null) {
                Heads.draw(c, recap.face(), x0 + PAD * s, y0 + 11.0F * s, 22.0F * s, (style.six() ? 3.0F : 1.0F) * s, 0xFFFFFFFF);
            }
            c.text(style.face(), c.fit(style.face(), recap.header(), 12.0F * s, textW), textX, y0 + (recap.detail() == null ? 15.0F : 9.5F) * s,
                    12.0F * s, style.ink(), Ui6Canvas.Align.LEFT);
            if (recap.detail() != null) {
                c.text(style.face(), c.fit(style.face(), recap.detail(), 7.5F * s, textW), textX, y0 + 24.5F * s, 7.5F * s, style.sub(),
                        Ui6Canvas.Align.LEFT);
            }

            // Last hits.
            if (!hits.isEmpty()) {
                c.text(style.label(), JelloText.t("b5screens.recap.lastHits", "Last hits").toUpperCase(Locale.ROOT), x0 + PAD * s,
                        y0 + 40.0F * s, 6.0F * s, style.sub(), Ui6Canvas.Align.LEFT);
            }
            float rowY = y0 + layout.rowsTop() * s;
            for (DeathRecap.Hit hit : hits) {
                float mid = rowY + ROW * s / 2.0F;
                c.text(style.face(), RecapText.ago(recap.deathTick() - hit.tick()), x0 + PAD * s, mid - c.lineHeight(style.face(), 7.5F * s) / 2.0F,
                        7.5F * s, style.muted(), Ui6Canvas.Align.LEFT);
                float damageRight = x0 + w - PAD * s - 8.0F * s - 3.0F * s;
                String damage = Float.isNaN(hit.damage()) ? "—" : RecapText.damage(hit.damage());
                float damageW = c.textWidth(style.face(), damage, 9.0F * s);
                c.text(style.face(), damage, damageRight, mid - c.lineHeight(style.face(), 9.0F * s) / 2.0F, 9.0F * s, RED, Ui6Canvas.Align.RIGHT);
                float lineX = x0 + (PAD + 35.0F) * s;
                c.text(style.face(), c.fit(style.face(), hit.text(), 9.0F * s, damageRight - damageW - 6.0F * s - lineX), lineX,
                        mid - c.lineHeight(style.face(), 9.0F * s) / 2.0F, 9.0F * s, style.ink(), Ui6Canvas.Align.LEFT);
                c.rect(x0 + PAD * s, rowY + ROW * s - 0.5F * s, w - PAD * 2.0F * s, 0.5F * s, style.line());
                rowY += ROW * s;
            }

            // Time alive, totems, armour.
            float statsY = y0 + layout.statsTop() * s;
            float boxW = (w - PAD * 2.0F * s - 12.0F * s) / 3.0F;
            String[][] stats = {
                    {RecapText.alive(recap.aliveTicks()), JelloText.t("b5screens.recap.alive", "alive")},
                    {Integer.toString(recap.totems()), JelloText.t("b5screens.recap.totems", "totems popped")},
                    {RecapText.percent(recap.armour()), JelloText.t("b5screens.recap.armour", "armour left")}};
            for (int i = 0; i < 3; i++) {
                float bx = x0 + PAD * s + i * (boxW + 6.0F * s);
                c.roundRect(bx, statsY, boxW, 32.5F * s, style.statRadius() * s, style.stat());
                c.text(style.face(), stats[i][0], bx + 6.0F * s, statsY + 4.5F * s, 12.0F * s, style.ink(), Ui6Canvas.Align.LEFT);
                c.text(style.face(), stats[i][1], bx + 6.0F * s, statsY + 19.5F * s, 7.0F * s, style.statLabel(), Ui6Canvas.Align.LEFT);
            }

            // Where.
            float placeMid = y0 + layout.placeCenter() * s;
            String place = RecapText.place(recap.pos().getX(), recap.pos().getY(), recap.pos().getZ(), dimensionName(recap.dimension()));
            c.text(style.face(), c.fit(style.face(), place, 9.0F * s, w * 0.55F), x0 + PAD * s, placeMid - c.lineHeight(style.face(), 9.0F * s) / 2.0F,
                    9.0F * s, style.ink(), Ui6Canvas.Align.LEFT);
        });

        // The killer's face for a mob (its spawn egg), and a heart by each hit: vanilla's own pictures.
        ItemStack egg = recap.face() == null ? spawnEgg(recap) : null;
        if (egg != null) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(x0 + PAD * s, y0 + 11.0F * s);
            graphics.pose().scale(22.0F * s / 16.0F, 22.0F * s / 16.0F);
            graphics.item(egg, 0, 0);
            graphics.pose().popMatrix();
        }
        float rowY = y0 + layout.rowsTop() * s;
        for (int i = 0; i < hits.size(); i++) {
            float mid = rowY + ROW * s / 2.0F;
            graphics.pose().pushMatrix();
            graphics.pose().translate(x0 + w - PAD * s - 8.0F * s, mid - 4.0F * s);
            graphics.pose().scale(8.0F * s / 9.0F, 8.0F * s / 9.0F);
            graphics.blitSprite(GuiPipeline.TEXTURED, HEART, 0, 0, 9, 9);
            graphics.pose().popMatrix();
            rowY += ROW * s;
        }
    }

    private static @Nullable ItemStack spawnEgg(DeathRecap.Recap recap) {
        if (recap.faceType() == null) {
            return null;
        }
        return SpawnEggItem.byId(recap.faceType()).map(item -> new ItemStack(item)).orElse(null);
    }

    /** Draws one of the board's buttons: the accent for the first, light grey for the others. */
    private static void drawButton(GuiGraphicsExtractor graphics, AbstractWidget widget, String label, boolean primary, float s,
                                   float x, float y, float w, float h, float fontSize) {
        Style style = Style.now();
        boolean lit = widget.active && (widget.isHovered() || widget.isFocused());
        VanillaUi.draw(graphics, c -> {
            c.push();
            c.opacity(widget.active ? 1.0F : 0.45F);
            int fill = primary ? GuiUx.accent() : style.ghost();
            if (lit) {
                fill = primary ? mix(fill, 0xFFFFFFFF, 0.12F) : mix(fill, 0xFF000000, 0.06F);
            }
            c.roundRect(x, y, w, h, Math.min(style.buttonRadius() * s, h / 2.0F), fill);
            Ui6Font font = style.face();
            c.text(font, c.fit(font, label, fontSize, w - 6.0F * s), x + w / 2.0F, y + (h - c.lineHeight(font, fontSize)) / 2.0F, fontSize,
                    primary ? 0xFFFFFFFF : style.ink(), Ui6Canvas.Align.CENTER);
            c.pop();
        });
    }

    private static int mix(int a, int b, float t) {
        int ar = a >> 16 & 0xFF, ag = a >> 8 & 0xFF, ab = a & 0xFF;
        int br = b >> 16 & 0xFF, bg = b >> 8 & 0xFF, bb = b & 0xFF;
        return a & 0xFF000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    /** Stands in for one of vanilla's buttons: the board's look, vanilla's timer and action. */
    private static final class Stand extends Button {
        private final Button vanilla;
        private final boolean primary;
        private final float s;

        Stand(Button vanilla, boolean primary, float s, int x, int y, int w, int h) {
            super(x, y, w, h, vanilla.getMessage(), b -> {
            }, DEFAULT_NARRATION);
            this.vanilla = vanilla;
            this.primary = primary;
            this.s = s;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            if (this.vanilla.active) {
                this.vanilla.onPress(input);
            }
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
            this.active = this.vanilla.active;
            this.setMessage(this.vanilla.getMessage());
            drawButton(graphics, this, this.getMessage().getString(), this.primary, this.s, this.getX(), this.getY(), this.getWidth(),
                    this.getHeight(), 9.0F * this.s);
        }
    }

    /** Copy and Show on Atlas: buttons of the card itself, placed in fractions of a GUI unit. */
    private static final class Own extends Button {
        private final boolean primary;
        private final float s;
        private final float fx, fy, fw, fh;
        private final Runnable action;
        @Nullable Supplier<String> label;

        Own(Component message, boolean primary, float s, float x, float y, float w, float h, Runnable action) {
            super((int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(w), (int) Math.ceil(h), message, b -> {
            }, DEFAULT_NARRATION);
            this.primary = primary;
            this.s = s;
            this.fx = x;
            this.fy = y;
            this.fw = w;
            this.fh = h;
            this.action = action;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            this.action.run();
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
            String text = this.label != null ? this.label.get() : this.getMessage().getString();
            drawButton(graphics, this, text, this.primary, this.s, this.fx, this.fy, this.fw, this.fh, 8.0F * this.s);
        }
    }
}
