package com.mentalfrostbyte.jello.gui.impl.jello.baritone.mine;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Picker;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.ActionButton;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloCardScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.common.JelloDraw;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.TextField;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Mine: pick blocks in F4's block Picker (the Xray picker), set a quantity (0 = until stopped), a couple of
 * Baritone mining options, press Mine. Opens the Hub on success. Without Baritone everything shows but Mine
 * is disabled with the reason.
 */
public class MineScreen extends JelloCardScreen {
    public static final int WIDTH = 720;
    public static final int HEIGHT = 470;
    private static final int PICKER_WIDTH = 380;
    /** Baritone settings offered here, with Sigma's wording. Hidden when the backend does not have them. */
    private static final String[][] TOGGLES = {
            {"legitMine"},
            {"allowBreak"},
    };

    private static String toggleLabel(String id) {
        return "legitMine".equals(id) ? JelloText.t("pathing.screen.mine.legitMine", "Only ores I can see") : JelloText.t("pathing.screen.mine.allowBreak", "Break blocks on the way");
    }

    private final Picker picker;
    private final TextField quantity;
    private final ActionButton mineButton;
    private final List<Checkbox> toggles = new ArrayList<>();
    private @Nullable String error;
    /** Right column rows, laid out bottom-up from the Mine button so short windows only lose summary lines. */
    private final int quickY;
    private final int stepY;
    private final int toggleY;

    public MineScreen() {
        super("BaritoneMine", JelloText.t("pathing.screen.mine.mine", "Mine"), WIDTH, HEIGHT, 0);
        this.card.subtitle = W2Services.hasBaritone() ? W2Services.pathing().backendName() : JelloText.t("pathing.screen.mine.needsBaritone", "Needs Baritone");
        int w = this.card.getWidthA();
        int h = this.card.getHeightA();
        int pickerW = Math.min(PICKER_WIDTH, w / 2);
        int right = 30 + pickerW + 40;

        PathingSettings settings = W2Services.pathing().settings();
        int toggleCount = 0;
        for (String[] toggle : TOGGLES) {
            PathingSettings.Entry entry = entry(settings, toggle[0]);
            if (entry != null && entry.kind() == PathingSettings.Kind.BOOLEAN) {
                toggleCount++;
            }
        }
        this.toggleY = h - 110 - toggleCount * 34;
        this.stepY = this.toggleY - 50;
        this.quickY = this.stepY - 50;

        this.card.addToList(new Labels(this.card, right, pickerW));
        this.card.addToList(this.picker = new Picker(this.card, "blocks", 30, 62, pickerW, h - 62 - 56, true));

        // Quick sets: the things people mine most.
        int quickY = this.quickY;
        int quickX = right;
        quickX = this.quick(JelloText.t("pathing.screen.mine.diamonds", "Diamonds"), quickX, quickY, block -> block == Blocks.DIAMOND_ORE || block == Blocks.DEEPSLATE_DIAMOND_ORE);
        quickX = this.quick(JelloText.t("pathing.screen.mine.debris", "Debris"), quickX, quickY, block -> block == Blocks.ANCIENT_DEBRIS);
        quickX = this.quick(JelloText.t("pathing.screen.mine.iron", "Iron"), quickX, quickY, block -> block == Blocks.IRON_ORE || block == Blocks.DEEPSLATE_IRON_ORE);
        this.quick(JelloText.t("pathing.screen.mine.logs", "Logs"), quickX, quickY, block -> block.defaultBlockState().is(BlockTags.LOGS));
        add(this.card, new TextButton(this.card, "clear", w - 30 - GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("pathing.screen.mine.clear", "Clear")), 30, GuiUx.width(ResourceRegistry.JelloLightFont14, JelloText.t("pathing.screen.mine.clear", "Clear")), 20,
                new ColorHelper(JelloDraw.RED), JelloText.t("pathing.screen.mine.clear", "Clear"), ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> this.setSelection(List.of()));

        // Quantity stepper.
        int stepY = this.stepY;
        add(this.card, new TextButton(this.card, "minus", right, stepY + 2, 24, 28, ColorHelper.field27961, "-", ResourceRegistry.JelloLightFont25))
                .onClick((screen, button) -> this.step(-1));
        this.card.addToList(this.quantity = new TextField(this.card, "quantity", right + 30, stepY, 80, 32, TextField.field20741, "0", "0", ResourceRegistry.JelloLightFont18));
        this.quantity.setRoundedThingy(false);
        add(this.card, new TextButton(this.card, "plus", right + 118, stepY + 2, 24, 28, ColorHelper.field27961, "+", ResourceRegistry.JelloLightFont25))
                .onClick((screen, button) -> this.step(1));

        // Baritone options that matter for mining.
        int toggleY = this.toggleY;
        for (String[] toggle : TOGGLES) {
            PathingSettings.Entry entry = entry(settings, toggle[0]);
            if (entry == null || entry.kind() != PathingSettings.Kind.BOOLEAN) {
                continue;
            }
            Checkbox box = new Checkbox(this.card, toggle[0], right, toggleY, 24, 24);
            box.method13705(Boolean.TRUE.equals(entry.value()), false);
            box.onPress(element -> {
                entry.set(box.method13703());
                settings.save();
            });
            this.card.addToList(box);
            this.toggles.add(box);
            toggleY += 34;
        }

        this.card.addToList(this.mineButton = new ActionButton(this.card, "mine", w - 30 - 170, h - 74, 170, 44, ActionButton.BLUE, JelloText.t("pathing.screen.mine.mine", "Mine")));
        this.mineButton.onClick((screen, button) -> this.mineOrStop());
        String back = "« " + JelloText.t("pathing.screen.common.hub", "Hub");
        add(this.card, new TextButton(this.card, "back", 30, h - 44, GuiUx.width(ResourceRegistry.JelloLightFont18, back), 24,
                ColorHelper.field27961, back, ResourceRegistry.JelloLightFont18))
                .onClick((screen, button) -> { this.onClose(); AiScreens.openHub(); }); // B5-AI
    }

    private static PathingSettings.@Nullable Entry entry(@Nullable PathingSettings settings, String name) {
        if (settings != null) {
            for (PathingSettings.Entry entry : settings.all()) {
                if (entry.name().equals(name)) {
                    return entry;
                }
            }
        }
        return null;
    }

    private int quick(String label, int x, int y, Predicate<Block> blocks) {
        int width = GuiUx.width(ResourceRegistry.JelloLightFont14, label);
        add(this.card, new TextButton(this.card, "quick" + label, x, y, width, 20, ColorHelper.field27961, label, ResourceRegistry.JelloLightFont14))
                .onClick((screen, button) -> {
                    Set<String> ids = new LinkedHashSet<>(this.picker.method13072());
                    for (Block block : BuiltInRegistries.BLOCK) {
                        if (blocks.test(block)) {
                            ids.add(BuiltInRegistries.BLOCK.getKey(block).toString());
                        }
                    }
                    this.setSelection(new ArrayList<>(ids));
                });
        return x + width + 18;
    }

    private void setSelection(List<String> ids) {
        this.picker.method13071(ids.toArray(new String[0]));
        this.picker.method13069(this.query());
        this.error = null;
    }

    /** The picker's own search text, so a quick add keeps the list the user is looking at. */
    private String query() {
        for (CustomGuiScreen child : this.picker.getChildren()) {
            if (child instanceof TextField field && "textbox".equals(child.getName())) {
                return field.getText();
            }
        }
        return "";
    }

    private int count() {
        try {
            return Math.max(0, Integer.parseInt(this.quantity.getText().trim()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void step(int direction) {
        int count = Math.max(0, this.count());
        int step = count >= 64 ? 16 : count >= 16 ? 4 : 1;
        this.quantity.setText(String.valueOf(Math.max(0, count + direction * step)));
    }

    private List<Block> blocks() {
        List<Block> blocks = new ArrayList<>();
        for (String id : this.picker.method13072()) {
            Identifier key = Identifier.tryParse(id);
            if (key != null) {
                BuiltInRegistries.BLOCK.getOptional(key).ifPresent(blocks::add);
            }
        }
        return blocks;
    }

    private boolean mining() {
        PathStatus status = W2Services.pathing().status();
        return status.isActive() && "mine".equalsIgnoreCase(status.process());
    }

    private @Nullable String problem() {
        if (!W2Services.hasBaritone()) {
            String reason = W2Services.pathing().unavailableReason();
            return reason != null ? JelloText.t("pathing.screen.mine.needsBaritoneReason", "Mining needs Baritone: {0}", reason) : JelloText.t("pathing.screen.mine.needsBaritoneShort", "Mining needs Baritone");
        } else if (!W2Services.inWorld()) {
            return JelloText.t("pathing.screen.mine.joinWorld", "Join a world first");
        } else if (this.blocks().isEmpty()) {
            return JelloText.t("pathing.screen.mine.pickBlock", "Pick at least one block");
        } else if (this.count() < 0) {
            return JelloText.t("pathing.screen.mine.quantityWhole", "Quantity is a whole number (0 = until stopped)");
        }
        return null;
    }

    private void mineOrStop() {
        if (this.mining()) {
            W2Services.stopPathing();
            return;
        }

        String problem = this.problem();
        if (problem != null) {
            this.error = problem;
        } else if (W2Services.pathing().mine(this.blocks(), this.count())) {
            this.onClose(); AiScreens.openHub(); // B5-AI
        } else {
            this.error = JelloText.t("pathing.screen.mine.refused", "Baritone refused to mine those blocks");
        }
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (this.mining()) {
            this.mineButton.restyle(JelloText.t("pathing.screen.mine.stop", "Stop"), ActionButton.RED);
            this.mineButton.setEnabled(true);
        } else {
            this.mineButton.restyle(JelloText.t("pathing.screen.mine.mine", "Mine"), ActionButton.BLUE);
            this.mineButton.setEnabled(this.problem() == null);
        }
    }

    /** Headings, the selection summary, toggle labels and the hint line (drawn under the widgets). */
    private class Labels extends Element {
        private final int right;

        Labels(CustomGuiScreen parent, int right, int pickerW) {
            super(parent, "labels", 0, 0, parent.getWidthA(), parent.getHeightA(), false);
            this.right = right;
        }

        @Override
        public void draw(float partialTicks) {
            int x = this.xA + this.right;
            JelloDraw.heading(this.xA + 30, this.yA + 25, JelloText.t("pathing.screen.mine.blocks", "Blocks"), partialTicks);
            JelloDraw.heading(x, this.yA + 25, JelloText.t("pathing.screen.mine.selected", "Selected"), partialTicks);
            List<String> names = new ArrayList<>();
            for (Block block : MineScreen.this.blocks()) {
                names.add(block.getName().getString());
            }
            String summary = names.isEmpty() ? JelloText.t("pathing.screen.mine.nothingYet", "Nothing yet. Click blocks on the left.") : String.join(", ", names);
            int lineWidth = this.widthA - this.right - 30;
            List<String> lines = wrap(summary, lineWidth, Math.max(1, Math.min(4, (MineScreen.this.quickY - 20 - 8 - 62) / 22)));
            for (int i = 0; i < lines.size(); i++) {
                GuiUx.text(ResourceRegistry.JelloLightFont18, x, this.yA + 62 + i * 22, lines.get(i),
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, (names.isEmpty() ? 0.4F : 0.8F) * partialTicks));
            }

            JelloDraw.note(x, this.yA + MineScreen.this.quickY - 20, JelloText.t("pathing.screen.mine.quickAdd", "Quick add"), partialTicks);
            JelloDraw.note(x, this.yA + MineScreen.this.stepY - 20, JelloText.t("pathing.screen.mine.howMany", "How many (0 = until stopped)"), partialTicks);
            int toggleY = this.yA + MineScreen.this.toggleY;
            for (Checkbox box : MineScreen.this.toggles) {
                String label = box.getName();
                for (String[] toggle : TOGGLES) {
                    if (toggle[0].equals(box.getName())) {
                        label = toggleLabel(toggle[0]);
                    }
                }
                GuiUx.text(ResourceRegistry.JelloLightFont18, x + 34, toggleY + 12, label,
                        RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.7F * partialTicks), FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
                toggleY += 34;
            }

            String error = MineScreen.this.error;
            String line = error != null ? error : MineScreen.this.mining() ? JelloText.t("pathing.screen.mine.miningHub", "Mining. Progress is on the Hub.") : MineScreen.this.problem();
            if (line != null) {
                GuiUx.text(ResourceRegistry.JelloLightFont14, x, this.yA + this.heightA - 100,
                        JelloDraw.fit(ResourceRegistry.JelloLightFont14, line, lineWidth),
                        RenderUtil2.applyAlpha(error != null ? JelloDraw.RED : JelloDraw.TEXT, (error != null ? 0.9F : 0.5F) * partialTicks));
            }
            super.draw(partialTicks);
        }

        private static List<String> wrap(String text, int width, int maxLines) {
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
                String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
                if (GuiUx.width(ResourceRegistry.JelloLightFont18, next) > width && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(next);
                }
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
            }
            if (lines.size() > maxLines) {
                List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
                cut.set(maxLines - 1, JelloDraw.fit(ResourceRegistry.JelloLightFont18, cut.get(maxLines - 1) + " ...", width));
                return cut;
            }
            return lines;
        }
    }
}
