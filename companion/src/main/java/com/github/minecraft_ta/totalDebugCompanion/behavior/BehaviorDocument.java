package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totalDebugCompanion.jdt.JavaSnippetSource;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import com.github.minecraft_ta.totaldebug.storage.AtomicFiles;
import com.github.minecraft_ta.totaldebug.storage.JsonFiles;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;

/** Saved authoring identity. Saving source never installs executable code. */
public record BehaviorDocument(UUID id, Kind kind, String entryClass, String source) {
    public static final String FILE_EXTENSION = ".tdbehavior";

    public BehaviorDocument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(source, "source");
        if (!JavaSnippetSource.isValidClassName(entryClass)) {
            throw new IllegalArgumentException("Behavior entry class must be a simple Java class name");
        }
    }

    public static BehaviorDocument create(Path path, String name, Kind kind) throws IOException {
        var document = new BehaviorDocument(UUID.randomUUID(), kind, name, BehaviorTemplates.source(name, kind));
        AtomicFiles.createNewString(path, JsonFiles.GSON.toJson(document) + System.lineSeparator());
        return document;
    }

    public static BehaviorDocument read(Path path) throws IOException {
        try {
            return JsonFiles.GSON.fromJson(JsonFiles.read(path), BehaviorDocument.class);
        } catch (RuntimeException exception) {
            throw new IOException("Invalid behavior file " + path + ": " + exception.getMessage(), exception);
        }
    }

    public BehaviorDocument withSource(String source) {
        return new BehaviorDocument(this.id, this.kind, this.entryClass, source);
    }

    public void save(Path path) throws IOException {
        JsonFiles.write(path, JsonFiles.GSON.toJsonTree(this));
    }
}
