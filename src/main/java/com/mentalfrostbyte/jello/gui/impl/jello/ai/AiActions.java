package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainStep;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Routines;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toasts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * What the screens do with a job: start or queue it through {@link JelloAi}, and say what happened when it did not
 * start. Server-rule questions open the rules dialog, then the same request runs again.
 */
public final class AiActions {
    private AiActions() {
    }

    /** Starts {@code spec}, or queues it when {@code queue}; true when it was accepted. */
    public static boolean run(JobSpec spec, boolean queue) {
        return handle(() -> queue ? JelloAi.get().enqueue(spec) : JelloAi.get().start(spec), spec);
    }

    public static boolean handle(Supplier<StartResult> request) {
        return handle(request, null);
    }

    /**
     * Runs a request and answers the result: a toast when refused, the rules dialog when the server's rules ask (in the
     * words for {@code job}, when it is known).
     */
    public static boolean handle(Supplier<StartResult> request, @Nullable JobSpec job) {
        StartResult result = request.get();
        switch (result.outcome()) {
            case QUEUED -> toast(AiWords.t("ai.toast.queued", "Added to the queue"), null);
            case GUIDING -> toast(AiWords.t("ai.toast.guiding", "Guide only here"), job instanceof JobSpec.Farm
                    ? AiWords.t("ai.toast.guiding_farm", "This server's rules ban bots: Jello marks the ripe crops and you harvest.")
                    : AiWords.t("ai.toast.guiding_body", "This server's rules ban bots: Jello draws the way and you walk."));
            case NEEDS_ANSWER -> AiRulesDialog.ask(result.ask(), job, () -> handle(request, job));
            case REFUSED -> toast(AiWords.t("ai.toast.refused", "Jello AI can't do that"), result.reason());
            default -> {
            }
        }

        return result.accepted();
    }

    public static void toast(String title, @Nullable String body) {
        Ui6Toast toast = new Ui6Toast(title).seconds(4.0F);
        if (body != null && !body.isEmpty()) {
            toast.body(body);
        }

        Ui6Toasts.show(toast);
    }

    // ------------------------------------------------------------------------------------------------ routines

    /** The routine step a finished job turns into, or null when Routines has no such step. */
    public static @Nullable ChainStep routineStep(JobSpec spec) {
        return switch (spec) {
            case JobSpec.GoTo g -> ChainStep.create(ChainStep.Kind.GOTO_COORDS, ChainStep.When.SUCCESS)
                    .withTarget(g.pos().getX() + " " + g.pos().getY() + " " + g.pos().getZ(), g.label());
            case JobSpec.Mine m -> {
                ChainStep.MinePreset preset = preset(m.blocks());
                yield preset == null ? null : ChainStep.create(ChainStep.Kind.MINE, ChainStep.When.SUCCESS)
                        .withTarget(preset.name(), preset.label).withAmount(Math.max(1, m.quantity()));
            }
            default -> null;
        };
    }

    private static ChainStep.@Nullable MinePreset preset(List<String> blocks) {
        for (String id : blocks) {
            Identifier rl = Identifier.tryParse(id);
            if (rl == null) {
                continue;
            }

            Item item = BuiltInRegistries.ITEM.getValue(rl);
            for (ChainStep.MinePreset preset : ChainStep.MinePreset.values()) {
                if (preset.blocks.stream().anyMatch(block -> block.asItem() == item)) {
                    return preset;
                }
            }
        }

        return null;
    }

    /** "Save as routine" on a finished job; false when it can't be one. */
    public static boolean saveAsRoutine(JobRecord record) {
        ChainStep step = routineStep(record.spec());
        if (step == null) {
            return false;
        }

        List<ChainStep> steps = List.of(step);
        String name = Routines.suggestName(steps);
        Routines.put(name, steps);
        toast(AiWords.t("ai.toast.routine", "Saved as a routine"), name);
        return true;
    }

    /** "Save as routine" on the queue: every job that can be a routine step, in order. */
    public static boolean saveQueueAsRoutine(List<JobSpec> jobs) {
        List<ChainStep> steps = new java.util.ArrayList<>();
        for (JobSpec job : jobs) {
            ChainStep step = routineStep(job);
            if (step != null) {
                steps.add(step);
            }
        }

        if (steps.isEmpty()) {
            toast(AiWords.t("ai.toast.routine_none", "Nothing here can be a routine yet"), null);
            return false;
        }

        String name = Routines.suggestName(steps);
        Routines.put(name, steps);
        toast(AiWords.t("ai.toast.routine", "Saved as a routine"), name);
        return true;
    }
}
