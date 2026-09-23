package com.github.minecraft_ta.totaldebug.inspection.vanilla;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Fact;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SideCollapseTest {
    private static final List<String> SIDES = List.of("down", "up", "north", "south", "west", "east");

    @Test
    void identicalSidesBecomeOneRowAndAnIdenticalInternalSideIsDropped() {
        List<Fact> faces = new ArrayList<>();
        for (String side : SIDES) faces.add(face(side, "5 slots"));
        faces.add(face("internal", "5 slots"));

        List<Fact> collapsed = BlockProviders.collapseIdenticalSides(faces);

        assertEquals(List.of("all"), collapsed.stream().map(Fact::key).toList());
        assertEquals("All sides", collapsed.getFirst().label());
    }

    @Test
    void aDifferingInternalSideStays() {
        List<Fact> faces = new ArrayList<>();
        for (String side : SIDES) faces.add(face(side, "1 slot"));
        faces.add(face("internal", "3 slots"));

        assertEquals(List.of("all", "internal"),
                BlockProviders.collapseIdenticalSides(faces).stream().map(Fact::key).toList());
    }

    @Test
    void differingSidesStaySeparate() {
        List<Fact> faces = new ArrayList<>();
        for (String side : SIDES) faces.add(face(side, side.equals("up") ? "1 slot" : "2 slots"));

        assertEquals(SIDES, BlockProviders.collapseIdenticalSides(faces).stream().map(Fact::key).toList());
    }

    private static Fact face(String key, String slots) {
        return Fact.builder(key, key).value("Items: " + slots)
                .child(Fact.builder("items", "Items").value(slots).build()).build();
    }
}
