package com.github.minecraft_ta.totaldebug.inspection.rules;

import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceRules.OutputAcceptance;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules.InsertOutcome;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Statement;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiagnoserTest {
    private static final StackState RAW_IRON = new StackState("minecraft:raw_iron", "Raw Iron", 16, 64, "");
    private static final StackState COAL = new StackState("minecraft:coal", "Coal", 8, 64, "");
    private static final Link HOPPER = Link.to("Hopper", new SubjectRef.Block(
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 63, 0)));

    @Test
    void fullOutputExplainsTheMergeRuleAndTheBlockedExtractor() {
        FurnaceDiagnoser.Snapshot furnace = furnace(RulesTest.INGOTS_64, OutputAcceptance.STACK_LIMIT, List.of(),
                false, List.of(new FurnaceDiagnoser.Extractor("The hopper below", HOPPER, false,
                        "all 5 slots: slot full", "total_debug:connections/down.pull")));

        Diagnosis diagnosis = FurnaceDiagnoser.diagnose(furnace);

        assertEquals(Diagnosis.State.BLOCKED, diagnosis.state());
        assertEquals("Waiting for output space", diagnosis.headline());
        assertEquals(List.of("output", "merge", "progress", "extractor.0"), keys(diagnosis));
        assertEquals(EvidenceKind.CURRENT_FACT, statement(diagnosis, "output").evidence());
        assertEquals(List.of("total_debug:inventory/slot.2"), statement(diagnosis, "output").facts());
        Statement merge = statement(diagnosis, "merge");
        assertEquals(EvidenceKind.DERIVED_RESULT, merge.evidence());
        assertEquals(VanillaFacts.FURNACE_MERGE_RULE, merge.ruleCode());
        assertEquals("The result Iron Ingot ×1 cannot merge: the stack limit is 64.", merge.text());
        Statement extractor = statement(diagnosis, "extractor.0");
        assertEquals("The hopper below cannot accept Iron Ingot: all 5 slots: slot full.", extractor.text());
        assertEquals(List.of(HOPPER), extractor.links());
    }

    @Test
    void differentComponentsAddAnExplicitlyUncertainOrigin() {
        Diagnosis diagnosis = FurnaceDiagnoser.diagnose(furnace(RulesTest.NAMED_INGOTS,
                OutputAcceptance.DIFFERENT_COMPONENTS, List.of("minecraft:custom_name"), false, List.of()));

        assertEquals("The result cannot merge: the output differs by minecraft:custom_name.",
                statement(diagnosis, "merge").text());
        assertEquals(EvidenceKind.POSSIBLE_EXPLANATION, statement(diagnosis, "origin").evidence());
        assertEquals(EvidenceKind.DERIVED_RESULT, statement(diagnosis, "extractors").evidence());
    }

    @Test
    void emptyInputIsIdleAndNotAWarning() {
        FurnaceDiagnoser.Snapshot furnace = new FurnaceDiagnoser.Snapshot(true, StackState.EMPTY, COAL,
                StackState.EMPTY, false, "smelting", StackState.EMPTY, OutputAcceptance.NO_RESULT, 64, List.of(),
                false, 0, 1600, 0, 200, List.of());

        Diagnosis diagnosis = FurnaceDiagnoser.diagnose(furnace);

        assertEquals(Diagnosis.State.IDLE, diagnosis.state());
        assertEquals("Idle: no input", diagnosis.headline());
    }

    @Test
    void notTickingTakesPrecedence() {
        FurnaceDiagnoser.Snapshot furnace = new FurnaceDiagnoser.Snapshot(false, RAW_IRON, COAL, StackState.EMPTY,
                true, "smelting", RulesTest.INGOT, OutputAcceptance.EMPTY, 64, List.of(), true, 100, 1600, 5, 200,
                List.of());

        assertEquals("Not ticking", FurnaceDiagnoser.diagnose(furnace).headline());
    }

    @Test
    void reportsMissingRecipeFuelAndProgress() {
        FurnaceDiagnoser.Snapshot noRecipe = new FurnaceDiagnoser.Snapshot(true, RAW_IRON, COAL, StackState.EMPTY,
                false, "smelting", StackState.EMPTY, OutputAcceptance.NO_RESULT, 64, List.of(), false, 0, 1600, 0, 200,
                List.of());
        FurnaceDiagnoser.Snapshot noFuel = new FurnaceDiagnoser.Snapshot(true, RAW_IRON, StackState.EMPTY,
                StackState.EMPTY, true, "smelting", RulesTest.INGOT, OutputAcceptance.EMPTY, 64, List.of(), false, 0,
                0, 0, 200, List.of());
        FurnaceDiagnoser.Snapshot working = new FurnaceDiagnoser.Snapshot(true, RAW_IRON, COAL, StackState.EMPTY,
                true, "smelting", RulesTest.INGOT, OutputAcceptance.EMPTY, 64, List.of(), true, 1200, 1600, 90, 200,
                List.of());

        assertEquals("No recipe for Raw Iron", FurnaceDiagnoser.diagnose(noRecipe).headline());
        assertEquals(Diagnosis.State.WAITING, FurnaceDiagnoser.diagnose(noFuel).state());
        assertEquals("Waiting for fuel", FurnaceDiagnoser.diagnose(noFuel).headline());
        assertEquals("Processing: 45%", FurnaceDiagnoser.diagnose(working).headline());
        assertEquals(Diagnosis.State.WORKING, FurnaceDiagnoser.diagnose(working).state());
    }

    @Test
    void hopperDisabledByRedstoneNamesThePoweringSide() {
        Diagnosis diagnosis = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, false, "west (signal 15)",
                false, false, 0, HopperDiagnoser.Transfer.none(0), HopperDiagnoser.Transfer.none(0)));

        assertEquals("Disabled by redstone", diagnosis.headline());
        assertEquals("Powered from west (signal 15).", statement(diagnosis, "powered").text());
    }

    @Test
    void hopperRejectedByTargetRuleIsBlockedButFullTargetIsWaiting() {
        HopperDiagnoser.Transfer rejected = new HopperDiagnoser.Transfer(true, "Furnace at 1 63 0 (west face)", HOPPER,
                true, false, "Iron Ingot", InsertOutcome.REJECTED_BY_RULE, "refused by the slot's rule", 0);
        HopperDiagnoser.Transfer full = new HopperDiagnoser.Transfer(true, "Chest at 4 62 0 (up face)", HOPPER,
                true, false, "Iron Ingot", InsertOutcome.FULL, "all 27 slots: slot full", 0);
        HopperDiagnoser.Transfer pullBlocked = new HopperDiagnoser.Transfer(true, "Furnace above (down face)", null,
                true, false, "Iron Ingot", InsertOutcome.FULL, "all 5 slots: slot full", 0);

        Diagnosis blocked = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, true, "", false, true, 0,
                rejected, pullBlocked));
        Diagnosis waiting = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, true, "", false, false, 0,
                full, HopperDiagnoser.Transfer.none(0)));

        assertEquals(Diagnosis.State.BLOCKED, blocked.state());
        assertEquals("Blocked: target rejects Iron Ingot", blocked.headline());
        assertEquals("Inserting Iron Ingot was rejected: refused by the slot's rule.", statement(blocked, "push").text());
        assertEquals(VanillaFacts.HOPPER_PUSH_RULE, statement(blocked, "push").ruleCode());
        assertTrue(statement(blocked, "pull").text().startsWith("Nothing can be pulled from Furnace above"));
        assertEquals(Diagnosis.State.WAITING, waiting.state());
        assertEquals("Waiting: target full", waiting.headline());
    }

    @Test
    void hopperThatCanMoveIsWorkingAndSaysNothingWasObserved() {
        HopperDiagnoser.Transfer push = new HopperDiagnoser.Transfer(true, "Chest at 4 62 0 (up face)", HOPPER,
                true, true, "Iron Ingot", InsertOutcome.ACCEPTED, "accepted", 0);

        Diagnosis diagnosis = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, true, "", false, false, 3,
                push, HopperDiagnoser.Transfer.none(0)));

        assertEquals(Diagnosis.State.WORKING, diagnosis.state());
        assertEquals(VanillaFacts.SIMULATED, statement(diagnosis, "push").rule());
        assertEquals(EvidenceKind.DERIVED_RESULT, statement(diagnosis, "push").evidence());
        assertEquals("The next transfer waits 3 ticks of cooldown.", statement(diagnosis, "cooldown").text());
    }

    @Test
    void uncheckedTransfersAreNotReportedAsRejections() {
        Diagnosis diagnosis = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, true, "", false, false, 0,
                HopperDiagnoser.Transfer.unchecked("Chest", null, "its loot is not generated"),
                HopperDiagnoser.Transfer.none(0)));

        assertEquals(Diagnosis.State.UNKNOWN, diagnosis.state());
        assertEquals("Pushing into Chest was not checked: its loot is not generated.",
                statement(diagnosis, "push").text());
    }

    @Test
    void emptyHopperIsIdle() {
        Diagnosis diagnosis = HopperDiagnoser.diagnose(new HopperDiagnoser.Snapshot(true, true, "", true, false, 0,
                HopperDiagnoser.Transfer.none(0), HopperDiagnoser.Transfer.none(0)));

        assertEquals(Diagnosis.State.IDLE, diagnosis.state());
    }

    private static FurnaceDiagnoser.Snapshot furnace(StackState output, OutputAcceptance acceptance,
                                                     List<String> differing, boolean lit,
                                                     List<FurnaceDiagnoser.Extractor> extractors) {
        return new FurnaceDiagnoser.Snapshot(true, RAW_IRON, COAL, output, true, "smelting", RulesTest.INGOT,
                acceptance, 64, differing, lit, 0, 1600, 0, 200, extractors);
    }

    private static List<String> keys(Diagnosis diagnosis) {
        return diagnosis.statements().stream().map(Statement::key).toList();
    }

    private static Statement statement(Diagnosis diagnosis, String key) {
        return diagnosis.statements().stream().filter(statement -> statement.key().equals(key)).findFirst()
                .orElseThrow(() -> new AssertionError("No statement " + key + " in " + keys(diagnosis)));
    }
}
