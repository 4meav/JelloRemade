package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A {@link JobReport} as text and back. Pictures aren't in it: they are the files beside it. */
final class ReportJson {
    static final int VERSION = 1;

    /** What is written: the report, and which run of the game wrote it when (for a job cut off mid-way). */
    record Saved(int version, JobReport.End end, JobRecord record, List<JobReport.StepTime> steps, Map<String, Integer> gained,
                 List<JobReport.Death> deaths, List<JobReport.Stop> stops, Map<String, Integer> toolsWorn,
                 List<AiStatus.GoalLog> log, AiStatus.@Nullable Planner planner, String owner) {
        JobReport report(String id) {
            return new JobReport(id, this.record, this.end, this.steps, this.gained, this.deaths, this.stops, this.toolsWorn,
                    this.log, this.planner, List.of());
        }
    }

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping()
            .registerTypeAdapterFactory(new Specs())
            .registerTypeHierarchyAdapter(BlockPos.class, text(p -> p.getX() + " " + p.getY() + " " + p.getZ(), ReportJson::pos))
            .registerTypeHierarchyAdapter(ResourceKey.class, ReportJson.<ResourceKey<?>>text(k -> k.identifier().toString(),
                    s -> ResourceKey.create(Registries.DIMENSION, Identifier.parse(s))))
            .registerTypeAdapter(LocalTime.class, text(LocalTime::toString, LocalTime::parse))
            .create();

    private ReportJson() {
    }

    static String write(JobReport r, String owner) {
        return GSON.toJson(new Saved(VERSION, r.end(), r.record(), r.steps(), r.gained(), r.deaths(), r.stops(), r.toolsWorn(),
                r.log(), r.planner(), owner));
    }

    /** @throws JsonParseException for anything that isn't a whole report */
    static Saved read(String text) {
        try {
            Saved saved = GSON.fromJson(text, Saved.class);
            if (saved == null || saved.version() != VERSION || saved.record() == null || saved.record().spec() == null
                    || saved.record().outcome() == null || saved.end() == null) {
                throw new JsonParseException("Not a report");
            }
            saved.report("check");
            return saved;
        } catch (JsonParseException e) {
            throw e;
        } catch (RuntimeException e) { // a value a record refuses
            throw new JsonParseException(e);
        }
    }

    private static BlockPos pos(String s) {
        String[] p = s.split(" ");
        return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
    }

    private static <T> TypeAdapter<T> text(Function<T, String> write, Function<String, T> read) {
        return new TypeAdapter<T>() {
            @Override
            public void write(JsonWriter out, T value) throws IOException {
                out.value(write.apply(value));
            }

            @Override
            public T read(JsonReader in) throws IOException {
                return read.apply(in.nextString());
            }
        }.nullSafe();
    }

    /** A {@link JobSpec} with its kind beside its values. */
    private static final class Specs implements TypeAdapterFactory {
        private static final String KIND = "kind";

        @Override
        public <T> @Nullable TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
            if (type.getRawType() != JobSpec.class) {
                return null;
            }
            TypeAdapter<JobSpec> adapter = new TypeAdapter<JobSpec>() {
                @Override
                public void write(JsonWriter out, JobSpec value) throws IOException {
                    JsonObject o = gson.toJsonTree(value, value.getClass()).getAsJsonObject();
                    o.addProperty(KIND, value.getClass().getSimpleName());
                    gson.toJson(o, out);
                }

                @Override
                public JobSpec read(JsonReader in) throws IOException {
                    JsonElement e = JsonParser.parseReader(in);
                    String kind = e.getAsJsonObject().get(KIND).getAsString();
                    for (Class<?> c : JobSpec.class.getPermittedSubclasses()) {
                        if (c.getSimpleName().equals(kind)) {
                            return (JobSpec) gson.fromJson(e, c);
                        }
                    }
                    throw new JsonParseException("No such job: " + kind);
                }
            };
            @SuppressWarnings("unchecked")
            TypeAdapter<T> out = (TypeAdapter<T>) adapter.nullSafe();
            return out;
        }
    }
}
