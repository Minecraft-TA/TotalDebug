package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.InteractionResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DebugBehaviorSavedDataTest {
    private static String consume;
    private static String fail;
    private static String block;

    @BeforeAll
    static void compileFixtures() throws Exception {
        consume = itemBundle("CONSUME");
        fail = itemBundle("FAIL");
        block = CompiledClassBundle.encode(InstalledBehaviorTest.compile("DebugBlockBehavior", """
                public void tick(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
                        net.minecraft.world.level.block.state.BlockState block, DebugBlockEntity entity,
                        net.minecraft.nbt.CompoundTag state) {}
                """));
    }

    @Test
    void replacementReachesAllLinksWithoutResettingTheirStateOrLoadingPerCallback() throws Exception {
        AtomicInteger loads = new AtomicInteger();
        var data = data("runtime", loads);
        UUID id = UUID.randomUUID();
        var first = new DebugObjectLink(id);
        var second = new DebugObjectLink(id);
        data.apply(definition(id, consume, "runtime"));
        assertEquals(InteractionResult.CONSUME, data.behavior(first.definitionId()).item().useOn(null, first.state()));
        data.behavior(first.definitionId()).item().useOn(null, first.state());
        data.behavior(second.definitionId()).item().useOn(null, second.state());
        assertEquals(2, first.state().getInt("uses"));
        assertEquals(1, second.state().getInt("uses"));
        data.apply(definition(id, fail, "runtime"));
        assertSame(data.behavior(first.definitionId()), data.behavior(second.definitionId()));
        assertEquals(InteractionResult.FAIL, data.behavior(first.definitionId()).item().useOn(null, first.state()));
        assertEquals(InteractionResult.FAIL, data.behavior(second.definitionId()).item().useOn(null, second.state()));
        assertEquals(3, first.state().getInt("uses"));
        assertEquals(2, second.state().getInt("uses"));
        assertEquals(2, loads.get());
    }

    @Test
    void failedLoadRuntimeOrKindReplacementRetainsLastWorkingSourceAndBehavior() throws Exception {
        var data = data("runtime", new AtomicInteger());
        UUID id = UUID.randomUUID();
        var original = definition(id, consume, "runtime");
        data.apply(original);
        var running = data.behavior(id);
        assertThrows(Exception.class, () -> data.apply(definition(id, "broken", "runtime")));
        assertThrows(IllegalArgumentException.class, () -> data.apply(definition(id, fail, "changed")));
        assertThrows(IllegalArgumentException.class, () -> data.apply(definition(id, block, "runtime")));
        assertSame(running, data.behavior(id));
        assertEquals(original, data.definition(id));
    }

    @Test
    void nbtRoundTripKeepsLargeSourceBundleIdentityAndLoadsOncePerWorld() throws Exception {
        UUID id = UUID.randomUUID();
        var original = new DebugBehaviorDefinition(id, "Large source", DebugBehaviorDefinition.Kind.ITEM,
                "//saved source\n".repeat(10000), "BehaviorFixture", consume, "runtime");
        var firstWorld = data("runtime", new AtomicInteger());
        firstWorld.apply(original);
        CompoundTag tag = roundTrip(firstWorld.save(new CompoundTag(), null));
        AtomicInteger loads = new AtomicInteger();
        var restartedWorld = data("runtime", loads);
        restartedWorld.restore(tag);
        assertEquals(original, restartedWorld.definition(id));
        assertNotSame(firstWorld.behavior(id), restartedWorld.behavior(id));
        for (int i = 0; i < 5; i++) assertNotNull(restartedWorld.behavior(id));
        assertEquals(1, loads.get());
    }

    @Test
    void incompatibleWorldReloadRetainsSourceWithoutLoadingUntilExplicitApply() throws Exception {
        UUID id = UUID.randomUUID();
        var firstWorld = data("runtime", new AtomicInteger());
        var definition = definition(id, consume, "runtime");
        firstWorld.apply(definition);
        AtomicInteger loads = new AtomicInteger();
        var changedWorld = data("changed", loads);
        changedWorld.restore(roundTrip(firstWorld.save(new CompoundTag(), null)));
        assertNull(changedWorld.behavior(id));
        assertEquals(0, loads.get());
        assertEquals(definition, changedWorld.definition(id));
        assertTrue(changedWorld.failure(id).contains("Recompile required"));
        changedWorld.apply(definition(id, fail, "changed"));
        assertNotNull(changedWorld.behavior(id));
        assertEquals(1, loads.get());
    }

    @Test
    void callbackFailureDisablesAllLinksPersistsAndApplyRecovers() throws Exception {
        UUID id = UUID.randomUUID();
        var data = data("runtime", new AtomicInteger());
        data.apply(definition(id, consume, "runtime"));
        data.disable(id, new IllegalStateException("broken hook"));
        assertNull(data.behavior(id));
        assertTrue(data.failure(id).contains("broken hook"));
        AtomicInteger loads = new AtomicInteger();
        var restarted = data("runtime", loads);
        restarted.restore(roundTrip(data.save(new CompoundTag(), null)));
        assertNull(restarted.behavior(id));
        assertEquals(0, loads.get());
        restarted.apply(definition(id, fail, "runtime"));
        assertNotNull(restarted.behavior(id));
    }

    @Test
    void serverConfigurationCanSuspendInstalledCallbacks() throws Exception {
        var enabled = new AtomicBoolean(true);
        var data = new DebugBehaviorSavedData("runtime", InstalledBehavior::load, enabled::get);
        UUID id = UUID.randomUUID();
        data.apply(definition(id, consume, "runtime"));
        enabled.set(false);
        assertNull(data.behavior(id));
        assertTrue(data.failure(id).contains("disabled by the server configuration"));
        enabled.set(true);
        assertNotNull(data.behavior(id));
    }

    @Test
    void disabledServerDoesNotExecuteSavedClassConstructors() throws Exception {
        var first = data("runtime", new AtomicInteger());
        UUID id = UUID.randomUUID();
        first.apply(definition(id, consume, "runtime"));
        var loads = new AtomicInteger();
        var disabled = new DebugBehaviorSavedData("runtime", (entry, bundle) -> {
            loads.incrementAndGet();
            return InstalledBehavior.load(entry, bundle);
        }, () -> false);
        disabled.restore(first.save(new CompoundTag(), null));
        assertEquals(0, loads.get());
        assertNull(disabled.behavior(id));
        assertNotNull(disabled.definition(id));
        var enabledAfterRestart = data("runtime", new AtomicInteger());
        enabledAfterRestart.restore(disabled.save(new CompoundTag(), null));
        assertNotNull(enabledAfterRestart.behavior(id));
    }

    @Test
    void preparedApplyCannotCrossWorldSessionsEvenWithTheSameRuntime() throws Exception {
        var original = data("runtime", new AtomicInteger());
        var differentWorld = data("runtime", new AtomicInteger());
        var restartedWorld = data("runtime", new AtomicInteger());
        restartedWorld.restore(original.save(new CompoundTag(), null));
        assertDoesNotThrow(() -> original.requireWorldSession(original.worldSessionId()));
        assertThrows(IllegalArgumentException.class, () -> differentWorld.requireWorldSession(original.worldSessionId()));
        assertThrows(IllegalArgumentException.class, () -> restartedWorld.requireWorldSession(original.worldSessionId()));
        assertThrows(IllegalArgumentException.class, () -> original.requireWorldSession(null));
    }

    @Test
    void unsupportedWorldDataIsRetainedAndRejectsApply() {
        var root = new CompoundTag();
        root.putInt("format", 100);
        root.putString("futureData", "preserve");
        var data = data("runtime", new AtomicInteger());
        data.restore(root);
        assertEquals(root, data.save(new CompoundTag(), null));
        assertThrows(IllegalStateException.class, () -> data.apply(definition(UUID.randomUUID(), consume, "runtime")));
    }

    private static DebugBehaviorSavedData data(String runtime, AtomicInteger loads) {
        return new DebugBehaviorSavedData(runtime, (entry, bundle) -> {
            loads.incrementAndGet();
            return InstalledBehavior.load(entry, bundle);
        });
    }

    private static DebugBehaviorDefinition definition(UUID id, String bundle, String runtime) {
        return new DebugBehaviorDefinition(id, "BehaviorFixture", DebugBehaviorDefinition.Kind.ITEM,
                "//source retained for recompile", "BehaviorFixture", bundle, runtime);
    }

    private static String itemBundle(String result) throws Exception {
        return CompiledClassBundle.encode(InstalledBehaviorTest.compile("DebugItemBehavior", """
                public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context,
                        net.minecraft.nbt.CompoundTag state) {
                    state.putInt("uses", state.getInt("uses") + 1);
                    return net.minecraft.world.InteractionResult.%s;
                }
                """.formatted(result)));
    }

    private static CompoundTag roundTrip(CompoundTag tag) throws Exception {
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, new DataOutputStream(bytes));
        return NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())), NbtAccounter.unlimitedHeap());
    }
}
