package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totalDebugCompanion.script.ScriptCompilationService.CompilationResult;
import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import com.github.minecraft_ta.totaldebug.protocol.execution.ScriptBytecode;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

class BehaviorCompilationTest {
    private final BehaviorDocument document = new BehaviorDocument(UUID.randomUUID(), Kind.ITEM, "Counter", "source");

    @Test void sharedCompilerResultIncludesNestedClassesAndChecksTheClientInventory() throws Exception {
        var classes = Map.of("Counter", new byte[]{1, 2}, "Counter$Helper", new byte[]{3, 4});
        var adapter = new BehaviorCompilation((source, name) -> {
            assertEquals(document.source(), source);
            assertEquals(document.entryClass(), name);
            return CompletableFuture.completedFuture(new CompilationResult(new ScriptBytecode(name, classes), "client-index"));
        }, inventory -> {
            assertEquals("client-index", inventory);
            return true;
        });
        var compiled = adapter.compile(document).join();
        assertEquals("client-index", compiled.inventoryId());
        var decoded = CompiledClassBundle.decode(compiled.bundle());
        assertEquals(classes.keySet(), decoded.keySet());
        classes.forEach((name, bytes) -> assertArrayEquals(bytes, decoded.get(name)));
    }

    @Test void runtimeChangeRejectsTheCompiledBundleBeforeApply() {
        var compilation = new CompletableFuture<CompilationResult>();
        var adapter = new BehaviorCompilation((source, name) -> compilation, inventory -> false);
        var pending = adapter.compile(document);
        compilation.complete(new CompilationResult(new ScriptBytecode("Counter", Map.of("Counter", new byte[]{1})), "old-index"));
        var failure = assertThrows(CompletionException.class, pending::join);
        assertEquals("Minecraft disconnected or the runtime changed before Apply", failure.getCause().getMessage());
    }
}
