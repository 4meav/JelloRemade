package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** {@code .ai design <text>}, {@code change <text>}, {@code build} and {@code discard}; replies go to chat. */
public final class DesignChat {
    /** What a line asks for. */
    public enum Verb {
        DESIGN, CHANGE, BUILD, DISCARD
    }

    public record Line(Verb verb, String text) {
    }

    private static final Pattern LINE = Pattern.compile("\\s*design(?:\\s+(.*))?", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private DesignChat() {
    }

    /** The design line in {@code .ai <line>}, or null when it is for something else. */
    public static @Nullable Line read(String line) {
        Matcher m = LINE.matcher(line);
        if (!m.matches()) {
            return null;
        }
        String rest = m.group(1) == null ? "" : m.group(1).strip();
        String[] first = rest.split("\\s+", 2);
        return switch (first[0].toLowerCase(Locale.ROOT)) {
            case "change" -> new Line(Verb.CHANGE, first.length > 1 ? first[1].strip() : "");
            case "build" -> first.length > 1 ? new Line(Verb.DESIGN, first[1].strip()) : new Line(Verb.BUILD, "");
            case "discard" -> first.length > 1 ? new Line(Verb.DESIGN, rest) : new Line(Verb.DISCARD, "");
            default -> new Line(Verb.DESIGN, rest);
        };
    }

    /** What {@code .ai design …} can end in, for tab. */
    public static List<String> complete(String partial) {
        String typed = partial.stripLeading().toLowerCase(Locale.ROOT);
        return List.of("design a small oak cabin with a porch", "design change make it taller", "design build", "design discard").stream()
                .filter(option -> option.startsWith(typed)).toList();
    }

    /** False when nothing came of it; a reply says why. */
    public static boolean run(Line line, Consumer<String> say) {
        Designer designer = Designer.get();
        switch (line.verb()) {
            case BUILD -> {
                StartResult result = designer.build();
                say.accept(result.accepted() ? JelloText.t("ai.design.chat.build", "Building {0}.", designer.view().name()) : refusal(result));
                return result.accepted();
            }
            case DISCARD -> {
                String why = designer.discard();
                say.accept(why == null ? JelloText.t("ai.design.chat.discarded", "The design is gone.") : why);
                return why == null;
            }
            default -> {
                String why = ask(line.text(), line.verb() == Verb.CHANGE, say);
                if (why != null) {
                    say.accept(why);
                }
                return why == null;
            }
        }
    }

    /** Tell Jello's Run and Add to queue: a design is no job, so it is asked for at once; only building it can wait. */
    public static StartResult start(JobSpec.Design design, boolean queue, Consumer<String> say) {
        if (design.action() == JobSpec.Design.Action.BUILD) {
            return Designer.get().build(queue);
        }
        String why = ask(design.label(), design.action() == JobSpec.Design.Action.CHANGE, say);
        return why == null ? new StartResult(StartResult.Outcome.STARTED, 0, null, null) : StartResult.refused(why);
    }

    /** Designs or changes, and says in chat how it goes. Returns why there is no design, or null. */
    private static @Nullable String ask(String text, boolean change, Consumer<String> say) {
        Designer designer = Designer.get();
        Consumer<DesignView> done = view -> say.accept(told(view));
        String why = change ? designer.change(text, done) : designer.design(text, done);
        if (why == null && designer.view().busy()) {
            say.accept(JelloText.t("ai.design.chat.thinking", "Designing…"));
        }
        return why;
    }

    private static String told(DesignView view) {
        if (view.error() != null) {
            return view.error();
        }
        String line = JelloText.t("ai.design.chat.ready", "{0}: {1} × {2} × {3}, {4} blocks. Look at the preview, then .ai design build.",
                view.name(), view.sizeX(), view.sizeY(), view.sizeZ(), String.format("%,d", view.blocks()));
        if (view.costKnown() && view.dollars() > 0) {
            line += " " + JelloText.t("ai.design.chat.cost", "It cost about {0}.", String.format(Locale.ROOT, "$%.3f", view.dollars()));
        }
        return view.notes().isEmpty() ? line : line + " " + String.join(" ", view.notes());
    }

    private static String refusal(StartResult result) {
        return result.outcome() == StartResult.Outcome.NEEDS_ANSWER
                ? JelloText.t("ai.cmd.needsAnswer", "Open Jello AI and answer the question about this server's rules first.")
                : result.reason() != null ? result.reason() : JelloText.t("ai.cmd.refused", "Jello AI can't do that here.");
    }
}
