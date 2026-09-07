package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totalDebugCompanion.script.ScriptCompilationService.CompilationResult;
import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** Uses the shared Companion compiler and checks its inventory before publishing the bundle. */
public final class BehaviorCompilation implements BehaviorController.Compiler {
    private final BiFunction<String, String, CompletableFuture<CompilationResult>> compiler;
    private final Predicate<String> currentInventory;

    public BehaviorCompilation(BiFunction<String, String, CompletableFuture<CompilationResult>> compiler,
                               Predicate<String> currentInventory) {
        this.compiler = compiler;
        this.currentInventory = currentInventory;
    }

    @Override
    public CompletableFuture<BehaviorController.Compiled> compile(BehaviorDocument document) {
        return this.compiler.apply(document.source(), document.entryClass()).thenApply(compiled -> {
            try {
                String bundle = CompiledClassBundle.encode(compiled.bytecode().classes());
                if (!this.currentInventory.test(compiled.inventoryId())) {
                    throw new IllegalStateException("Minecraft disconnected or the runtime changed before Apply");
                }
                return new BehaviorController.Compiled(bundle, compiled.inventoryId());
            } catch (IOException exception) {
                throw new CompletionException(exception);
            }
        });
    }
}
