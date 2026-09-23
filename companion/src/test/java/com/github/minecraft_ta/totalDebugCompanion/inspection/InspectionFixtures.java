package com.github.minecraft_ta.totalDebugCompanion.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Aspect;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Capture;
import com.github.minecraft_ta.totaldebug.protocol.inspection.CodeRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Diagnosis;
import com.github.minecraft_ta.totaldebug.protocol.inspection.EvidenceKind;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import com.github.minecraft_ta.totaldebug.protocol.inspection.FactRole;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Identity;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Inspection;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Presentation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Statement;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Tone;
import java.util.List;

/** Inspections shaped like the mod's output for the manual furnace and hopper scenario. */
public final class InspectionFixtures {
    public static final SubjectRef.BlockLocation FURNACE_AT = location(0, 64, 0);
    public static final SubjectRef.BlockLocation HOPPER_AT = location(0, 63, 0);
    public static final SubjectRef.BlockLocation TARGET_AT = location(1, 63, 0);
    public static final SubjectRef.BlockLocation WORKING_HOPPER_AT = location(4, 63, 0);
    public static final SubjectRef FURNACE = new SubjectRef.Block(FURNACE_AT);
    public static final SubjectRef HOPPER = new SubjectRef.Block(HOPPER_AT);
    public static final SubjectRef WORKING_HOPPER = new SubjectRef.Block(WORKING_HOPPER_AT);
    private static final String FURNACE_CLASS = "net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity";

    private InspectionFixtures() {
    }

    public static SubjectRef.BlockLocation location(int x, int y, int z) {
        return new SubjectRef.BlockLocation("minecraft:overworld", x, y, z);
    }

    public static Capture capture(long tick) {
        return new Capture(Capture.Side.SERVER, Capture.Authority.AUTHORITATIVE, "minecraft:overworld", tick,
                1_758_560_000_000L + tick * 50, 420);
    }

    public static Inspection furnaceBlocked() {
        Link hopper = Link.to("Hopper", HOPPER);
        Aspect furnace = new Aspect("minecraft:furnace", "Furnace", Presentation.FACTS, "minecraft:furnace", List.of(
                Fact.of("recipe_type", "Recipe type", "minecraft:smelting"),
                Fact.builder("recipe", "Recipe").value("minecraft:iron_ingot_from_smelting_raw_iron")
                        .link(Link.to("Recipe", new SubjectRef.Recipe("minecraft:iron_ingot_from_smelting_raw_iron")))
                        .build(),
                Fact.of("result", "Result", "Iron Ingot ×1"),
                Fact.builder("output", "Output").value("Full: the stack limit is 64").canonical("STACK_LIMIT")
                        .evidence(EvidenceKind.DERIVED_RESULT).tone(Tone.NEGATIVE).build(),
                Fact.builder("burn", "Fuel burning").value("Not lit").role(FactRole.VOLATILE).tone(Tone.MUTED).build(),
                Fact.of("fuel_value", "Fuel value", "Coal burns 1600 ticks"),
                Fact.builder("progress", "Progress").value("0 / 200 ticks").role(FactRole.VOLATILE).build()
        ), 7, List.of(), "");
        Aspect inventory = new Aspect("total_debug:inventory", "Inventory", Presentation.SLOTS, "total_debug:inventory",
                List.of(
                        slot(FURNACE_AT, 0, "#0 Input", "Raw Iron ×16", "minecraft:raw_iron×16", ""),
                        slot(FURNACE_AT, 1, "#1 Fuel", "Coal ×8", "minecraft:coal×8", ""),
                        slot(FURNACE_AT, 2, "#2 Output", "Iron Ingot ×64", "minecraft:iron_ingot×64", "full")
                ), 3, List.of(), "");
        Aspect connections = new Aspect("total_debug:connections", "Connections", Presentation.CONNECTIONS,
                "total_debug:connections", List.of(
                Fact.builder("down.pull", "Below: Hopper")
                        .value("Pulls through the down face: all 5 slots: slot full").canonical("pull:false")
                        .evidence(EvidenceKind.DERIVED_RESULT).tone(Tone.NEGATIVE).link(hopper).build()
        ), 1, List.of(), "");
        Aspect automation = new Aspect("total_debug:automation", "Automation", Presentation.FACES,
                "total_debug:automation", List.of(
                face("down", "Down", "Items: 2 slots: #2 Output, #1 Fuel", "Iron Ingot from #2 Output"),
                face("up", "Up", "Items: 1 slot: #0 Input", "Raw Iron from #0 Input"),
                face("west", "West", "Items: 1 slot: #1 Fuel", "Nothing to extract")
        ), 3, List.of(), "");
        Aspect block = blockAspect("minecraft:furnace", FURNACE_AT, "facing=south, lit=false");
        Diagnosis diagnosis = new Diagnosis(Diagnosis.State.BLOCKED, "Waiting for output space", List.of(
                Statement.of("output", "The output holds 64 of 64 Iron Ingot.", EvidenceKind.CURRENT_FACT,
                        "total_debug:inventory/slot.2"),
                Statement.of("merge", "The result Iron Ingot ×1 cannot merge: the stack limit is 64.",
                        EvidenceKind.DERIVED_RESULT, "total_debug:inventory/slot.2", "minecraft:furnace/output")
                        .withRule("Vanilla furnace output merge", CodeRef.ofMethod(FURNACE_CLASS,
                                "canBurn(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/item/crafting/RecipeHolder;"
                                        + "Lnet/minecraft/core/NonNullList;ILnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;)Z")),
                Statement.of("progress", "Progress stays at 0 while the output is blocked.", EvidenceKind.CURRENT_FACT,
                        "minecraft:furnace/progress"),
                Statement.of("extractor.0", "The hopper below cannot accept Iron Ingot: all 5 slots: slot full.",
                        EvidenceKind.DERIVED_RESULT, "total_debug:connections/down.pull").withLinks(List.of(hopper))
        ));
        return new Inspection(FURNACE, new Identity("Furnace", "minecraft:furnace", "overworld 0 64 0", List.of(
                Link.code("Block entity", CodeRef.ofClass("net.minecraft.world.level.block.entity.FurnaceBlockEntity")),
                Link.code("Block", CodeRef.ofClass("net.minecraft.world.level.block.FurnaceBlock")))),
                capture(1200), diagnosis, List.of(furnace, inventory, connections, automation, block), List.of(), null);
    }

    public static Inspection hopperBlocked(long tick, int cooldown) {
        return hopper(HOPPER, HOPPER_AT, "east", "Into Furnace at 1 63 0 (west face): Iron Ingot refused by the slot's rule",
                "push:false", Tone.NEGATIVE, "Iron Ingot ×64", tick, cooldown,
                new Diagnosis(Diagnosis.State.BLOCKED, "Blocked: target rejects Iron Ingot", List.of(
                        Statement.of("target", "Pushes into Furnace at 1 63 0 (west face).", EvidenceKind.CURRENT_FACT,
                                "minecraft:hopper/push"),
                        Statement.of("push", "Inserting Iron Ingot was rejected: refused by the slot's rule.",
                                EvidenceKind.DERIVED_RESULT, "minecraft:hopper/push")
                                .withLinks(List.of(Link.to("Furnace west face",
                                        new SubjectRef.Face(TARGET_AT, SubjectRef.BlockSide.WEST))))
                                .withRule("Simulated with the item capability; nothing was moved",
                                        CodeRef.ofMethod("net.neoforged.neoforge.items.VanillaInventoryCodeHooks",
                                                "insertHook(Lnet/minecraft/world/level/block/entity/HopperBlockEntity;)Z"))
                )));
    }

    public static Inspection hopperWorking() {
        return hopper(WORKING_HOPPER, WORKING_HOPPER_AT, "down", "Into Chest at 4 62 0 (up face): Iron Ingot accepted",
                "push:true", Tone.POSITIVE, "Iron Ingot ×1", 1200, 3,
                new Diagnosis(Diagnosis.State.WORKING, "Can move items now", List.of(
                        Statement.of("push", "Can push Iron Ingot into Chest at 4 62 0 (up face).",
                                EvidenceKind.DERIVED_RESULT, "minecraft:hopper/push"))));
    }

    private static Inspection hopper(SubjectRef subject, SubjectRef.BlockLocation at, String facing, String push,
                                     String pushCanonical, Tone tone, String firstSlot, long tick, int cooldown,
                                     Diagnosis diagnosis) {
        Aspect hopper = new Aspect("minecraft:hopper", "Hopper", Presentation.FACTS, "minecraft:hopper", List.of(
                Fact.of("enabled", "Enabled", "Yes"),
                Fact.of("facing", "Facing", facing),
                Fact.builder("cooldown", "Cooldown").value(cooldown + " ticks").role(FactRole.VOLATILE).build(),
                Fact.builder("push", "Push").value(push).canonical(pushCanonical).evidence(EvidenceKind.DERIVED_RESULT)
                        .tone(tone).build(),
                Fact.builder("pull", "Pull").value("From Furnace above (down face): all 5 slots: slot full")
                        .canonical("pull:false").evidence(EvidenceKind.DERIVED_RESULT).build()
        ), 5, List.of(), "");
        Aspect inventory = new Aspect("total_debug:inventory", "Inventory", Presentation.SLOTS, "total_debug:inventory",
                List.of(slot(at, 0, "#0", firstSlot, "minecraft:iron_ingot×" + firstSlot.substring(firstSlot.indexOf('×') + 1), ""),
                        slot(at, 1, "#1", "Empty", "empty", "")), 2, List.of(), "");
        return new Inspection(subject, new Identity("Hopper", "minecraft:hopper",
                "overworld " + at.coordinates(), List.of(Link.code("Block entity",
                CodeRef.ofClass("net.minecraft.world.level.block.entity.HopperBlockEntity")))),
                capture(tick), diagnosis, List.of(hopper, inventory, blockAspect("minecraft:hopper", at,
                "enabled=true, facing=" + facing)), List.of(), null);
    }

    public static Inspection stack(SubjectRef subject, String name, int count, String customName) {
        Aspect stack = new Aspect("total_debug:stack", "Stack", Presentation.FACTS, "total_debug:stack", List.of(
                Fact.builder("location", "Location").value("Slot 2 of Furnace at overworld 0 64 0")
                        .role(FactRole.IDENTITY).build(),
                Fact.builder("item", "Item").value("minecraft:iron_ingot")
                        .link(Link.to("Item type", new SubjectRef.ItemType("minecraft:iron_ingot"))).build(),
                Fact.of("count", "Count", count + " / 64"),
                Fact.of("rarity", "Rarity", "common")
        ), 4, List.of(), "");
        Fact component = customName == null
                ? Fact.builder("none", "Components").value("No differences from minecraft:iron_ingot defaults")
                        .tone(Tone.MUTED).build()
                : Fact.builder("minecraft:custom_name", "minecraft:custom_name").value("'\"" + customName + "\"'")
                        .tag("added").build();
        Aspect components = new Aspect("total_debug:components", "Differences from the item's defaults",
                Presentation.COMPONENTS, "total_debug:components", List.of(component), 1, List.of(), "");
        return new Inspection(subject, new Identity(name + " ×" + count, "minecraft:iron_ingot",
                "Slot 2 of Furnace at overworld 0 64 0", List.of()), capture(1200), null,
                List.of(stack, components), List.of(), null);
    }

    private static Fact slot(SubjectRef.BlockLocation at, int slot, String label, String value, String canonical,
                             String tag) {
        return Fact.builder("slot." + slot, label).value(value).canonical(canonical).tag(tag)
                .tone(value.equals("Empty") ? Tone.MUTED : Tone.NEUTRAL)
                .link(Link.to("Open", new SubjectRef.BlockSlotStack(at, slot))).build();
    }

    private static Fact face(String key, String label, String summary, String extract) {
        return Fact.builder(key, label).value(summary)
                .link(Link.to("Face", new SubjectRef.Face(FURNACE_AT, SubjectRef.BlockSide.parse(key))))
                .child(Fact.builder("items", "Items").value(summary.substring("Items: ".length()))
                        .child(Fact.builder("extract", "Extract").value(extract).evidence(EvidenceKind.DERIVED_RESULT)
                                .build())
                        .build())
                .build();
    }

    private static Aspect blockAspect(String id, SubjectRef.BlockLocation at, String state) {
        return new Aspect("total_debug:block", "Block", Presentation.FACTS, "total_debug:block", List.of(
                Fact.of("id", "Block", id),
                Fact.builder("position", "Position").value("overworld " + at.coordinates()).role(FactRole.IDENTITY).build(),
                Fact.of("state", "State", state),
                Fact.of("ticking", "Ticking", "Yes"),
                Fact.builder("redstone", "Redstone input").value("None").canonical("0").tone(Tone.MUTED).build()
        ), 5, List.of(), "");
    }
}
