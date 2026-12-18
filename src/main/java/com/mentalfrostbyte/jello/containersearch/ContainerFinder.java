package com.mentalfrostbyte.jello.containersearch;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.preview.EnderChestCache;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * "Find nearby": which remembered containers ({@link ContainerCache}) hold an item, nearest first, with the distance.
 * Shared by the search bar's menu and {@code .find}. In Jello the results in this dimension get a world outline that
 * fades after {@link #HIGHLIGHT_MILLIS}, and each one offers "Go here" ({@code .find goto <n>}, through
 * {@link PathingService#goTo}). In Jello Legit the list is all there is.
 */
public final class ContainerFinder {
    public static final long HIGHLIGHT_MILLIS = 10_000L;
    private static final int MAX_LINES = 10;

    public record Result(ContainerCache.Entry entry, int count, boolean inside, double distance, boolean here) {
        public AABB box() {
            BlockPos pos = this.entry.pos();
            AABB box = new AABB(pos);
            BlockPos other = this.entry.otherHalf();
            return other != null ? box.minmax(new AABB(other)) : box;
        }
    }

    /** The last search's results, for {@code .find goto <n>} and the outline. */
    private static List<Result> last = List.of();
    private static long highlightedAt;

    private ContainerFinder() {
    }

    public static boolean worldFeatures() {
        return Client.getInstance().clientMode == ClientMode.JELLO;
    }

    /** Remembered containers holding {@code query}, nearest first (other dimensions last). */
    public static List<Result> find(String query) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Result> results = new ArrayList<>();
        if (minecraft.player == null || minecraft.level == null || query.isEmpty()) {
            return results;
        }

        Vec3 eyes = minecraft.player.getEyePosition();
        for (ContainerCache.Entry entry : ContainerCache.all()) {
            int count = 0;
            boolean inside = false;
            for (ItemStack stack : entry.items()) {
                SearchText.Match match = SearchText.match(stack, query);
                if (match == SearchText.Match.ITEM) {
                    count += stack.getCount();
                } else if (match == SearchText.Match.INSIDE) {
                    count += stack.getCount();
                    inside = true;
                }
            }
            if (count > 0) {
                boolean here = entry.dimension() == minecraft.level.dimension();
                double distance = here ? Math.sqrt(Vec3.atCenterOf(entry.pos()).distanceToSqr(eyes)) : Double.MAX_VALUE;
                results.add(new Result(entry, count, inside, distance, here));
            }
        }
        results.sort(Comparator.comparingDouble(Result::distance));
        return results;
    }

    /** Finds {@code query}, prints the list to chat and outlines the results. */
    public static void findAndReport(String query) {
        String normalized = SearchText.normalize(query);
        List<Result> results = find(normalized);
        last = results;
        highlightedAt = System.currentTimeMillis();

        String prefix = CommandManager.CHAT_PREFIX + " ";
        if (results.isEmpty()) {
            MinecraftUtil.addChatMessage(prefix + JelloText.t("containersearch.finder.none", "No remembered container holds \"{0}\" ({1} remembered here; open a container to remember it)", query.trim(), ContainerCache.all().size()));
        } else {
            MinecraftUtil.addChatMessage(prefix + (results.size() == 1 ? JelloText.t("containersearch.finder.found.one", "\"{0}\" in {1} container:", query.trim(), results.size()) : JelloText.t("containersearch.finder.found.many", "\"{0}\" in {1} containers:", query.trim(), results.size())));
            for (int i = 0; i < Math.min(MAX_LINES, results.size()); i++) {
                MinecraftUtil.addChatMessage(line(i, results.get(i)));
            }
            if (results.size() > MAX_LINES) {
                MinecraftUtil.addChatMessage(Component.literal("  " + JelloText.t("containersearch.finder.andMore", "... and {0} more", results.size() - MAX_LINES)).withStyle(ChatFormatting.GRAY));
            }
        }

        EnderChestCache.Entry ender = EnderChestCache.current();
        if (ender != null) {
            int count = 0;
            for (ItemStack stack : ender.slots()) {
                if (SearchText.match(stack, normalized) != SearchText.Match.NONE) {
                    count += stack.getCount();
                }
            }
            if (count > 0) {
                MinecraftUtil.addChatMessage(Component.literal("  " + JelloText.t("containersearch.finder.ender", "Ender chest: {0} (any ender chest)", count)).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
    }

    private static Component line(int index, Result result) {
        BlockPos pos = result.entry().pos();
        String where = result.here() ? Math.round(result.distance()) + " m" : result.entry().dimension().identifier().getPath();
        MutableComponent line = Component.literal("  " + (index + 1) + ". ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(result.entry().title()).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" x" + result.count() + (result.inside() ? " " + JelloText.t("containersearch.finder.inShulker", "(in a shulker)") : "")).withStyle(ChatFormatting.AQUA))
                .append(Component.literal("  " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + ", " + where).withStyle(ChatFormatting.GRAY));
        if (worldFeatures() && result.here()) {
            String command = CommandManager.CHAT_COMMAND_CHAR + "find goto " + (index + 1);
            line.append(Component.literal("  " + JelloText.t("containersearch.finder.goHere", "[Go here]")).withStyle(Style.EMPTY.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent.SuggestCommand(command))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal(JelloText.t("containersearch.finder.puts", "Puts {0} in the chat box", command))))));
        }
        return line;
    }

    /** "Go here" for the {@code index}-th (from 1) result of the last search; a message for the user. */
    public static String goTo(int index) {
        if (!worldFeatures()) {
            return JelloText.t("containersearch.finder.jelloOnly", "Go here is Jello only");
        }
        if (index < 1 || index > last.size()) {
            return last.isEmpty() ? JelloText.t("containersearch.finder.searchFirst", "Search first: .find <item>") : JelloText.t("containersearch.finder.pick", "Pick 1 to {0}", last.size());
        }
        Result result = last.get(index - 1);
        Minecraft minecraft = Minecraft.getInstance();
        if (!result.here() || minecraft.level == null) {
            return JelloText.t("containersearch.finder.otherDimension", "That container is in another dimension");
        }
        String label = result.entry().title();
        GotoHandle handle = PathingService.get().goTo(result.entry().pos(), minecraft.level.dimension(), GotoOptions.defaults(label));
        if (handle.accepted()) {
            highlightedAt = System.currentTimeMillis();
            last = List.of(result);
            return JelloText.t("containersearch.finder.going", "Going to {0}", label);
        }
        return JelloText.t("containersearch.finder.cannotGo", "Cannot go there: {0}", handle.failureReason());
    }

    public static void clearHighlight() {
        highlightedAt = 0L;
    }

    /** Results to outline and how visible (1 to 0 over the last 2 s of {@link #HIGHLIGHT_MILLIS}); empty when none. */
    public static List<Result> highlighted() {
        if (!worldFeatures() || alpha() <= 0.0F) {
            return List.of();
        }
        return last;
    }

    public static float alpha() {
        long age = System.currentTimeMillis() - highlightedAt;
        if (highlightedAt == 0L || age >= HIGHLIGHT_MILLIS) {
            return 0.0F;
        }
        long fadeStart = HIGHLIGHT_MILLIS - 2000L;
        return age < fadeStart ? 1.0F : 1.0F - (age - fadeStart) / 2000.0F;
    }
}
