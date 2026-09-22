package com.github.minecraft_ta.totaldebug.inspection.rules;

import com.github.minecraft_ta.totaldebug.inspection.rules.FurnaceRules.OutputAcceptance;
import com.github.minecraft_ta.totaldebug.inspection.rules.ProbeRules.InsertOutcome;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulesTest {
    static final StackState INGOTS_64 = new StackState("minecraft:iron_ingot", "Iron Ingot", 64, 64, "");
    static final StackState INGOT = new StackState("minecraft:iron_ingot", "Iron Ingot", 1, 64, "");
    static final StackState NAMED_INGOTS = new StackState("minecraft:iron_ingot", "Special", 10, 64, "sha1:abc");
    static final StackState GOLD = new StackState("minecraft:gold_ingot", "Gold Ingot", 3, 64, "");

    @Test
    void furnaceOutputFollowsTheVanillaMergeRule() {
        assertEquals(OutputAcceptance.NO_RESULT, FurnaceRules.outputAcceptance(INGOTS_64, StackState.EMPTY, 64));
        assertEquals(OutputAcceptance.EMPTY, FurnaceRules.outputAcceptance(StackState.EMPTY, INGOT, 64));
        assertEquals(OutputAcceptance.DIFFERENT_ITEM, FurnaceRules.outputAcceptance(GOLD, INGOT, 64));
        assertEquals(OutputAcceptance.DIFFERENT_COMPONENTS, FurnaceRules.outputAcceptance(NAMED_INGOTS, INGOT, 64));
        assertEquals(OutputAcceptance.STACK_LIMIT, FurnaceRules.outputAcceptance(INGOTS_64, INGOT, 64));
        assertEquals(OutputAcceptance.MERGE, FurnaceRules.outputAcceptance(
                new StackState("minecraft:iron_ingot", "Iron Ingot", 63, 64, ""), INGOT, 64));
        assertTrue(OutputAcceptance.MERGE.accepts());
        assertFalse(OutputAcceptance.STACK_LIMIT.accepts());
    }

    @Test
    void furnaceMergeHonorsTheResultStackSizeLikeNeoForge() {
        StackState output = new StackState("example:dust", "Dust", 16, 16, "");
        StackState result = new StackState("example:dust", "Dust", 1, 64, "");

        assertEquals(OutputAcceptance.MERGE, FurnaceRules.outputAcceptance(output, result, 64));
        assertEquals(64, FurnaceRules.effectiveLimit(output, result, 64));
    }

    @Test
    void insertOutcomesExplainTheTargetSlot() {
        assertEquals(InsertOutcome.ACCEPTED, ProbeRules.classifySlot(true, INGOTS_64, INGOT, 64));
        assertEquals(InsertOutcome.REJECTED_BY_RULE, ProbeRules.classifySlot(false, StackState.EMPTY, INGOT, 64));
        assertEquals(InsertOutcome.DIFFERENT_ITEM, ProbeRules.classifySlot(false, GOLD, INGOT, 64));
        assertEquals(InsertOutcome.DIFFERENT_COMPONENTS, ProbeRules.classifySlot(false, NAMED_INGOTS, INGOT, 64));
        assertEquals(InsertOutcome.FULL, ProbeRules.classifySlot(false, INGOTS_64, INGOT, 64));
        assertEquals(InsertOutcome.REJECTED_BY_RULE,
                ProbeRules.classifySlot(false, new StackState("minecraft:iron_ingot", "Iron Ingot", 3, 64, ""), INGOT, 64));
    }

    @Test
    void summariesReportTheDominantReason() {
        ProbeRules.Summary full = ProbeRules.summarize(List.of(InsertOutcome.FULL, InsertOutcome.FULL,
                InsertOutcome.FULL, InsertOutcome.FULL, InsertOutcome.FULL));
        ProbeRules.Summary mixed = ProbeRules.summarize(List.of(InsertOutcome.FULL, InsertOutcome.DIFFERENT_ITEM,
                InsertOutcome.FULL));
        ProbeRules.Summary accepted = ProbeRules.summarize(List.of(InsertOutcome.FULL, InsertOutcome.ACCEPTED));

        assertEquals(InsertOutcome.FULL, full.outcome());
        assertEquals("all 5 slots: slot full", full.describe());
        assertEquals(InsertOutcome.FULL, mixed.outcome());
        assertEquals("2 of 3: slot full; 1 of 3: slot holds a different item", mixed.describe());
        assertTrue(accepted.accepted());
        assertEquals(InsertOutcome.NO_SLOTS, ProbeRules.summarize(List.of()).outcome());
        assertEquals("refused by the slot's rule",
                ProbeRules.summarize(List.of(InsertOutcome.REJECTED_BY_RULE)).describe());
    }

    @Test
    void componentDiffDistinguishesAddedChangedAndRemoved() {
        Map<String, String> defaults = Map.of("minecraft:max_stack_size", "64", "minecraft:lore", "[]");
        Map<String, Optional<String>> patch = new LinkedHashMap<>();
        patch.put("minecraft:custom_name", Optional.of("'\"Special\"'"));
        patch.put("minecraft:max_stack_size", Optional.of("16"));
        patch.put("minecraft:lore", Optional.empty());

        List<ComponentDiff.Row> rows = ComponentDiff.diff(defaults, patch);

        assertEquals(List.of(
                new ComponentDiff.Row("minecraft:custom_name", ComponentDiff.Change.ADDED, "'\"Special\"'", ""),
                new ComponentDiff.Row("minecraft:lore", ComponentDiff.Change.REMOVED, "", "[]"),
                new ComponentDiff.Row("minecraft:max_stack_size", ComponentDiff.Change.CHANGED, "16", "64")
        ), rows);
    }

    @Test
    void differingTypesCoversBothSides() {
        Map<String, Optional<String>> left = Map.of("minecraft:custom_name", Optional.of("a"), "minecraft:damage",
                Optional.of("1"));
        Map<String, Optional<String>> right = Map.of("minecraft:damage", Optional.of("1"), "minecraft:lore",
                Optional.of("[]"));

        assertEquals(List.of("minecraft:custom_name", "minecraft:lore"), ComponentDiff.differingTypes(left, right));
        assertEquals(List.of(), ComponentDiff.differingTypes(Map.of(), Map.of()));
    }
}
