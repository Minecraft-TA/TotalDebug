package com.github.minecraft_ta.totaldebug.client;

import com.github.minecraft_ta.totaldebug.client.input.InspectionTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InspectOperationTest {
    private static final InspectionTarget FURNACE = new InspectionTarget(new SubjectRef.Block(
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 64, 0)), "west");

    @Test
    void inspectsTheResolvedTargetWithoutFocusingCompanion() {
        RecordingActions actions = new RecordingActions();

        new InspectOperation(actions).inspectOrFocus(Optional.of(FURNACE));

        assertEquals(List.of(FURNACE), actions.inspected);
        assertEquals(0, actions.focusCount);
    }

    @Test
    void focusesCompanionWhenThereIsNoTarget() {
        RecordingActions actions = new RecordingActions();

        new InspectOperation(actions).inspectOrFocus(Optional.empty());

        assertEquals(List.of(), actions.inspected);
        assertEquals(1, actions.focusCount);
    }

    private static final class RecordingActions implements InspectOperation.Actions {
        private final List<InspectionTarget> inspected = new ArrayList<>();
        private int focusCount;

        @Override
        public void inspect(InspectionTarget target) {
            this.inspected.add(target);
        }

        @Override
        public void focusCompanion() {
            this.focusCount++;
        }
    }
}
