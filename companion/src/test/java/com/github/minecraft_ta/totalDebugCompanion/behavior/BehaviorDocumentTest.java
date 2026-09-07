package com.github.minecraft_ta.totalDebugCompanion.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BehaviorDocumentTest {
    @TempDir Path directory;

    @Test void sourceEditsAndFileRenamePreserveSavedIdentity() throws Exception {
        Path original = directory.resolve("Counter.tdbehavior");
        var document = BehaviorDocument.create(original, "Counter", Kind.ITEM);
        document.withSource("changed Java source").save(original);
        Path renamed = directory.resolve("Renamed.tdbehavior");
        Files.move(original, renamed);
        var reopened = BehaviorDocument.read(renamed);
        assertEquals(document.id(), reopened.id());
        assertEquals(document.kind(), reopened.kind());
        assertEquals("Counter", reopened.entryClass());
        assertEquals("changed Java source", reopened.source());
        assertNotEquals(document.id(), BehaviorDocument.create(original, "Counter", Kind.ITEM).id());
    }

    @Test void creationCannotReplaceAnExistingIdentity() throws Exception {
        Path path = directory.resolve("Counter.tdbehavior");
        var original = BehaviorDocument.create(path, "Counter", Kind.BLOCK);
        assertThrows(IOException.class, () -> BehaviorDocument.create(path, "Counter", Kind.ITEM));
        assertEquals(original, BehaviorDocument.read(path));
    }

    @Test void malformedMetadataFailsInsteadOfGeneratingANewIdentity() throws Exception {
        Path path = directory.resolve("Broken.tdbehavior");
        Files.writeString(path, "{\"entryClass\":\"Broken\",\"source\":\"\"}");
        assertThrows(IOException.class, () -> BehaviorDocument.read(path));
    }
}
