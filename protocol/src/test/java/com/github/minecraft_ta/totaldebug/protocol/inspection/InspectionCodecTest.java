package com.github.minecraft_ta.totaldebug.protocol.inspection;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class InspectionCodecTest {
    private BlockTarget target() {
        return new BlockTarget(
                UUID.randomUUID().toString(),
                "minecraft:overworld",
                1,
                64,
                2,
                BlockTarget.Face.NORTH);
    }

    @Test
    void roundTripsCaptureWithAbsentAndEmptyCapabilities() {
        var capture =
                new BlockInspection(
                        target(),
                        "Chest",
                        "minecraft:chest",
                        "Minecraft",
                        true,
                        10,
                        42,
                        Map.of("facing", "north"),
                        List.of(
                                new BlockInspection.CodeLink(
                                        "Block", "net.minecraft.world.level.block.ChestBlock")),
                        0,
                        List.of(),
                        List.of(),
                        null,
                        List.of());
        var result = new InspectionResult(UUID.randomUUID().toString(), capture, "");
        assertEquals(
                result,
                InspectionCodec.decode(InspectionCodec.encode(result), InspectionResult.class));
        assertNull(result.capture().energy());
        assertEquals(0, result.capture().totalSlots());
    }

    @Test
    void rejectsInvalidAndOversizedDataRatherThanSilentlyDroppingFields() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new BlockTarget(
                                "not a session",
                                "minecraft:overworld",
                                0,
                                0,
                                0,
                                BlockTarget.Face.NORTH));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new BlockInspection(
                                target(),
                                "Chest",
                                "minecraft:chest",
                                "Minecraft",
                                true,
                                0,
                                0,
                                Map.of(),
                                List.of(),
                                65,
                                Collections.nCopies(
                                        65,
                                        new BlockInspection.Slot(
                                                0, "minecraft:air", "Empty", 0, 64)),
                                List.of(),
                                null,
                                List.of()));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        InspectionCodec.decode(
                                " ".repeat(InspectionCodec.MAX_BYTES + 1),
                                InspectionRequest.class));
        assertThrows(
                RuntimeException.class,
                () -> InspectionCodec.decode("{\"id\":\"invalid\"}", InspectionRequest.class));
    }

    @Test
    void faceSelectionKeepsWorldIdentity() {
        var original = target();
        var changed = original.withFace(BlockTarget.Face.UP);
        assertEquals(original.sessionId(), changed.sessionId());
        assertEquals(original.dimension(), changed.dimension());
        assertEquals(original.x(), changed.x());
    }
}
