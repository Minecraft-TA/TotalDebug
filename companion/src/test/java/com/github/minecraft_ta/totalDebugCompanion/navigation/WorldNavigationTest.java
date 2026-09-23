package com.github.minecraft_ta.totalDebugCompanion.navigation;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldNavigationTest {
    private static final SubjectRef FURNACE = new SubjectRef.Block(
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 64, 0));
    private static final SubjectRef HOPPER = new SubjectRef.Block(
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 63, 0));

    @Test
    void worldTargetsDoNotDependOnTheClassIndex() {
        assertFalse(NavigationEntry.requiresRuntime(new NavigationTarget.WorldSubject(FURNACE)));
        assertFalse(NavigationEntry.requiresRuntime(new NavigationTarget.WorldComparison(FURNACE, HOPPER)));
        assertThrows(IllegalArgumentException.class, () -> new NavigationEntry(new NavigationTarget.WorldSubject(FURNACE),
                "runtime", NavigationViewState.EMPTY));
    }

    @Test
    void inspectionsStayInHistoryWithoutARuntime() {
        NavigationHistory history = new NavigationHistory(10);
        NavigationEntry furnace = new NavigationEntry(new NavigationTarget.WorldSubject(FURNACE), null,
                NavigationViewState.EMPTY);
        NavigationEntry hopper = new NavigationEntry(new NavigationTarget.WorldSubject(HOPPER), null,
                NavigationViewState.EMPTY);

        history.recordNewNavigation(furnace);

        assertTrue(history.canNavigate(NavigationHistory.Direction.BACK, null));
        assertEquals(furnace, history.destination(NavigationHistory.Direction.BACK, null));
        history.complete(NavigationHistory.Direction.BACK, furnace, hopper);
        assertEquals(hopper, history.destination(NavigationHistory.Direction.FORWARD, "another runtime"));
    }

    @Test
    void anEmptyFocusIsTheDefault() {
        assertEquals(new NavigationTarget.WorldSubject(FURNACE, ""), new NavigationTarget.WorldSubject(FURNACE));
        assertEquals("", new NavigationTarget.WorldSubject(FURNACE, null).focus());
    }
}
