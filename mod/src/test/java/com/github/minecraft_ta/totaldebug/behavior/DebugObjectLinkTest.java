package com.github.minecraft_ta.totaldebug.behavior;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DebugObjectLinkTest {
    @Test
    void roundTripsDefinitionAndNestedObjectStateWithoutSharingTags() {
        var id = UUID.randomUUID();
        var link = new DebugObjectLink(id);
        var nested = new CompoundTag();
        nested.putInt("uses", 7);
        link.state().put("counter", nested);
        var saved = link.save();
        var first = DebugObjectLink.load(saved);
        var second = DebugObjectLink.load(saved);

        assertEquals(id, first.definitionId());
        first.state().getCompound("counter").putInt("uses", 9);
        assertEquals(7, second.state().getCompound("counter").getInt("uses"));
        assertEquals(7, link.state().getCompound("counter").getInt("uses"));
        assertEquals(7, saved.getCompound("state").getCompound("counter").getInt("uses"));
    }

    @Test
    void unboundAndMalformedLinksLoadAsUnbound() {
        assertNull(DebugObjectLink.load(new CompoundTag()).definitionId());
        var malformed = new CompoundTag();
        malformed.putString("definition", "not-a-uuid");
        malformed.putString("state", "not-a-tag");
        var link = DebugObjectLink.load(malformed);
        assertNull(link.definitionId());
        assertTrue(link.state().isEmpty());
        assertNull(DebugObjectLink.load(new DebugObjectLink(null).save()).definitionId());
    }

    @Test
    void independentObjectsCanShareTheSameDefinition() {
        var id = UUID.randomUUID();
        var first = new DebugObjectLink(id);
        var second = new DebugObjectLink(id);
        first.state().putInt("ticks", 12);
        assertEquals(first.definitionId(), second.definitionId());
        assertEquals(0, second.state().getInt("ticks"));
    }
}
