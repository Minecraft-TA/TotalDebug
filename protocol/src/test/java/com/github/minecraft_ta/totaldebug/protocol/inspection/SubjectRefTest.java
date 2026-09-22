package com.github.minecraft_ta.totaldebug.protocol.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef.BlockLocation;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef.BlockSide;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SubjectRefTest {
    private static final BlockLocation FURNACE = new BlockLocation("minecraft:overworld", 12, 64, -3);

    @Test
    void everySubjectKindRoundTripsThroughItsCanonicalText() {
        List<SubjectRef> subjects = List.of(
                new SubjectRef.Block(FURNACE),
                new SubjectRef.Face(FURNACE, BlockSide.WEST),
                new SubjectRef.Entity(UUID.fromString("3f1c2a4e-0000-4000-8000-00000000abcd")),
                new SubjectRef.HandStack(SubjectRef.Hand.OFF),
                new SubjectRef.PlayerSlotStack(5),
                new SubjectRef.MenuSlotStack(7, 2),
                new SubjectRef.BlockSlotStack(FURNACE, 2),
                SubjectRef.DetachedStack.of("minecraft:diamond_sword", 1, "{\"minecraft:damage\":3}"),
                SubjectRef.DetachedStack.of("minecraft:stone", 64, ""),
                new SubjectRef.ItemType("minecraft:iron_ingot"),
                new SubjectRef.Recipe("minecraft:iron_ingot_from_smelting_raw_iron"),
                new SubjectRef.Tag("minecraft:item", "minecraft:logs")
        );

        for (SubjectRef subject : subjects) {
            assertEquals(subject, SubjectRef.parse(subject.format()), subject.format());
        }
    }

    @Test
    void canonicalTextUsesReadableTokens() {
        assertEquals("block minecraft:overworld 12 64 -3", new SubjectRef.Block(FURNACE).format());
        assertEquals("face minecraft:overworld 12 64 -3 west", new SubjectRef.Face(FURNACE, BlockSide.WEST).format());
        assertEquals("stack block minecraft:overworld 12 64 -3 2", new SubjectRef.BlockSlotStack(FURNACE, 2).format());
        assertEquals("stack detached minecraft:stone 64 -",
                SubjectRef.DetachedStack.of("minecraft:stone", 64, "{}").format());
    }

    @Test
    void detachedStacksPreserveTheirComponentText() {
        String snbt = "{\"minecraft:custom_name\":'\"Spécial\"'}";
        SubjectRef.DetachedStack stack = SubjectRef.DetachedStack.of("minecraft:iron_ingot", 3, snbt);

        SubjectRef parsed = SubjectRef.parse(stack.format());

        assertEquals(snbt, assertInstanceOf(SubjectRef.DetachedStack.class, parsed).componentsSnbt());
    }

    @Test
    void rejectsMalformedOrNonCanonicalText() {
        List<String> invalid = List.of(
                "",
                "block",
                "block minecraft:overworld 1 2",
                "block minecraft:overworld 1 2 3 4",
                "block Minecraft:overworld 1 2 3",
                "block overworld 1 2 3",
                "block minecraft:overworld 01 2 3",
                "block minecraft:overworld -0 2 3",
                "block minecraft:overworld 1 2 99999999999",
                "block minecraft:overworld 1 2 30000001",
                "block  minecraft:overworld 1 2 3",
                "block minecraft:overworld 1 2 3 ",
                "face minecraft:overworld 1 2 3 West",
                "face minecraft:overworld 1 2 3 sideways",
                "entity 1-1-1-1-1",
                "entity 3F1C2A4E-0000-4000-8000-00000000ABCD",
                "stack",
                "stack hand left",
                "stack player -1",
                "stack player 65536",
                "stack menu -1 0",
                "stack detached minecraft:stone 0 -",
                "stack detached minecraft:stone 1 not+base64",
                "stack detached minecraft:stone 1 " + "A".repeat(SubjectRef.MAX_ENCODED_COMPONENTS + 1),
                "item minecraft:",
                "recipe :x",
                "tag minecraft:item",
                "thing minecraft:stone"
        );

        for (String text : invalid) {
            assertThrows(IllegalArgumentException.class, () -> SubjectRef.parse(text), text);
        }
    }

    @Test
    void rejectsOverlongText() {
        assertThrows(IllegalArgumentException.class,
                () -> SubjectRef.parse("item minecraft:" + "a".repeat(SubjectRef.MAX_TEXT_LENGTH)));
    }

    @Test
    void facesKnowTheirBlock() {
        assertEquals(new SubjectRef.Block(FURNACE), new SubjectRef.Face(FURNACE, BlockSide.UP).block());
        assertEquals(new SubjectRef.Face(FURNACE, BlockSide.DOWN), new SubjectRef.Block(FURNACE).face(BlockSide.DOWN));
    }
}
