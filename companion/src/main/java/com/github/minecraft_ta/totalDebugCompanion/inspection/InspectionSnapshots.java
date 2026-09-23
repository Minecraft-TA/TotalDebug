package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Recently captured baselines for one project, kept in memory so they can be compared with later inspections. */
public final class InspectionSnapshots {
    static final int CAPACITY = 64;

    private final Map<String, Inspection> baselines = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Inspection> eldest) {
            return size() > CAPACITY;
        }
    };

    /** Keeps the latest baseline for the inspection's subject. */
    public synchronized void capture(Inspection inspection) {
        Objects.requireNonNull(inspection, "inspection");
        this.baselines.put(inspection.subject().format(), inspection);
    }

    /** The baseline captured for a subject, or null. */
    public synchronized Inspection baseline(SubjectRef subject) {
        return this.baselines.get(subject.format());
    }

    public synchronized void clear(Inspection inspection) {
        this.baselines.remove(inspection.subject().format());
    }

    public synchronized List<Inspection> baselines() {
        List<Inspection> result = new ArrayList<>(this.baselines.values());
        Collections.reverse(result);
        return List.copyOf(result);
    }
}
