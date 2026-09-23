package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectionDiffTest {
    @Test
    void comparingTwoHoppersListsOnlyMeaningfulDifferences() {
        InspectionDiff.Result result = InspectionDiff.compare(InspectionFixtures.hopperBlocked(1200, 0),
                InspectionFixtures.hopperWorking(), InspectionDiff.Options.COMPARE);

        Map<String, InspectionDiff.Entry> changes = result.byPath();
        assertEquals("east", changes.get("minecraft:hopper/facing").left().value());
        assertEquals("down", changes.get("minecraft:hopper/facing").right().value());
        assertTrue(changes.containsKey("minecraft:hopper/push"));
        assertTrue(changes.containsKey("diagnosis/state"));
        assertTrue(changes.containsKey("total_debug:inventory/slot.0"));
        assertFalse(changes.containsKey("total_debug:block/position"), "Locations are not differences");
        assertFalse(changes.containsKey("minecraft:hopper/cooldown"), "Tick-to-tick values are hidden");
        assertFalse(changes.containsKey("minecraft:hopper/pull"), "Equal canonical values are unchanged");
        assertTrue(result.unchanged().stream().anyMatch(entry -> entry.path().equals("minecraft:hopper/pull")));
        assertNull(result.stacking());
    }

    @Test
    void beforeAndAfterIncludesVolatileFacts() {
        InspectionDiff.Result result = InspectionDiff.compare(InspectionFixtures.hopperBlocked(1200, 0),
                InspectionFixtures.hopperBlocked(1300, 7), InspectionDiff.Options.BEFORE_AFTER);

        assertEquals(List.of("minecraft:hopper/cooldown"),
                result.entries().stream().map(InspectionDiff.Entry::path).toList());
        assertEquals(InspectionDiff.Change.CHANGED, result.entries().getFirst().change());
    }

    @Test
    void identicalInspectionsHaveNoDifferences() {
        Inspection furnace = InspectionFixtures.furnaceBlocked();

        assertTrue(InspectionDiff.compare(furnace, furnace, InspectionDiff.Options.BEFORE_AFTER).identical());
    }

    @Test
    void reportsAspectsPresentOnOneSideAndAddedOrRemovedFacts() {
        InspectionDiff.Result result = InspectionDiff.compare(InspectionFixtures.furnaceBlocked(),
                InspectionFixtures.hopperWorking(), InspectionDiff.Options.COMPARE);

        assertTrue(result.onlyLeft().contains("Furnace"));
        assertTrue(result.onlyRight().contains("Hopper"));
        assertTrue(result.entries().stream().anyMatch(entry -> entry.change() == InspectionDiff.Change.REMOVED));
        assertTrue(result.entries().stream().anyMatch(entry -> entry.change() == InspectionDiff.Change.ADDED));
    }

    @Test
    void stacksGetADerivedStackingVerdict() {
        SubjectRef slot = new SubjectRef.BlockSlotStack(InspectionFixtures.FURNACE_AT, 2);
        SubjectRef hand = new SubjectRef.HandStack(SubjectRef.Hand.MAIN);

        String named = InspectionDiff.compare(InspectionFixtures.stack(slot, "Iron Ingot", 10, "Special"),
                InspectionFixtures.stack(hand, "Iron Ingot", 5, null), InspectionDiff.Options.COMPARE).stacking();
        String fits = InspectionDiff.compare(InspectionFixtures.stack(slot, "Iron Ingot", 10, null),
                InspectionFixtures.stack(hand, "Iron Ingot", 5, null), InspectionDiff.Options.COMPARE).stacking();
        String exceeds = InspectionDiff.compare(InspectionFixtures.stack(slot, "Iron Ingot", 60, null),
                InspectionFixtures.stack(hand, "Iron Ingot", 5, null), InspectionDiff.Options.COMPARE).stacking();

        assertEquals("Same item type. Different stored component values: minecraft:custom_name. "
                + "These stacks cannot merge.", named);
        assertEquals("Same item type and components. Together they fit one stack: 15 of 64.", fits);
        assertEquals("Same item type and components. Together they exceed one stack: 65 of 64.", exceeds);
    }
}
