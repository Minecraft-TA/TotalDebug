package com.github.minecraft_ta.totaldebug.protocol.inspection;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Immutable bounded capture. No live game objects cross the wire or reach the encoder worker. */
public record BlockInspection(
        BlockTarget target,
        String name,
        String blockId,
        String modName,
        boolean authoritative,
        long capturedAt,
        long gameTime,
        Map<String, String> properties,
        List<CodeLink> code,
        int totalSlots,
        List<Slot> slots,
        List<Tank> tanks,
        Energy energy,
        List<String> notices) {
    public static final int MAX_SLOTS = 64;
    public static final int MAX_TANKS = 16;

    public BlockInspection {
        Objects.requireNonNull(target);
        text(name);
        text(blockId);
        text(modName);
        properties = Map.copyOf(properties);
        code = List.copyOf(code);
        slots = List.copyOf(slots);
        tanks = List.copyOf(tanks);
        notices = List.copyOf(notices);
        if (properties.size() > 64
                || code.size() > 8
                || slots.size() > MAX_SLOTS
                || tanks.size() > MAX_TANKS
                || notices.size() > 16
                || totalSlots < -1
                || totalSlots < slots.size() && totalSlots != -1)
            throw new IllegalArgumentException("Inspection exceeds capture limits");
        properties.forEach(
                (key, value) -> {
                    text(key);
                    text(value);
                });
        notices.forEach(BlockInspection::text);
    }

    public record CodeLink(String label, String binaryName) {
        public CodeLink {
            text(label);
            text(binaryName);
        }
    }

    public record Slot(int index, String itemId, String name, int count, int limit) {
        public Slot {
            text(itemId);
            text(name);
            if (index < 0 || count < 0 || limit < 0)
                throw new IllegalArgumentException("Invalid slot");
        }
    }

    public record Tank(String fluidId, String name, int amount, int capacity) {
        public Tank {
            text(fluidId);
            text(name);
            if (amount < 0 || capacity < 0) throw new IllegalArgumentException("Invalid tank");
        }
    }

    public record Energy(int stored, int capacity, boolean receives, boolean extracts) {
        public Energy {
            if (stored < 0 || capacity < 0)
                throw new IllegalArgumentException("Invalid energy storage");
        }
    }

    static void text(String value) {
        if (value == null || value.length() > 1024)
            throw new IllegalArgumentException("Invalid inspection text");
    }
}
