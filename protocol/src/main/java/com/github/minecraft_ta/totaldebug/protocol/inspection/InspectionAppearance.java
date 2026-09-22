package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.Map;

/** Client-only visual metadata. Resources stay on the local filesystem, outside server traffic. */
public record InspectionAppearance(
        String archive, int layers, Map<String, Item> items, State state, String detail) {
    public enum State {
        PREPARING,
        READY,
        FAILED
    }

    public InspectionAppearance {
        if (state == null || state == State.READY && (archive.isBlank() || layers < 1))
            throw new IllegalArgumentException("Invalid appearance state");
        BlockInspection.text(archive);
        BlockInspection.text(detail);
        items = Map.copyOf(items);
        if (layers < 0 || layers > 1024 || items.size() > 128)
            throw new IllegalArgumentException("Invalid appearance metadata");
        items.keySet().forEach(BlockInspection::text);
    }

    public record Item(String model, Map<Integer, Integer> tints) {
        public Item {
            BlockInspection.text(model);
            tints = Map.copyOf(tints);
            if (tints.size() > 32) throw new IllegalArgumentException("Too many tint channels");
        }
    }
}
