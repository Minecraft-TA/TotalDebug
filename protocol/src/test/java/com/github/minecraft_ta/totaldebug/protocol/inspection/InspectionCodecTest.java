package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionText;
import com.github.minecraft_ta.totaldebug.protocol.execution.ExecutionValue;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectionCodecTest {
    private static final SubjectRef.BlockLocation POSITION =
            new SubjectRef.BlockLocation("minecraft:overworld", 0, 64, 0);
    private static final SubjectRef FURNACE = new SubjectRef.Block(POSITION);

    @Test
    void roundTripsACompleteInspection() {
        InspectionResult result = InspectionResult.ok(furnace(null));

        InspectionCodec.Encoded encoded = InspectionCodec.encode(result);

        assertEquals(result, InspectionCodec.decode(encoded.json()));
        assertTrue(encoded.json().contains("\"subject\":\"block minecraft:overworld 0 64 0\""));
    }

    @Test
    void roundTripsNonSuccessfulResults() {
        InspectionResult denied = InspectionResult.of(InspectionResult.Status.DENIED, "Operator permission required");

        assertEquals(denied, InspectionCodec.decode(InspectionCodec.encode(denied).json()));
    }

    @Test
    void unknownPresentationHintsDecodeAsFacts() {
        String json = InspectionCodec.encode(InspectionResult.ok(furnace(null))).json()
                .replace("\"presentation\":\"SLOTS\"", "\"presentation\":\"HOLOGRAM\"");

        Inspection decoded = InspectionCodec.decode(json).inspection();

        assertEquals(Presentation.FACTS, decoded.aspect("total_debug:inventory").orElseThrow().presentation());
    }

    @Test
    void rejectsInvalidDocuments() {
        String valid = InspectionCodec.encode(InspectionResult.ok(furnace(null))).json();

        assertThrows(JsonParseException.class, () -> InspectionCodec.decode("null"));
        assertThrows(JsonParseException.class, () -> InspectionCodec.decode("{"));
        assertThrows(JsonParseException.class, () -> InspectionCodec.decode(
                valid.replace("block minecraft:overworld 0 64 0", "block minecraft:overworld 0 64")));
        assertThrows(JsonParseException.class, () -> InspectionCodec.decode(valid.replace("\"OK\"", "\"DENIED\"")));
        assertThrows(JsonParseException.class, () -> InspectionCodec.decode(
                valid.replace("\"key\":\"slot.1\"", "\"key\":\"slot.0\"")));
        assertThrows(JsonParseException.class, () -> InspectionCodec.decode(
                valid.replace("\"key\":\"slot.1\"", "\"key\":\"slot/1\"")));
    }

    @Test
    void acceptsFactsNestedExactlyToTheLimit() {
        Fact fact = Fact.of("leaf", "Leaf", "");
        for (int depth = 1; depth < InspectionCodec.MAX_FACT_DEPTH; depth++) {
            fact = Fact.builder("level" + depth, "Level").child(fact).build();
        }
        Aspect aspect = new Aspect("deep", "Deep", Presentation.FACTS, "", List.of(fact), 1, List.of(), "");
        InspectionResult result = InspectionResult.ok(furnace(null).withAspects(List.of(aspect)));

        assertEquals(result, InspectionCodec.decode(InspectionCodec.encode(result).json()));
    }

    @Test
    void rejectsFactsNestedTooDeeply() {
        Fact fact = Fact.of("leaf", "Leaf", "");
        for (int depth = 0; depth < InspectionCodec.MAX_FACT_DEPTH; depth++) {
            fact = Fact.builder("level" + depth, "Level").child(fact).build();
        }
        Aspect aspect = new Aspect("deep", "Deep", Presentation.FACTS, "", List.of(fact), 1, List.of(), "");

        assertThrows(IllegalArgumentException.class,
                () -> InspectionCodec.encode(InspectionResult.ok(furnace(null).withAspects(List.of(aspect)))));
    }

    @Test
    void dropsTheRawGraphFirstWhenOverBudget() {
        Inspection inspection = furnace(bigRaw(4_000));
        int withoutRaw = InspectionCodec.encode(InspectionResult.ok(inspection.withRaw(null))).utf8Bytes();

        InspectionCodec.Encoded encoded = InspectionCodec.encode(InspectionResult.ok(inspection), withoutRaw + 400);
        Inspection decoded = InspectionCodec.decode(encoded.json()).inspection();

        assertNull(decoded.raw());
        assertEquals(inspection.aspects(), decoded.aspects());
        assertEquals(Notice.Severity.INFO, decoded.notices().getLast().severity());
    }

    @Test
    void capsChildrenBeforeFactsAndKeepsTotals() {
        Fact.Builder parent = Fact.builder("parent", "Parent");
        for (int index = 0; index < 200; index++) {
            parent.child(Fact.of("c" + index, "Child " + index, "x".repeat(40)));
        }
        Aspect aspect = new Aspect("wide", "Wide", Presentation.FACTS, "", List.of(parent.build()), 1, List.of(), "");
        Inspection inspection = furnace(null).withAspects(List.of(aspect));

        InspectionCodec.Encoded encoded = InspectionCodec.encode(InspectionResult.ok(inspection), 8_000);
        Fact decoded = InspectionCodec.decode(encoded.json()).inspection().aspect("wide").orElseThrow().facts().getFirst();

        assertTrue(encoded.utf8Bytes() <= 8_000);
        assertTrue(decoded.children().size() < 200);
        assertEquals(200, decoded.totalChildren());
        assertTrue(decoded.truncated());
    }

    @Test
    void capsFactsWhenChildrenAloneDoNotFit() {
        List<Fact> facts = new ArrayList<>();
        for (int index = 0; index < 500; index++) {
            facts.add(Fact.of("f" + index, "Fact " + index, "y".repeat(60)));
        }
        Aspect aspect = new Aspect("long", "Long", Presentation.FACTS, "", facts, 500, List.of(), "");

        InspectionCodec.Encoded encoded = InspectionCodec.encode(
                InspectionResult.ok(furnace(null).withAspects(List.of(aspect))), 20_000);
        Aspect decoded = InspectionCodec.decode(encoded.json()).inspection().aspect("long").orElseThrow();

        assertTrue(decoded.facts().size() < 500);
        assertEquals(500, decoded.totalFacts());
        assertTrue(decoded.truncated());
    }

    @Test
    void failsExplicitlyWhenNothingFits() {
        Inspection inspection = furnace(null);
        Identity longIdentity = new Identity("x".repeat(5_000), "minecraft:furnace", "", List.of());
        Inspection oversized = new Inspection(inspection.subject(), longIdentity, inspection.capture(), null,
                List.of(), List.of(), null);

        InspectionResult result = InspectionCodec.encode(InspectionResult.ok(oversized), 1_024).result();

        assertEquals(InspectionResult.Status.FAILED, result.status());
        assertFalse(result.message().isEmpty());
    }

    @Test
    void trimsRawGraphsWithTheExecutionBudget() {
        ExecutionValue raw = bigRaw(10_000);

        ExecutionValue trimmed = InspectionCodec.trimRaw(raw, 4_096);

        assertNotNull(trimmed);
        assertTrue(trimmed.truncated());
    }

    static Inspection furnace(ExecutionValue raw) {
        Identity identity = new Identity("Furnace", "minecraft:furnace", "overworld 0 64 0", List.of(
                Link.code("Block", CodeRef.ofClass("net.minecraft.world.level.block.FurnaceBlock"))));
        Capture capture = new Capture(Capture.Side.SERVER, Capture.Authority.AUTHORITATIVE, "minecraft:overworld",
                1234L, 1_700_000_000_000L, 180);
        Aspect inventory = new Aspect("total_debug:inventory", "Inventory", Presentation.SLOTS, "total_debug:inventory",
                List.of(
                        Fact.builder("slot.0", "Input").value("Raw Iron ×16").canonical("minecraft:raw_iron×16")
                                .link(Link.to("Open", new SubjectRef.BlockSlotStack(POSITION, 0))).build(),
                        Fact.builder("slot.1", "Fuel").value("Coal ×8").build(),
                        Fact.builder("slot.2", "Output").value("Iron Ingot ×64").tone(Tone.NEGATIVE).build()
                ), 3, List.of(), "");
        Aspect furnace = new Aspect("minecraft:furnace", "Furnace", Presentation.FACTS, "minecraft:furnace",
                List.of(Fact.builder("progress", "Progress").value("0 / 200").role(FactRole.VOLATILE).build()),
                1, List.of(), "");
        Diagnosis diagnosis = new Diagnosis(Diagnosis.State.BLOCKED, "Waiting for output space", List.of(
                Statement.of("output_full", "Output holds 64 of 64 Iron Ingot", EvidenceKind.CURRENT_FACT,
                        FactPaths.of("total_debug:inventory", "slot.2")),
                Statement.of("merge", "The result cannot merge: stack limit 64", EvidenceKind.DERIVED_RESULT)
                        .withRule("Vanilla furnace output merge", CodeRef.ofMethod(
                                "net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity",
                                "canBurn(Lnet/minecraft/core/RegistryAccess;)Z"))
        ));
        return new Inspection(FURNACE, identity, capture, diagnosis, List.of(furnace, inventory),
                List.of(Notice.info("East neighbor's chunk is not loaded.")), raw);
    }

    private static ExecutionValue bigRaw(int children) {
        List<ExecutionValue.Child> values = new ArrayList<>();
        for (int index = 0; index < children; index++) {
            values.add(ExecutionValue.Child.named("field" + index, ExecutionValue.ChildKind.FIELD, scalar("value" + index)));
        }
        return new ExecutionValue(ExecutionText.complete("Example"), ExecutionText.empty(), ExecutionText.empty(),
                ExecutionValue.Kind.OBJECT, 1, children, false, values);
    }

    private static ExecutionValue scalar(String text) {
        return new ExecutionValue(ExecutionText.complete("java.lang.String"), ExecutionText.complete(text),
                ExecutionText.empty(), ExecutionValue.Kind.STRING, 0, 0, false, List.of());
    }
}
