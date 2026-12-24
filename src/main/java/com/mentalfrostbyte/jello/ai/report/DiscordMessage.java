package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One message for Discord, as text. What was asked and why it ended pass {@link Scrub}; the rest are counts. A goal's log
 * is never sent.
 *
 * @param picture the file to attach, or null
 */
record DiscordMessage(String text, @Nullable Path picture) {
    private static final int MAX = 1_900;
    private static final int MAX_LINE = 200;

    enum Kind {
        FINISHED(ReportSettings.Switch.WHEN_FINISHED), STUCK(ReportSettings.Switch.WHEN_STUCK), DIED(ReportSettings.Switch.WHEN_DIED);

        final ReportSettings.Switch when;

        Kind(ReportSettings.Switch when) {
            this.when = when;
        }
    }

    /** What a job that ended is worth, or null (the player ended it, or closed the game). */
    static @Nullable Kind kind(JobReport.End end) {
        return switch (end) {
            case DONE -> Kind.FINISHED;
            case FAILED, LOST_CONNECTION -> Kind.STUCK;
            case DIED -> Kind.DIED;
            case RUNNING, STOPPED, GAME_CLOSED -> null;
        };
    }

    static String test() {
        return JelloText.t("ai.report.msg.test", "Jello AI: messages work. This is where you hear when a job is done, stuck, or you died.");
    }

    /**
     * @param where  where the player is or was, or null
     * @param server the server's address or the world's name; only used when {@code scrub} lets it through
     */
    static String write(Kind kind, JobReport r, Scrub scrub, @Nullable BlockPos where, @Nullable String server) {
        List<String> lines = new ArrayList<>();
        String title = switch (kind) {
            case FINISHED -> JelloText.t("ai.report.msg.finished", "Jello AI is done");
            case STUCK -> r.end() == JobReport.End.LOST_CONNECTION ? JelloText.t("ai.report.msg.lost", "Jello AI lost the connection")
                    : r.running() ? JelloText.t("ai.report.msg.waiting", "Jello AI is stuck and waits for you")
                    : JelloText.t("ai.report.msg.stuck", "Jello AI gave up");
            case DIED -> r.running() ? JelloText.t("ai.report.msg.diedGoesOn", "You died, and Jello AI goes on")
                    : JelloText.t("ai.report.msg.died", "You died, and Jello AI stopped");
        };
        lines.add("**" + title + "**: " + plain(asked(r.record().spec(), scrub)));
        String why = why(kind, r, scrub);
        if (why != null) {
            lines.add(plain(why));
        }
        lines.add(ReportWords.took(r));
        String gained = ReportWords.items(r.gained(), 6);
        if (!gained.isEmpty()) {
            lines.add(JelloText.t("ai.report.gained", "Got {0}", gained));
        }
        String trouble = ReportWords.trouble(r);
        if (!trouble.isEmpty()) {
            lines.add(trouble);
        }
        String cost = ReportWords.cost(r.planner());
        if (cost != null) {
            lines.add(cost);
        }
        if (scrub.coordinates() && where != null) {
            lines.add(JelloText.t("ai.report.msg.where", "Where: {0}, {1}", AiWords.dimension(r.record().dimension()), AiWords.coords(where)));
        }
        if (scrub.server() && server != null) {
            lines.add(JelloText.t("ai.report.msg.server", "On: {0}", plain(server)));
        }
        String text = String.join("\n", lines);
        return text.length() > MAX ? text.substring(0, MAX) + "…" : text;
    }

    /** What the player asked for. Their own words can hold anything, so those only go with every switch on. */
    private static String asked(JobSpec spec, Scrub scrub) {
        if (!scrub.names() && spec instanceof JobSpec.Follow f && !f.mob()) {
            return JelloText.t("ai.report.msg.follow", "Follow a player");
        }
        if (!scrub.all() && spec instanceof JobSpec.Goal g && g.task() != null) {
            return g.item().isEmpty() ? JelloText.t("ai.report.msg.goal", "A goal")
                    : AiWords.t("ai.name.goal", "Get {0}", g.count() + " " + ReportWords.item(g.item()));
        }
        return scrub.clean(AiWords.jobName(spec));
    }

    /** A message's line as Discord shows it: without the marks of {@link #plain}. */
    static String shown(String line) {
        return line.replaceAll("\\\\([\\\\*_~`|>\\[\\]()<#@])", "$1");
    }

    private static @Nullable String why(Kind kind, JobReport r, Scrub scrub) {
        if (kind == Kind.DIED) {
            return null;
        }
        if (r.running()) {
            return r.stops().isEmpty() ? null : scrub.clean(r.stops().get(r.stops().size() - 1).text());
        }
        // What a model wrote can name a place or a player in words nothing here knows.
        boolean modelled = r.planner() != null || r.record().spec() instanceof JobSpec.Goal g && g.task() != null;
        return r.record().reason() == null || modelled && !scrub.all() ? null : scrub.clean(r.record().reason());
    }

    /** One line, with Discord's marks shown as they are. */
    private static String plain(String text) {
        String line = text.replaceAll("\\s+", " ").strip();
        if (line.length() > MAX_LINE) {
            line = line.substring(0, MAX_LINE) + "…";
        }
        return line.replaceAll("([\\\\*_~`|>\\[\\]()<#@])", "\\\\$1");
    }

    // ---- the request -------------------------------------------------------------------------------------------

    /** Nobody is pinged, whatever the text says, and links don't unfold. */
    static String json(String text) {
        JsonObject o = new JsonObject();
        o.addProperty("content", text);
        o.addProperty("username", "Jello AI");
        o.addProperty("flags", 4);
        JsonObject mentions = new JsonObject();
        mentions.add("parse", new JsonArray());
        o.add("allowed_mentions", mentions);
        return o.toString();
    }

    /** The form Discord takes a file in: the message as {@code payload_json}, then the picture. */
    static byte[] form(String text, byte[] jpeg, String boundary) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n"
                + json(text) + "\r\n--" + boundary
                + "\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"picture.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.writeBytes(jpeg);
        out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
