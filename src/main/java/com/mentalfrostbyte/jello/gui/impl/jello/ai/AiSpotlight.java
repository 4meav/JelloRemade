package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiMineScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiPlaces;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jello AI in the Spotlight (board 18). Typed phrases get a "Jello AI" group of jobs to start ("mine 32 diamonds", "go
 * home", "follow Kaito", "stop"); the index gets Jello AI's screens and a few of its switches.
 */
public final class AiSpotlight {
    private static final Pattern MINE = Pattern.compile("^(?:mine|dig|get)\\s+(?:(\\d{1,4})\\s+)?([a-z ]+?)$");
    // longest first: "go to village" is "village", not "to village"
    private static final Pattern GO = Pattern.compile("^(?:go to|goto|go|walk to|take me to)\\s+(.+)$");
    private static final Pattern FOLLOW = Pattern.compile("^follow\\s+(\\S+)$");
    /** "farm", "auto farm", "farm wheat carrots", "harvest here" (b5-ai-engine, CR-B5-AI-FARM). */
    private static final Pattern FARM = Pattern.compile("^(?:auto ?)?(?:farm|harvest)(?:ing)?(?:\\s+(.+))?$");
    private static final int ACCENT = 0xFF3D99F6;

    private AiSpotlight() {
    }

    // ------------------------------------------------------------------------------------------------ phrases

    /** The Jello AI rows for what was typed; empty when it is not a Jello AI phrase or Jello AI is not running. */
    public static List<PaletteItem> answer(String typed) {
        JelloAi ai = JelloAi.get();
        String q = typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        List<PaletteItem> out = new ArrayList<>();
        if (!ai.available() || q.length() < 3 || Minecraft.getInstance().player == null) {
            return out;
        }

        if (q.equals("stop") && ai.status().active()) {
            out.add(row("stop", t("ai.spot.stop", "Stop Jello AI"), AiWords.jobTitle(ai.status().job(), ai.route()), UxIcons.STOP, null, ai::stop));
        } else if ((q.equals("pause") || q.equals("resume")) && ai.status().active()) {
            out.add(row("pause", ai.isPaused() ? t("ai.spot.resume", "Resume Jello AI") : t("ai.spot.pause", "Pause Jello AI"),
                    AiWords.jobTitle(ai.status().job(), ai.route()), ai.isPaused() ? UxIcons.PLAY : UxIcons.PAUSE, null, ai::togglePause));
        }

        Matcher mine = MINE.matcher(q);
        if (mine.matches()) {
            AiMineScreen.Ore ore = ore(mine.group(2));
            if (ore != null) {
                mine(out, ore, mine.group(1) == null ? 32 : Math.max(1, Integer.parseInt(mine.group(1))));
            }
        }

        String where = goWhere(q);
        if (where != null) {
            for (AiPlaces.Place place : AiPlaces.all()) {
                if (place.name().toLowerCase(Locale.ROOT).startsWith(where)) {
                    JobSpec.GoTo spec = new JobSpec.GoTo(place.pos(), place.dim(), place.yKnown(), place.name(), JobSpec.Precision.NEAR, 2,
                            false, false);
                    out.add(row("go:" + place.name(), t("ai.spot.go", "Go to {0}", place.name()), away(place.pos()), UxIcons.GO,
                            t("ai.spot.enter", "Enter"), () -> AiActions.run(spec, false)));
                    if (out.size() >= 3) {
                        break;
                    }
                }
            }
        }

        Matcher farm = FARM.matcher(q);
        if (farm.matches()) {
            farm(out, farm.group(1));
        }

        Matcher follow = FOLLOW.matcher(q);
        if (follow.matches()) {
            for (AbstractClientPlayer player : Minecraft.getInstance().level.players()) {
                String name = player.getName().getString();
                if (player != Minecraft.getInstance().player && name.toLowerCase(Locale.ROOT).startsWith(follow.group(1))) {
                    JobSpec.Follow spec = new JobSpec.Follow(name, false, 3, name);
                    out.add(row("follow:" + name, t("ai.spot.follow", "Follow {0}", name), away(player.blockPosition()), UxIcons.FRIEND,
                            t("ai.spot.enter", "Enter"), () -> AiActions.run(spec, false)));
                }
            }
        }

        return out;
    }

    /**
     * Spotlight Go to (r2-g7): "go to " (or "goto ") typed in the Spotlight hands the rest to Go to's own field, scoped
     * to places, blocks, players and coordinates. Returns whether it took over.
     */
    public static boolean goToScope(String typed) {
        String q = typed.toLowerCase(Locale.ROOT);
        int cut = q.startsWith("go to ") ? 6 : q.startsWith("goto ") ? 5 : -1;
        if (cut < 0 || !JelloAi.get().available() || Minecraft.getInstance().player == null) {
            return false;
        }

        String rest = typed.substring(cut);
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToSpotlight(rest)));
        return true;
    }

    /** The place a go phrase names ("go to the village" is "village"), or null when it is not one. */
    static @Nullable String goWhere(String q) {
        Matcher go = GO.matcher(q);
        return go.matches() ? go.group(1).replaceFirst("^the ", "") : null;
    }

    /**
     * "Farm wheat around you" (once round) and "Keep farming wheat around you", {@link AiGrammar#FARM_RADIUS} blocks
     * around the player; crops named after the word, every crop when none. Other words: no rows.
     */
    private static void farm(List<PaletteItem> out, @Nullable String rest) {
        List<JobSpec.Crop> crops = new ArrayList<>();
        if (rest != null) {
            for (String word : rest.split(" ")) {
                JobSpec.Crop crop = AiGrammar.crop(word);
                if (crop != null) {
                    if (!crops.contains(crop)) {
                        crops.add(crop);
                    }
                } else if (!List.of("here", "around", "me", "crops", "my", "the", "farm").contains(word)) {
                    return;
                }
            }
        }
        BlockPos feet = Minecraft.getInstance().player.blockPosition();
        String what = crops.isEmpty() ? t("ai.cmd.farm.around", "around you")
                : String.join(", ", crops.stream().map(AiGrammar::cropWord).toList());
        JobSpec.Farm once = JobSpec.Farm.around(feet, AiGrammar.FARM_RADIUS, List.copyOf(crops), true, null, false, false, what);
        JobSpec.Farm keep = JobSpec.Farm.around(feet, AiGrammar.FARM_RADIUS, List.copyOf(crops), true, null, false, true, what);
        out.add(row("farm", t("ai.spot.farm", "Farm {0}", what),
                t("ai.spot.farm_sub", "{0} blocks around you · once round", AiGrammar.FARM_RADIUS), UxIcons.PLAY,
                t("ai.spot.enter", "Enter"), () -> AiActions.run(once, false)));
        out.add(row("farm_keep", t("ai.spot.farm_keep", "Keep farming {0}", what),
                t("ai.spot.farm_keep_sub", "Waits for crops to grow back"), UxIcons.PLAY, null, () -> AiActions.run(keep, false)));
    }

    /** "Mine 32 diamonds", "Go to the nearest diamond ore", "Mine diamonds until I stop". */
    private static void mine(List<PaletteItem> out, AiMineScreen.Ore ore, int count) {
        JelloAi ai = JelloAi.get();
        MineRules rules = ai.settings().mineRules();
        String what = ore.chip().toLowerCase(Locale.ROOT);
        String label = count + " " + what;
        JobSpec.Mine branch = new JobSpec.Mine(ore.blocks(), count, JobSpec.Pattern.BRANCH, ore.bestY(), 3, 32, 1, 2, null, true, rules,
                label);
        PaletteItem first = row("mine", t("ai.spot.mine", "Mine {0}", label),
                t("ai.spot.branch_at", "{0} at Y {1}", AiWords.pattern(JobSpec.Pattern.BRANCH), AiWords.coord(ore.bestY())), UxIcons.PLAY,
                t("ai.spot.enter_tab", "Enter · Tab to set up"), () -> AiActions.run(branch, false));
        first.tab = () -> AiScreens.mineBlock(ore.blocks().getFirst());
        out.add(first);

        Known known = knownOf(ore.blocks());
        if (known.nearest() != null) {
            BlockPos at = known.nearest();
            String name = singular(ore);
            JobSpec.GoTo spec = new JobSpec.GoTo(at, Minecraft.getInstance().level.dimension(), true,
                    t("ai.spot.nearest_label", "the nearest {0}", name), JobSpec.Precision.NEAR, 2, false, false);
            out.add(row("nearest", t("ai.spot.nearest", "Go to the nearest {0}", name), AiWords.distance(known.distance()) + " · "
                            + (known.seenOnly() ? t("ai.spot.seen", "seen") : t("ai.spot.loaded", "in loaded chunks")), UxIcons.GO, null,
                    () -> AiActions.run(spec, false)));
        }

        JobSpec.Mine strip = new JobSpec.Mine(ore.blocks(), 0, JobSpec.Pattern.STRIP, Minecraft.getInstance().player.getBlockY(), 3, 0, 1, 2,
                Minecraft.getInstance().player.getDirection(), true, rules, what);
        out.add(row("until", t("ai.spot.until", "Mine {0} until I stop", what), t("ai.spot.strip_ahead", "Strip mine, straight ahead"),
                UxIcons.PLAY, null, () -> AiActions.run(strip, false)));
    }

    private static Known knownOf(List<String> blocks) {
        return JelloAi.get().known(blocks).values().stream().filter(k -> k.nearest() != null)
                .min(java.util.Comparator.comparingDouble(Known::distance)).orElse(Known.NONE);
    }

    private static AiMineScreen.@Nullable Ore ore(String word) {
        String w = word.trim();
        for (AiMineScreen.Ore ore : AiMineScreen.PICKS) {
            String key = ore.key();
            String chip = ore.chip().toLowerCase(Locale.ROOT);
            if (w.equals(key) || w.equals(chip) || key.startsWith(w) && w.length() >= 3 || (w + "s").equals(key)
                    || w.equals(singular(ore)) || w.equals(singular(ore).replace(" ore", ""))) {
                return ore;
            }
        }

        return w.equals("netherite") ? AiMineScreen.PICKS.stream().filter(o -> o.key().equals("debris")).findFirst().orElse(null) : null;
    }

    /** "diamond ore", "ancient debris". */
    private static String singular(AiMineScreen.Ore ore) {
        String id = ore.blocks().getFirst();
        return id.substring(id.indexOf(':') + 1).replace('_', ' ');
    }

    private static String away(BlockPos pos) {
        Player me = Minecraft.getInstance().player;
        return me == null ? AiWords.coords(pos) : AiWords.distance(Math.sqrt(me.blockPosition().distSqr(pos))) + " · " + AiWords.coords(pos);
    }

    private static PaletteItem row(String key, String title, String subtitle, UxIcons icon, @Nullable String right, Runnable run) {
        PaletteItem item = PaletteIndex.action("ai:" + key, title, subtitle, icon, run);
        item.art = new PaletteItem.Art.Tile(ACCENT, icon);
        if (right != null) {
            item.right = () -> right;
        }

        return item;
    }

    /** A section under the Jello AI rows: its kind's header and the rows. */
    public record Section(PaletteItem.Kind kind, List<PaletteItem> items) {
    }

    /**
     * Board 18's sections under a mine phrase: the hub and Mine setup, then the Torches switch, taken from the index
     * so pins and recents work as everywhere else. Empty for any other phrase.
     */
    public static List<Section> related(String typed, List<PaletteItem> all) {
        String q = typed.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        Matcher mine = MINE.matcher(q);
        if (!JelloAi.get().available() || !mine.matches() || ore(mine.group(2)) == null) {
            return List.of();
        }

        List<Section> out = new ArrayList<>();
        List<PaletteItem> screens = pick(all, "action:open:hub", "action:ai:mine"); // PaletteIndex.screen's keys
        if (!screens.isEmpty()) {
            out.add(new Section(PaletteItem.Kind.SCREEN, screens));
        }
        List<PaletteItem> settings = pick(all, "action:ai-set:torches");
        if (!settings.isEmpty()) {
            out.add(new Section(PaletteItem.Kind.SETTING, settings));
        }
        return out;
    }

    private static List<PaletteItem> pick(List<PaletteItem> all, String... keys) {
        List<PaletteItem> out = new ArrayList<>();
        for (String key : keys) {
            all.stream().filter(item -> key.equals(item.key)).findFirst().ifPresent(out::add);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ index

    /** Jello AI's screens and switches, searchable like the rest of the Spotlight (the hub is ScreenItems' "Open Jello AI"). */
    public static void add(List<PaletteItem> items) {
        items.add(screen("mine", t("ai.spot.mine_setup", "Mine setup"), t("ai.spot.mine_setup_sub", "Pick blocks, pattern and rules"),
                UxIcons.PLAY, "jello ai mine ore strip branch", parent -> AiScreens.mine(parent, false)));
        items.add(screen("goto", t("ai.spot.goto", "Go to"), t("ai.spot.goto_sub", "A place, coordinates or a player"), UxIcons.GO,
                "jello ai walk travel path", parent -> AiScreens.goTo(parent, false)));
        items.add(screen("area", t("ai.spot.area", "Clear an area"), t("ai.spot.area_sub", "Dig out a box, layer by layer"), UxIcons.MAP,
                "jello ai area excavate quarry", parent -> AiScreens.area(parent, false)));
        items.add(screen("queue", t("ai.spot.queue", "Jello AI queue"), t("ai.spot.queue_sub", "Jobs waiting and done"), UxIcons.LIST,
                "jello ai jobs history", AiScreens::queue));
        items.add(screen("settings", t("ai.spot.settings", "Jello AI settings"), t("ai.spot.settings_sub", "Engine, safety, mining rules, keys"),
                UxIcons.SETTING, "jello ai engine baritone safety keys", parent -> AiScreens.settings(parent, 0)));

        JelloAi ai = JelloAi.get();
        items.add(toggle("torches", t("ai.spot.torches", "Torches"), t("ai.spot.torches_sub", "One when the light reaches 0"),
                () -> ai.settings().mineRules().torches(), on -> ai.settings().setMineRules(torches(ai.settings().mineRules(), on))));
        items.add(toggle("path", t("ai.spot.path", "Show the path"), t("ai.spot.path_sub", "In the world while a job runs"),
                () -> ai.settings().showPath(), on -> ai.settings().setShowPath(on)));
    }

    private static PaletteItem screen(String key, String title, String subtitle, UxIcons icon, String alt,
                                      Consumer<net.minecraft.client.gui.screens.@Nullable Screen> open) {
        PaletteItem item = PaletteIndex.screen("ai:" + key, title, subtitle, icon, () -> open.accept(Minecraft.getInstance().gui.screen()));
        item.alt = alt;
        return item;
    }

    private static PaletteItem toggle(String key, String title, String subtitle, java.util.function.BooleanSupplier get,
                                      Consumer<Boolean> set) {
        PaletteItem item = new PaletteItem(PaletteItem.Kind.SETTING, "action:ai-set:" + key, title, subtitle, UxIcons.SETTING);
        item.path = new String[]{"Jello AI"};
        item.alt = "jello ai";
        item.state = get;
        item.tab = () -> set.accept(!get.getAsBoolean());
        item.run = host -> item.tab.run();
        return item;
    }

    private static MineRules torches(MineRules r, boolean on) {
        return new MineRules(r.whenFull(), r.slotsLeft(), r.stash(), r.junk(), r.fortune(), r.silkTouch(), r.neverBreakTool(), r.toolFloor(),
                r.hotbarOnly(), on, r.eat(), r.eatBelow(), r.whenDone());
    }

    private static String t(String key, String english, Object... args) {
        return AiWords.t(key, english, args);
    }
}
