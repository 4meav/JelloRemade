package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One card under the Tell Jello box: a job ready to run, or a refused one with its reason (boards t02, t03).
 *
 * @param tool       the tool the model called
 * @param title      one line ("Mine 20 iron ore")
 * @param spec       the job; null when refused before the checks (Edit then opens an empty screen)
 * @param refusal    why it can't run, or null when it can
 * @param notes      lines under the title, in order
 * @param permission what the server's rules said, or null when not asked (refused before the checks)
 * @param estimate   quick numbers, {@link Estimate#UNKNOWN} when there are none
 */
public record TellCard(String tool, String title, @Nullable JobSpec spec, @Nullable String refusal, List<String> notes,
                       Permission.@Nullable Value permission, Estimate estimate) {
    public TellCard {
        notes = List.copyOf(notes);
    }

    /** Run and Add to queue are offered. */
    public boolean ready() {
        return this.spec != null && this.refusal == null;
    }

    /** The job is a mining job (Mine or Area): mining rules and the "Mining" permission apply. */
    public boolean mining() {
        return this.spec instanceof JobSpec.Mine || this.spec instanceof JobSpec.Area;
    }
}
