package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * The report's switches, saved in {@code jello/ai/report.json} on every change. The webhook's address is not among them
 * ({@link AiReports#setWebhook}).
 */
public final class ReportSettings {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");

    public enum Switch {
        /** Messages to Discord at all. Off by default. */
        DISCORD(false),
        /** A message when a job is done. */
        WHEN_FINISHED(true),
        /** A message when a job gives up, waits for an answer for a minute, or the connection is lost. */
        WHEN_STUCK(true),
        /** A message when the player died. */
        WHEN_DIED(true),
        /** Puts coordinates and the dimension in messages. */
        SEND_COORDINATES(false),
        /** Puts the server's address, or the world's name, in messages. */
        SEND_SERVER(false),
        /** Puts player names in messages. */
        SEND_NAMES(false),
        /** Attaches the job's last picture. */
        SEND_PICTURE(false),
        /** Takes pictures for the reports. */
        PICTURES(true),
        /** "While you were away" when the player moves again: a line in chat and the card in Jello AI's menu. */
        AWAY_CARD(true);

        private final boolean first;

        Switch(boolean first) {
            this.first = first;
        }

        /** Its name in the file. */
        private String key() {
            StringBuilder out = new StringBuilder();
            for (String word : this.name().toLowerCase(java.util.Locale.ROOT).split("_")) {
                out.append(out.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
            }
            return out.toString();
        }
    }

    /** How many reports a world can keep, the most first. */
    public static final List<Integer> KEEP = List.of(100, 50, 20);

    private final @Nullable Path file;
    private final Executor disk;
    private int keep = KEEP.getFirst();
    private final Map<Switch, Boolean> values = new EnumMap<>(Switch.class);

    /** @param file null keeps them in memory (tests) */
    ReportSettings(@Nullable Path file, Executor disk) {
        this.file = file;
        this.disk = disk;
        JsonObject json = null;
        try {
            json = file == null ? null : ConfigIO.read(file);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Couldn't read the report settings ({})", e.getClass().getSimpleName());
        }
        for (Switch s : Switch.values()) {
            JsonElement value = json == null ? null : json.get(s.key());
            this.values.put(s, value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() ? value.getAsBoolean() : s.first);
        }
        JsonElement kept = json == null ? null : json.get("keepReports");
        if (kept != null && kept.isJsonPrimitive() && kept.getAsJsonPrimitive().isNumber() && KEEP.contains(kept.getAsInt())) {
            this.keep = kept.getAsInt();
        }
    }

    /** How many reports each world keeps. */
    public synchronized int keep() {
        return this.keep;
    }

    /** One of {@link #KEEP}. The older ones go when the next report is written, not before. */
    public synchronized void setKeep(int reports) {
        if (!KEEP.contains(reports)) {
            throw new IllegalArgumentException("Not one of " + KEEP);
        }
        if (this.keep != reports) {
            this.keep = reports;
            this.save();
        }
    }

    public synchronized boolean on(Switch s) {
        return this.values.get(s);
    }

    public synchronized void set(Switch s, boolean on) {
        if (this.values.put(s, on) != on) {
            this.save();
        }
    }

    private void save() {
        if (this.file == null) {
            return;
        }
        JsonObject json = new JsonObject();
        this.values.forEach((key, value) -> json.addProperty(key.key(), value));
        json.addProperty("keepReports", this.keep);
        Path to = this.file;
        this.disk.execute(() -> {
            try {
                ConfigIO.write(to, json);
            } catch (IOException e) {
                LOGGER.warn("Couldn't save the report settings ({})", e.getClass().getSimpleName());
            }
        });
    }
}
