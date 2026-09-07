package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;
import com.github.minecraft_ta.totaldebug.evaluation.InMemoryJavaCompiler;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class InstalledBehaviorTest {
    @Test
    void resolvesItemInteractionAndAbsentTick() throws Exception {
        var installed = load("DebugItemBehavior", """
                public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context,
                        net.minecraft.nbt.CompoundTag state) {
                    state.putInt("uses", state.getInt("uses") + 1);
                    return net.minecraft.world.InteractionResult.CONSUME;
                }
                """);
        assertEquals(Kind.ITEM, installed.kind());
        assertFalse(installed.hasItemTick());
        assertFalse(installed.hasBlockTick());
        var first = new CompoundTag();
        var second = new CompoundTag();
        assertEquals(InteractionResult.CONSUME, installed.item().useOn(null, first));
        installed.item().useOn(null, first);
        installed.item().useOn(null, second);
        assertEquals(2, first.getInt("uses"));
        assertEquals(1, second.getInt("uses"));
    }

    @Test
    void tickOnlyItemKeepsDefaultInteraction() throws Exception {
        var installed = load("DebugItemBehavior", """
                public void inventoryTick(net.minecraft.world.item.ItemStack stack, net.minecraft.world.level.Level level,
                        net.minecraft.world.entity.Entity entity, int slot, boolean selected, net.minecraft.nbt.CompoundTag state) {
                    state.putBoolean("selected", selected);
                }
                """);
        assertTrue(installed.hasItemTick());
        assertFalse(installed.hasBlockTick());
        var state = new CompoundTag();
        installed.item().inventoryTick(null, null, null, 2, true, state);
        assertTrue(state.getBoolean("selected"));
        assertEquals(InteractionResult.PASS, installed.item().useOn(null, state));
    }

    @Test
    void blockInteractionsKeepNativeResultTypesAndDefaultRouting() throws Exception {
        var installed = load("DebugBlockBehavior", """
                public net.minecraft.world.InteractionResult useWithoutItem(net.minecraft.world.level.block.state.BlockState block,
                        net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
                        net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit,
                        net.minecraft.nbt.CompoundTag state) {
                    return net.minecraft.world.InteractionResult.FAIL;
                }
                """);
        assertEquals(Kind.BLOCK, installed.kind());
        assertFalse(installed.hasBlockTick());
        assertEquals(InteractionResult.FAIL, installed.block().useWithoutItem(null, null, null, null, null, new CompoundTag()));
        assertEquals(ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION,
                installed.block().useItemOn(null, null, null, null, null, null, null, new CompoundTag()));
    }

    @Test
    void resolvesBlockTick() throws Exception {
        var installed = load("DebugBlockBehavior", """
                public void tick(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos,
                        net.minecraft.world.level.block.state.BlockState block, DebugBlockEntity entity, net.minecraft.nbt.CompoundTag state) {
                    state.putInt("ticks", state.getInt("ticks") + 1);
                }
                """);
        assertTrue(installed.hasBlockTick());
        assertFalse(installed.hasItemTick());
        var state = new CompoundTag();
        installed.block().tick(null, null, null, null, state);
        assertEquals(1, state.getInt("ticks"));
    }

    @Test
    void rejectsNoHooksAndWrongBase() {
        assertThrows(IllegalArgumentException.class, () -> load("DebugItemBehavior", ""));
        assertThrows(IllegalArgumentException.class, () -> load("Object", ""));
    }

    @Test
    void rejectsThrowingConstructorBeforeInstallation() {
        var failure = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> load("DebugItemBehavior", """
                        public BehaviorFixture() { throw new IllegalStateException("broken constructor"); }
                        public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context,
                                net.minecraft.nbt.CompoundTag state) { return net.minecraft.world.InteractionResult.PASS; }
                        """));
        assertEquals("broken constructor", failure.getCause().getMessage());
    }

    @Test
    void rejectsMissingEntryAndInvalidHelperClass() throws Exception {
        var classes = compile("DebugItemBehavior", """
                public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context,
                        net.minecraft.nbt.CompoundTag state) { return net.minecraft.world.InteractionResult.PASS; }
                """);
        assertThrows(IllegalArgumentException.class, () -> InstalledBehavior.load("Missing", CompiledClassBundle.encode(classes)));
        var broken = new java.util.HashMap<>(classes);
        broken.put("BrokenHelper", new byte[]{0, 1, 2});
        assertThrows(ClassFormatError.class, () -> InstalledBehavior.load("BehaviorFixture", CompiledClassBundle.encode(broken)));

        var shadowed = new java.util.HashMap<>(classes);
        try (var input = DebugItemBehavior.class.getResourceAsStream("DebugItemBehavior.class")) {
            assertNotNull(input);
            shadowed.put(DebugItemBehavior.class.getName(), input.readAllBytes());
        }
        var conflict = assertThrows(IllegalArgumentException.class,
                () -> InstalledBehavior.load("BehaviorFixture", CompiledClassBundle.encode(shadowed)));
        assertTrue(conflict.getMessage().contains("conflicts with a runtime class"));
    }

    @Test
    void fatalRuntimeErrorsAreNotConvertedIntoDisabledDefinitions() {
        var fatal = new OutOfMemoryError("fixture");
        assertSame(fatal, assertThrows(OutOfMemoryError.class, () -> InstalledBehavior.rethrowFatal(fatal)));
        var stopped = new ThreadDeath();
        assertSame(stopped, assertThrows(ThreadDeath.class, () -> InstalledBehavior.rethrowFatal(stopped)));
        assertDoesNotThrow(() -> InstalledBehavior.rethrowFatal(new AssertionError("script error")));
        assertDoesNotThrow(() -> InstalledBehavior.rethrowFatal(new NoClassDefFoundError("script dependency")));
    }

    static InstalledBehavior load(String base, String body) throws Exception {
        return InstalledBehavior.load("BehaviorFixture", CompiledClassBundle.encode(compile(base, body)));
    }

    static java.util.Map<String, byte[]> compile(String base, String body) throws Exception {
        String source = "import com.github.minecraft_ta.totaldebug.behavior.*; public class BehaviorFixture extends "
                + base + " { " + body + " }";
        String classpath = List.of(DebugBehavior.class, CompoundTag.class).stream().map(type -> {
            try {
                return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            } catch (Exception failure) {
                throw new RuntimeException(failure);
            }
        }).collect(Collectors.joining(File.pathSeparator));
        try (var compiler = new InMemoryJavaCompiler()) {
            return compiler.compile(source, "BehaviorFixture", classpath);
        }
    }
}
