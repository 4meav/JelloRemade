package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Everything Jello AI says on screen, in one place so the Hub, the HUD card, toasts, the Atlas and commands say it the
 * same way. Every sentence goes through {@link JelloText}; module and engine names stay English.
 */
public final class AiWords {
    /** U+2212, the boards' minus in coordinates and Y levels. */
    public static final String MINUS = "−";
    /** The only first words {@link #lowerFirst} changes in German; any other one can be a noun. */
    private static final Set<String> GERMAN_ARTICLES = Set.of("Der", "Die", "Das", "Den", "Dem", "Ein", "Eine", "Einen", "Einem", "Einer");

    private AiWords() {
    }

    public static String t(String key, String english, Object... args) {
        return args.length == 0 ? JelloText.t(key, english) : JelloText.t(key, english, args);
    }

    // ------------------------------------------------------------------------------------------------ numbers

    /** "1,204"; negatives with a real minus. */
    /** A count or amount, grouped as Jello's language writes it: "1,204", "1.204" in German. Not for coordinates. */
    public static String num(long n) {
        return com.mentalfrostbyte.jello.i18n.JelloNumbers.count(n);
    }

    /** A coordinate or Y level, never grouped, with a real minus: "1204", "−58", the same in every language. */
    public static String coord(long n) {
        return n < 0 ? MINUS + Math.abs(n) : Long.toString(n);
    }

    public static String coords(BlockPos pos) {
        return coord(pos.getX()) + " " + coord(pos.getY()) + " " + coord(pos.getZ());
    }

    public static String coords(BlockPos pos, boolean yKnown) {
        return yKnown ? coords(pos) : coord(pos.getX()) + " ~ " + coord(pos.getZ());
    }

    /** "287 m", "1.2 km". */
    public static String distance(double blocks) {
        if (blocks < 0) {
            return "–";
        }

        if (blocks >= 1000.0) {
            return JelloNumbers.decimal(blocks / 1000.0, 1) + " km";
        }

        return Math.round(blocks) + " m";
    }

    /** "1:12", "1:02:40"; "–" when unknown. */
    public static String clock(long millis) {
        if (millis < 0) {
            return "–";
        }

        long s = millis / 1000L;
        long h = s / 3600L;
        long m = s / 60L % 60L;
        long sec = s % 60L;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    public static String eta(double ticks) {
        return ticks < 0 ? "–" : clock(Math.round(ticks * 50.0));
    }

    /** A rough time: "about 1:10", in words from 10 minutes on ("about 40 min"); "" when unknown. */
    public static String roughly(double ticks) {
        if (ticks < 0) {
            return "";
        }

        return t("ai.time.roughly", "about {0}", ticks < 12_000 ? eta(Math.max(100.0, Math.ceil(ticks / 100.0) * 100.0)) : about(ticks));
    }

    /** "96 blocks to clear". */
    public static String blocksToClear(long blocks) {
        return blocks == 0 ? t("ai.area.nothing_here", "nothing to clear") : blocks == 1 ? t("ai.area.to_clear_one", "1 block to clear")
                : t("ai.area.to_clear", "{0} blocks to clear", num(blocks));
    }

    /** A long time in words for "about …": "40 min", "1 hour", "6 hours"; "–" when unknown. */
    public static String about(double ticks) {
        if (ticks < 0) {
            return "–";
        }

        long minutes = Math.max(1L, Math.round(ticks / 1200.0));
        if (minutes < 60L) {
            return t("ai.time.about_min", "{0} min", minutes);
        }

        long hours = Math.round(minutes / 60.0);
        return hours == 1L ? t("ai.time.about_hour", "1 hour") : t("ai.time.about_hours", "{0} hours", hours);
    }

    /** "just now", "14 min ago", "3 h ago", "2 days ago". */
    public static String ago(long atMs) {
        long d = Math.max(0L, System.currentTimeMillis() - atMs) / 1000L;
        if (d < 60L) {
            return t("ai.time.now", "just now");
        }

        if (d < 3600L) {
            return t("ai.time.min", "{0} min ago", d / 60L);
        }

        if (d < 86400L) {
            return t("ai.time.hours", "{0} h ago", d / 3600L);
        }

        long days = d / 86400L;
        return days == 1 ? t("ai.time.day", "yesterday") : t("ai.time.days", "{0} days ago", days);
    }

    /** The history's "when": "Today 14:22", "Yesterday", "Mon", "12 Dec". */
    public static String when(long atMs) {
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        return when(atMs, java.time.LocalDate.now(zone), zone);
    }

    static String when(long atMs, java.time.LocalDate today, java.time.ZoneId zone) {
        java.time.LocalDateTime at = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(atMs), zone);
        long days = java.time.temporal.ChronoUnit.DAYS.between(at.toLocalDate(), today);
        if (days <= 0) {
            return t("ai.when.today", "Today {0}", String.format(Locale.ROOT, "%d:%02d", at.getHour(), at.getMinute()));
        } else if (days == 1) {
            return t("ai.when.yesterday", "Yesterday");
        } else if (days < 7) {
            return com.mentalfrostbyte.jello.i18n.JelloNumbers.weekday(at.getDayOfWeek());
        }

        return com.mentalfrostbyte.jello.i18n.JelloNumbers.dayMonth(at);
    }

    public static String dimension(@Nullable ResourceKey<Level> dimension) {
        return W2Services.dimensionName(dimension);
    }

    /** "Jello AI 1.0" → "Jello AI". */
    public static String engineName(String engine) {
        int space = engine.lastIndexOf(' ');
        if (space > 0 && space + 1 < engine.length() && Character.isDigit(engine.charAt(space + 1))) {
            return engine.substring(0, space);
        }

        return engine;
    }

    /** English plural of an item name for counts ("Diamonds"); other languages keep the name. */
    public static String plural(String name) {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        if (!lang.startsWith("en") || name.isEmpty() || name.endsWith("s")) {
            return name;
        }

        return name + "s";
    }

    // ------------------------------------------------------------------------------------------------ jobs

    /** The Hub's big line for a running job: "Going to Village", "Mine 32 diamonds". */
    public static String jobTitle(JobSpec job) {
        return switch (job) {
            case JobSpec.GoTo g -> t("ai.job.goto", "Going to {0}", g.label());
            case JobSpec.GoToBlock g -> t("ai.job.goto", "Going to {0}", g.label());
            case JobSpec.Follow f -> t("ai.job.follow", "Following {0}", f.label());
            case JobSpec.Explore e -> t("ai.job.explore", "Exploring");
            case JobSpec.Mine m -> t("ai.job.mine", "Mine {0}", m.label());
            case JobSpec.Area a -> t("ai.job.area", "Clear {0}", a.label());
            case JobSpec.Stash s when s.take() -> t("ai.job.take", "Taking {0} from {1}", chestItems(s), s.label());
            case JobSpec.Stash s when !s.items().isEmpty() -> t("ai.job.put", "Putting {0} in {1}", chestItems(s), s.label());
            case JobSpec.Stash s -> t("ai.job.stash", "Stashing at {0}", s.label());
            case JobSpec.Sort s when s.look() -> t("ai.job.sort_look", "Looking into new chests");
            case JobSpec.Sort s -> t("ai.job.sort", "Sorting {0}", s.label());
            case JobSpec.Restock r -> t("ai.job.restock", "Restocking");
            case JobSpec.Fly f -> t("ai.job.fly", "Flying to {0}", f.label());
            case JobSpec.Farm f -> jobName(f);
            case JobSpec.Goal g -> t("ai.job.goal", "{0} overnight", g.label());
            case JobSpec.Fill f -> switch (f.shape()) {
                case FILL -> t("ai.job.fill", "Filling a box");
                case WALLS -> t("ai.job.walls", "Building walls");
                case SHELL -> t("ai.job.shell", "Building a shell");
                case REPLACE -> t("ai.job.replace", "Replacing {0}", blockNames(f.replace()));
            };
            case JobSpec.Build b when b.change() != null -> b.label();
            case JobSpec.Build b when b.only() -> t("ai.job.materials", "Getting what {0} needs", b.label());
            case JobSpec.Build b -> t("ai.job.build", "Building {0}", b.label());
            case JobSpec.Trade tr -> tr.buy() ? t("ai.job.buy", "Buying {0}", tr.label()) : t("ai.job.sell", "Selling {0}", tr.label());
            case JobSpec.Design d -> jobName(d);
        };
    }

    /** A Fly job's route ending this close to the place (blocks across) walks to it; farther, it walks to the take-off spot. */
    private static final int FLY_THERE = 8;

    /**
     * The running job's big line: {@link #jobTitle(JobSpec)}, but a Fly job on the ground with a route says where it walks:
     * "Walking to Home" for the rest after a flight that came down short, "Walking to the take-off spot" before one.
     */
    public static String jobTitle(JobSpec job, @Nullable RouteView route) {
        return jobTitle(job, route, ElytraFlight.get().flying());
    }

    static String jobTitle(JobSpec job, @Nullable RouteView route, boolean flying) {
        if (job instanceof JobSpec.Fly f && !flying && route != null && route.path().size() > 1) {
            BlockPos end = route.goal() != null ? route.goal() : route.path().getLast();
            long dx = end.getX() - f.pos().getX();
            long dz = end.getZ() - f.pos().getZ();
            return dx * dx + dz * dz <= FLY_THERE * FLY_THERE ? t("ai.job.fly_walk", "Walking to {0}", f.label())
                    : t("ai.job.fly_spot", "Walking to the take-off spot");
        }

        return jobTitle(job);
    }

    /** A queue row's title: what will happen ("Go to Home", "Mine 64 iron"). */
    public static String jobName(JobSpec job) {
        return switch (job) {
            case JobSpec.GoTo g -> t("ai.name.goto", "Go to {0}", g.label());
            case JobSpec.GoToBlock g -> t("ai.name.goto", "Go to {0}", g.label());
            case JobSpec.Follow f -> t("ai.name.follow", "Follow {0}", f.label());
            case JobSpec.Explore e -> e.direction() != null ? t("ai.name.explore_dir", "Explore {0}", e.direction().getName())
                    : t("ai.name.explore", "Explore");
            case JobSpec.Mine m -> t("ai.name.mine", "Mine {0}", m.label());
            case JobSpec.Area a -> t("ai.name.area", "Clear {0}", a.label());
            case JobSpec.Stash s when s.take() -> t("ai.name.take", "Take {0} from {1}", chestItems(s), s.label());
            case JobSpec.Stash s when !s.items().isEmpty() -> t("ai.name.put", "Put {0} in {1}", chestItems(s), s.label());
            case JobSpec.Stash s -> t("ai.name.stash", "Stash everything at {0}", s.label());
            case JobSpec.Sort s when s.look() -> t("ai.name.sort_look", "Look into new chests");
            case JobSpec.Sort s -> t("ai.name.sort", "Sort {0}", s.label());
            case JobSpec.Restock r -> t("ai.name.restock", "Restock");
            case JobSpec.Fly f -> t("ai.name.fly", "Fly to {0}", f.label());
            case JobSpec.Farm f -> t("ai.name.farm", "Farm {0}", AiFarmWords.crops(f.crops()));
            case JobSpec.Goal g -> t("ai.name.goal", "Get {0}", g.label());
            case JobSpec.Fill f -> switch (f.shape()) {
                case FILL -> t("ai.name.fill", "Fill {0}", f.label());
                case WALLS -> t("ai.name.walls", "Walls round {0}", f.label());
                case SHELL -> t("ai.name.shell", "Shell round {0}", f.label());
                case REPLACE -> t("ai.name.replace", "Replace {0}", blockNames(f.replace()));
            };
            case JobSpec.Build b when b.change() != null -> b.label();
            case JobSpec.Build b when b.only() -> t("ai.name.materials", "Materials for {0}", b.label());
            case JobSpec.Build b -> t("ai.name.build", "Build {0}", b.label());
            case JobSpec.Trade tr -> tr.buy() ? t("ai.name.buy", "Buy {0}", tr.label()) : t("ai.name.sell", "Sell {0}", tr.label());
            case JobSpec.Design d -> switch (d.action()) {
                case NEW -> t("ai.name.design", "Design: {0}", d.label());
                case CHANGE -> t("ai.name.design_change", "Change the design: {0}", d.label());
                case BUILD -> t("ai.name.build", "Build {0}", d.label());
            };
        };
    }

    /** A queue row's second line: how ("Strip mine at Y 16", "Overworld · 412 64 −180"). */
    public static String jobDetail(JobSpec job) {
        return switch (job) {
            case JobSpec.GoTo g -> dimension(g.dimension()) + " · " + coords(g.pos(), g.yKnown());
            case JobSpec.GoToBlock g -> t("ai.detail.block", "Nearest {0}", AiKit.itemName(g.blockId()));
            case JobSpec.Follow f -> f.mob() ? t("ai.detail.follow_mob", "Nearest of its kind, {0} blocks behind", f.distance())
                    : t("ai.detail.follow", "{0} blocks behind", f.distance());
            case JobSpec.Explore e -> e.limit() > 0 ? t("ai.detail.explore_limit", "New chunks, up to {0}", distance(e.limit()))
                    : t("ai.detail.explore", "New chunks until stopped");
            case JobSpec.Mine m -> mineHow(m);
            case JobSpec.Area a -> t("ai.detail.area", "{0} × {1} × {2} · {3} blocks", a.sizeX(), a.sizeY(), a.sizeZ(), num(a.volume()));
            case JobSpec.Stash s -> dimension(s.place().dimension()) + " · " + coords(s.place().pos());
            case JobSpec.Sort s when s.look() -> t("ai.detail.sort_look", "Opens those nobody has opened. Nothing moves");
            case JobSpec.Sort s -> t("ai.detail.sort", "Every chest in the storage room");
            case JobSpec.Restock r -> restock(r);
            case JobSpec.Fly f -> dimension(f.dimension()) + " · " + coords(f.pos(), f.yKnown())
                    + (f.takeOff() == ElytraFlight.TakeOff.HIGH_SPOT_FIRST
                    ? " · " + t("ai.detail.fly_high", "from a high spot") : "");
            case JobSpec.Farm f -> AiFarmWords.where(f) + " · " + AiFarmWords.how(f);
            case JobSpec.Goal g -> AiGoalWords.how(g);
            case JobSpec.Fill f -> t("ai.detail.fill", "With {0}", blockName(f.block())) + " · "
                    + t("ai.card.area_size", "{0} × {1} × {2}", f.sizeX(), f.sizeY(), f.sizeZ());
            case JobSpec.Build b when b.only() -> t("ai.detail.build_only", "What the loaded schematic still needs, without building it");
            case JobSpec.Build b when b.gather() -> t("ai.detail.build_gather", "The loaded schematic · gets what it needs first");
            case JobSpec.Build b -> t("ai.detail.build", "The loaded schematic");
            case JobSpec.Trade tr -> !tr.buy() ? t("ai.detail.sell", "To the villager that pays the most")
                    : (tr.maxPrice() == 0 ? t("ai.detail.buy", "From the cheapest villager")
                    : tr.each() ? t("ai.detail.buy_each", "For {0} emeralds each at most", num(tr.maxPrice()))
                    : t("ai.detail.buy_max", "For {0} emeralds at most", num(tr.maxPrice())))
                    + (tr.reroll() ? " · " + t("ai.detail.buy_reroll", "rerolls a librarian if needed") : "")
                    + (tr.sellFirst() ? " · " + t("ai.detail.buy_sell_first", "sells things first if short of emeralds") : "");
            case JobSpec.Design d -> d.action() == JobSpec.Design.Action.BUILD ? t("ai.detail.design_build", "The design in the preview")
                    : t("ai.detail.design", "Shows a preview, builds nothing yet");
        };
    }

    /** "Keeps 64 × torch, 32 × steak on you". */
    private static String restock(JobSpec.Restock r) {
        if (r.keep().isEmpty()) {
            return r.putAway() ? t("ai.detail.restock_away", "Puts the rest away, then fetches what is missing")
                    : t("ai.detail.restock", "Fetches what is missing on you");
        }
        List<String> items = new java.util.ArrayList<>();
        r.keep().forEach(k -> items.add(num(k.count()) + " × " + lowerName(blockName(k.item()))));
        return t("ai.detail.restock_keep", "Keeps {0} on you", String.join(", ", items));
    }

    /** "Branch mine at Y −58" → "branch mine at Y −58": only the first letter. */
    public static String lowerFirst(String text) {
        return lowerFirst(text, JelloText.language());
    }

    static String lowerFirst(String text, JelloLanguage language) {
        if (text.isEmpty() || language == JelloLanguage.GERMAN && !GERMAN_ARTICLES.contains(text.split(" ", 2)[0])) {
            return text;
        }

        return text.substring(0, 1).toLowerCase(Locale.ROOT) + text.substring(1);
    }

    /** Jello's own words in lower case, inside a line. German keeps its capitals: its nouns have them everywhere. */
    public static String lower(String text) {
        return lower(text, JelloText.language());
    }

    /** As {@link #lower(String)} for an item's or a block's name: those are in Minecraft's language, not in Jello's. */
    public static String lowerName(String name) {
        return lower(name, JelloLanguage.forMinecraft(JelloText.minecraftCode()));
    }

    static String lower(String text, JelloLanguage language) {
        return language == JelloLanguage.GERMAN ? text : text.toLowerCase(Locale.ROOT);
    }

    /** "Branch mine at Y −58". */
    public static String mineHow(JobSpec.Mine m) {
        String pattern = pattern(m.pattern());
        if (m.y() == Integer.MIN_VALUE || m.pattern() == JobSpec.Pattern.NEAREST_KNOWN || m.pattern() == JobSpec.Pattern.SEEN) {
            return pattern;
        }

        return t("ai.detail.mine_at", "{0} at Y {1}", pattern, coord(m.y()));
    }

    public static String pattern(JobSpec.Pattern pattern) {
        return switch (pattern) {
            case NEAREST_KNOWN -> t("ai.pattern.nearest", "Nearest known");
            case SEEN -> t("ai.pattern.seen", "Blocks you have seen");
            case BRANCH -> t("ai.pattern.branch", "Branch mine");
            case STRIP -> t("ai.pattern.strip", "Strip mine");
            case TUNNEL -> t("ai.pattern.tunnel", "Tunnel");
        };
    }

    /** "Mossy Stone Bricks", or "Stone and 2 more". */
    static String blockNames(List<String> ids) {
        return ids.isEmpty() ? "" : ids.size() == 1 ? blockName(ids.getFirst())
                : t("ai.blocks.more", "{0} and {1} more", blockName(ids.getFirst()), ids.size() - 1);
    }

    private static String blockName(String id) {
        try {
            return AiKit.itemName(id);
        } catch (RuntimeException e) {
            return id.substring(id.indexOf(':') + 1).replace('_', ' '); // no item components yet (unit tests)
        }
    }

    /** What a job that builds is building, in a sentence: "28 more for the walls". */
    public static String built(JobSpec job) {
        return !(job instanceof JobSpec.Fill f) ? job.label() : switch (f.shape()) {
            case FILL -> t("ai.built.fill", "the box");
            case WALLS -> t("ai.built.walls", "the walls");
            case SHELL -> t("ai.built.shell", "the shell");
            case REPLACE -> t("ai.built.replace", "the swap");
        };
    }

    /** The item a job's icon shows. */
    public static String jobIcon(JobSpec job) {
        return switch (job) {
            case JobSpec.GoTo g -> "minecraft:compass";
            case JobSpec.GoToBlock g -> g.blockId();
            case JobSpec.Follow f -> "minecraft:lead";
            case JobSpec.Explore e -> "minecraft:filled_map";
            case JobSpec.Mine m -> m.blocks().isEmpty() ? "minecraft:iron_pickaxe" : m.blocks().getFirst();
            case JobSpec.Area a -> "minecraft:diamond_shovel";
            case JobSpec.Stash s -> "minecraft:chest";
            case JobSpec.Sort s -> "minecraft:barrel";
            case JobSpec.Restock r -> r.keep().isEmpty() ? "minecraft:chest" : r.keep().getFirst().item();
            case JobSpec.Fly f -> "minecraft:elytra";
            case JobSpec.Farm f -> "minecraft:wheat";
            case JobSpec.Goal g -> g.item();
            case JobSpec.Fill f -> f.block();
            case JobSpec.Build b -> "minecraft:bricks";
            case JobSpec.Trade tr -> tr.item();
            case JobSpec.Design d -> "minecraft:oak_door";
        };
    }

    /** It places blocks from the bag and chests: a schematic, or a box. */
    public static boolean builds(@Nullable JobSpec job) {
        return job instanceof JobSpec.Build b && !b.only() || job instanceof JobSpec.Fill;
    }

    public static boolean isMining(@Nullable JobSpec job) {
        return job instanceof JobSpec.Mine || job instanceof JobSpec.Area;
    }

    public static String step(AiStatus.StepKind kind, int step, int steps) {
        if (step <= 0) {
            return "";
        }

        String of = steps > 0 ? " " + t("ai.step.of", "of {0}", steps) : "";
        return switch (kind) {
            case SEGMENT -> t("ai.step.segment", "Segment {0}", step) + of;
            case BRANCH -> t("ai.step.branch", "Branch {0}", step) + of;
            case LAYER -> t("ai.step.layer", "Layer {0}", step) + of;
            case TRIP -> t("ai.step.trip", "Trip {0}", step) + of;
            case GOAL -> t("ai.step.goal", "Step {0}", step) + of;
            case NONE -> "";
        };
    }

    /** The phase chip's words. */
    public static String phase(AiStatus status) {
        return switch (status.phase()) {
            case IDLE -> t("ai.phase.idle", "Idle");
            case PLANNING -> AiFarmWords.waiting(status) ? AiFarmWords.stage(AiStatus.Farming.Stage.WAITING) : t("ai.phase.planning", "Planning");
            case RUNNING -> status.job() instanceof JobSpec.Goal ? t("ai.phase.goal", "Goal")
                    : isMining(status.job()) ? t("ai.phase.mining", "Mining")
                    : status.farming() != null ? AiFarmWords.stage(AiFarmWords.stage(status))
                    : status.job() instanceof JobSpec.Follow ? t("ai.phase.following", "Following")
                    : status.job() instanceof JobSpec.Explore ? t("ai.phase.exploring", "Exploring")
                    : status.job() instanceof JobSpec.Fly && ElytraFlight.get().flying() ? t("ai.phase.flying", "Flying")
                    : swimming() ? t("ai.phase.swimming", "Swimming")
                    : t("ai.phase.walking", "Walking");
            case PAUSED -> t("ai.phase.paused", "Paused");
            case SAFETY_STOP -> t("ai.phase.safety", "Safety stop");
            case STUCK -> t("ai.phase.stuck", "Stuck");
            case GUIDING -> t("ai.phase.guiding", "Guiding");
            case DONE -> t("ai.phase.done", "Done");
        };
    }

    /** In the water on the way: the HUD card says "Swimming across" then, so the Hub and the Atlas say so too. */
    private static boolean swimming() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc != null && mc.player != null && mc.player.isInWater();
    }

    public static AiKit.Chip phaseChip(AiStatus.Phase phase) {
        return switch (phase) {
            case IDLE -> AiKit.Chip.NEU;
            case PLANNING, RUNNING, GUIDING -> AiKit.Chip.AC;
            case PAUSED, SAFETY_STOP -> AiKit.Chip.WA;
            case STUCK -> AiKit.Chip.BAD;
            case DONE -> AiKit.Chip.OK;
        };
    }

    // ------------------------------------------------------------------------------------------------ stops

    /** "32 × oak planks", "oak planks and 2 more", "everything": what a chest job takes or puts away. */
    public static String chestItems(JobSpec.Stash s) {
        if (s.items().isEmpty()) {
            return t("ai.chest.everything", "everything");
        }
        String name = lowerName(blockName(s.items().getFirst()));
        String group = com.mentalfrostbyte.jello.ai.jobs.AiItems.groupName(s.items());
        String what = group != null ? group : s.items().size() == 1 ? name
                : s.items().size() == 2 ? t("ai.chest.two", "{0} and {1}", name, lowerName(blockName(s.items().get(1))))
                : t("ai.chest.and_more", "{0} and {1} more", name, s.items().size() - 1);
        return s.count() > 0 ? num(s.count()) + " × " + what : what;
    }

    public static String safetyTitle(AiStatus.SafetyStop.Reason reason) {
        return switch (reason) {
            case LAVA -> t("ai.safety.lava", "Lava ahead");
            case WATER -> t("ai.safety.air", "Out of air"); // a WATER stop only ever means the air ran out
            case LOW_HEALTH -> t("ai.safety.health", "Low health");
            case HOSTILE -> t("ai.safety.hostile", "A hostile mob is close");
            case CREEPER -> t("ai.safety.creeper", "A creeper is close");
            case FALL -> t("ai.safety.fall", "A big drop ahead");
            case DAMAGE -> t("ai.safety.damage", "Taking damage");
            case TOOL_WORN -> t("ai.safety.tool", "Tool almost broken");
            case INVENTORY_FULL -> t("ai.safety.full", "Inventory full");
            case NO_FOOD -> t("ai.safety.food", "Out of food");
            case NO_SEEDS -> t("ai.safety.no_seeds", "No seeds to replant");
            case NO_MATERIALS -> t("ai.safety.no_materials", "Blocks are missing");
            case NO_TOOL -> t("ai.safety.no_tool", "No pickaxe");
        };
    }

    /** The paragraph under a safety stop's title, with the spot marked for ink. */
    public static String safetyBody(AiStatus.SafetyStop stop) {
        String what = stop.detail() != null ? stop.detail() : switch (stop.reason()) {
            case LAVA -> t("ai.safety.lava_what", "lava");
            case WATER -> t("ai.safety.water_what", "water");
            case FALL -> t("ai.safety.fall_what", "a drop it can't land safely");
            default -> null;
        };
        if (stop.reason() == AiStatus.SafetyStop.Reason.NO_MATERIALS) {
            return t("ai.safety.materials_body", "Not in your bag or in a chest Jello AI knows: {0}.", what);
        }
        String at = stop.at() != null ? " " + t("ai.safety.at", "at {0}", "*" + coords(stop.at()) + "*") : "";
        String safe = t("ai.safety.safe", "You and your items are safe.");
        if (stop.reason() == AiStatus.SafetyStop.Reason.WATER) { // out of air, so not "stopped before" anything
            return t("ai.safety.air_body", "Jello stopped to swim up for air{0}.", at) + " " + safe;
        }
        if (what != null) {
            return t("ai.safety.before", "Jello stopped before {0}{1}.", what, at) + " " + safe;
        }

        return t("ai.safety.stopped", "Jello stopped{0}.", at) + " " + safe;
    }

    /** {@link #safetyBody(AiStatus.SafetyStop)}, with the farm's own words when it is out of seeds. */
    public static String safetyBody(AiStatus.SafetyStop stop, AiStatus status) {
        AiStatus.Farming farming = status.farming();
        return stop.reason() == AiStatus.SafetyStop.Reason.NO_SEEDS && farming != null ? AiFarmWords.noSeeds(farming) : safetyBody(stop);
    }

    /** A choice's row title. */
    public static String choice(AiChoice choice, AiStatus status) {
        return switch (choice) {
            case RESUME -> t("ai.choice.resume", "Carry on");
            case SEAL_AND_GO -> status.safetyStop() != null && status.safetyStop().reason() == AiStatus.SafetyStop.Reason.WATER
                    ? t("ai.choice.seal_water", "Block the water and carry on") : t("ai.choice.seal", "Seal it and carry on");
            case DIG_AROUND -> isMining(status.job()) ? t("ai.choice.dig_around", "Dig around it") : t("ai.choice.go_around", "Find a way around");
            case GO_HOME -> t("ai.choice.home", "Go home");
            case STOP -> t("ai.choice.stop", "Stop the job");
            case ALLOW_BREAKING -> t("ai.choice.allow", "Allow breaking blocks for this trip");
            case GUIDE_ME -> t("ai.choice.guide", "Guide me");
            case RETRY -> t("ai.choice.retry", "Try again");
            case TAKE_FROM_CHEST -> t("ai.choice.take_chest", "Take seeds from the chest");
            case LEAVE_BARE -> t("ai.choice.leave_bare", "Leave them bare");
            case SKIP_THEM -> t("ai.choice.skip_them", "Skip them");
            case NEXT_JOB -> t("ai.key.next", "Next job");
        };
    }

    /** A choice's row sub-line. */
    public static String choiceDetail(AiChoice choice, AiStatus status) {
        AiStatus.Supplies supplies = status.supplies();
        AiStatus.Mining mining = status.mining();
        return switch (choice) {
            case RESUME -> builds(status.job()) ? t("ai.choice.resume_build_sub", "Looks in your bag and the chests again")
                    : t("ai.choice.resume_sub", "Goes on as planned");
            case SEAL_AND_GO -> supplies != null && supplies.throwaway() != null
                    ? t("ai.choice.seal_sub", "Places {0} over it (you have {1})", lowerName(AiKit.itemName(supplies.throwaway())), supplies.throwawayCount())
                    : t("ai.choice.seal_sub_none", "Places a block over it");
            case DIG_AROUND -> isMining(status.job()) ? t("ai.choice.dig_around_sub", "Starts a new branch to the side")
                    : t("ai.choice.go_around_sub", "Plans a path that keeps away from it");
            case GO_HOME -> mining != null && mining.gained() > 0 && mining.target() != null
                    ? t("ai.choice.home_sub", "Takes the {0} {1} back to Home", mining.gained(), lowerName(plural(AiKit.itemName(mining.target()))))
                    : t("ai.choice.home_sub_plain", "Ends the job and walks back to Home");
            case STOP -> t("ai.choice.stop_sub", "Ends the job where you are");
            case ALLOW_BREAKING -> t("ai.choice.allow_sub", "Breaks and places blocks on this trip only");
            case GUIDE_ME -> t("ai.choice.guide_sub", "Draws the way; you walk");
            case RETRY -> t("ai.choice.retry_sub", "Runs the whole retry ladder again");
            case TAKE_FROM_CHEST -> t("ai.choice.take_chest_sub", "Walks to the farm's chest for more, then plants them");
            case LEAVE_BARE -> t("ai.choice.leave_bare_sub", "Farms on; those spots stay empty");
            case SKIP_THEM -> builds(status.job()) ? t("ai.choice.skip_build_sub", "Builds the rest without them")
                    : t("ai.choice.skip_them_sub", "Leaves the crops it can't reach until the next round");
            case NEXT_JOB -> t("ai.key.next_sub", "Skips to the next job in the queue");
        };
    }

    /** {@code text} with the mark that ends a sentence, when it has none: "。" in Chinese and Japanese. */
    public static String sentence(String text) {
        String s = text.strip();
        if (s.isEmpty() || ".!?…。！？".indexOf(s.charAt(s.length() - 1)) >= 0) {
            return s;
        }

        return s + (s.charAt(s.length() - 1) >= 0x2E80 ? "。" : ".");
    }

    /** Two sentences after each other; Chinese and Japanese have no space between them. */
    public static String sentences(String first, String second) {
        String s = sentence(first);
        return s.isEmpty() || s.charAt(s.length() - 1) >= 0x2E80 ? s + second : s + " " + second;
    }

    /** The primary button for a picked choice ("Seal and resume"). */
    public static String choiceAction(AiChoice choice) {
        return switch (choice) {
            case RESUME -> t("ai.action.resume", "Resume");
            case SEAL_AND_GO -> t("ai.action.seal", "Seal and resume");
            case DIG_AROUND -> t("ai.action.around", "Go around");
            case GO_HOME -> t("ai.action.home", "Go home");
            case STOP -> t("ai.action.stop", "Stop");
            case ALLOW_BREAKING -> t("ai.action.allow", "Allow breaking");
            case GUIDE_ME -> t("ai.action.guide", "Guide me");
            case RETRY -> t("ai.action.retry", "Try again");
            case TAKE_FROM_CHEST -> t("ai.action.take_chest", "Take from chest");
            case LEAVE_BARE -> t("ai.action.leave_bare", "Leave bare");
            case SKIP_THEM -> t("ai.action.skip_them", "Skip them");
            case NEXT_JOB -> t("ai.key.next", "Next job");
        };
    }

    public static String attempt(AiStatus.Stuck.Attempt attempt) {
        return switch (attempt.kind()) {
            case AGAIN -> attempt.value() > 0 ? t("ai.stuck.again", "Tried again after {0} seconds", attempt.value())
                    : t("ai.stuck.again_now", "Tried again");
            case WIDER -> t("ai.stuck.wider", "Tried to get within {0} blocks", attempt.value());
            case COLUMN -> t("ai.stuck.column", "Tried the column, any height");
            case BREAKING -> t("ai.stuck.breaking", "Tried breaking through");
            case OTHER_WAY -> t("ai.stuck.other", "Tried another way");
        };
    }

    // ------------------------------------------------------------------------------------------------ finished jobs

    /** "32 diamonds mined", "Arrived at Village", "Stopped: Mine 32 diamonds". */
    public static String recordTitle(JobRecord record) {
        JobSpec spec = record.spec();
        if (record.outcome() == JobRecord.Outcome.DONE) {
            AiStatus.Mining mined = record.mining();
            if (spec instanceof JobSpec.Mine m && mined != null && mined.wanted() > 0 && mined.gained() < mined.wanted()) {
                // ended short: "2 of 4 iron ore", not "4 iron ore mined"; shortReason says why, on the line under it
                return t("ai.done.mine_of", "{0} of {1}", mined.gained(), m.label());
            }

            if (spec instanceof JobSpec.Area a && record.reason() != null) {
                // blocks are left (the server put them back, or nothing breaks them): not "cleared"
                return t("ai.done.area_short", "{0} dug", a.label());
            }

            return switch (spec) {
                case JobSpec.GoTo g -> t("ai.done.goto", "Arrived at {0}", g.label());
                case JobSpec.GoToBlock g -> t("ai.done.goto", "Arrived at {0}", g.label());
                case JobSpec.Follow f -> t("ai.done.follow", "Followed {0}", f.label());
                case JobSpec.Explore e -> t("ai.done.explore", "Explored {0}", distance(record.walked()));
                case JobSpec.Mine m -> t("ai.done.mine", "{0} mined", m.label());
                case JobSpec.Area a -> t("ai.done.area", "{0} cleared", a.label());
                case JobSpec.Stash s when s.take() -> t("ai.done.take", "Took {0} from {1}", chestItems(s), s.label());
                case JobSpec.Stash s when !s.items().isEmpty() -> t("ai.done.put", "Put {0} in {1}", chestItems(s), s.label());
                case JobSpec.Stash s -> t("ai.done.stash", "Stashed at {0}", s.label());
                case JobSpec.Sort s when s.look() -> t("ai.done.sort_look", "Looked into the new chests");
                case JobSpec.Sort s -> t("ai.done.sort", "Sorted {0}", s.label());
                case JobSpec.Restock r -> t("ai.done.restock", "Restocked");
                case JobSpec.Fly f -> t("ai.done.fly", "Landed at {0}", f.label());
                case JobSpec.Farm f -> t("ai.done.farm", "Farmed {0}", AiFarmWords.crops(f.crops()));
                case JobSpec.Goal g -> t("ai.done.goal", "Got {0}", g.label());
                case JobSpec.Fill f -> switch (f.shape()) {
                    case FILL -> t("ai.done.fill", "{0} filled", f.label());
                    case WALLS -> t("ai.done.walls", "Walls built");
                    case SHELL -> t("ai.done.shell", "Shell built");
                    case REPLACE -> t("ai.done.replace", "{0} replaced", blockNames(f.replace()));
                };
                case JobSpec.Build b when b.change() != null -> b.label();
                case JobSpec.Build b when b.only() -> t("ai.done.materials", "Got what {0} needs", b.label());
                case JobSpec.Build b -> t("ai.done.build", "{0} built", b.label());
                case JobSpec.Trade tr -> jobName(tr);
                case JobSpec.Design d -> jobName(d);
            };
        }

        return jobName(spec);
    }

    /** Why a mining or area job ended short ("No more known iron ore nearby", "3 blocks left"), or null. */
    public static @Nullable String shortReason(JobRecord record) {
        AiStatus.Mining mined = record.mining();
        if (record.outcome() == JobRecord.Outcome.DONE && record.spec() instanceof JobSpec.Trade) {
            return record.reason(); // "Bought 16 × ender pearl for 80 emeralds"
        }
        if (record.outcome() == JobRecord.Outcome.DONE && record.spec() instanceof JobSpec.Area) {
            return record.reason(); // "3 blocks left"
        }
        return record.outcome() == JobRecord.Outcome.DONE && record.spec() instanceof JobSpec.Mine && mined != null && mined.wanted() > 0
                && mined.gained() < mined.wanted() ? record.reason() : null;
    }

    public static String outcome(JobRecord.Outcome outcome) {
        return switch (outcome) {
            case DONE -> t("ai.outcome.done", "Done");
            case STOPPED -> t("ai.outcome.stopped", "Stopped");
            case FAILED -> t("ai.outcome.failed", "Failed");
        };
    }

    public static AiKit.Chip outcomeChip(JobRecord.Outcome outcome) {
        return switch (outcome) {
            case DONE -> AiKit.Chip.OK;
            case STOPPED -> AiKit.Chip.NEU;
            case FAILED -> AiKit.Chip.BAD;
        };
    }

    public static String engineMode(com.mentalfrostbyte.jello.ai.api.AiSettings.Engine engine) {
        return switch (engine) {
            case AUTO -> t("ai.engine.auto", "Auto");
            case JELLO_AI -> "Jello AI";
            case BARITONE -> "Baritone";
        };
    }
}
