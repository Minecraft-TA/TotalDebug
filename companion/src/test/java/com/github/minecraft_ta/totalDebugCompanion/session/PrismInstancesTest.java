package com.github.minecraft_ta.totalDebugCompanion.session;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class PrismInstancesTest {
    @TempDir Path root;

    @Test void discoversBothGameFolderNamesAndUsesLocalArtwork() throws Exception {
        Path pack = Files.createDirectories(root.resolve("instances/My Pack"));
        Path game = Files.createDirectory(pack.resolve(".minecraft"));
        Files.writeString(pack.resolve("instance.cfg"), "[General]\nname=Other configured name\niconKey=pack\n");
        Path icon = Files.createDirectories(root.resolve("icons")).resolve("pack.png");
        Files.write(icon, new byte[]{0});
        var profiles = PrismInstances.discover(root);
        assertEquals(1, profiles.size());
        assertEquals(game, profiles.getFirst().workspaceDirectory());
        assertEquals("My Pack", ProjectRegistry.defaultName(profiles.getFirst()));
        assertEquals(game, PrismInstances.gameDirectory(pack));
        assertEquals(game, PrismInstances.gameDirectory(game));
        assertEquals(icon, PrismInstances.iconFile(profiles.getFirst()));
        Files.writeString(pack.resolve("instance.cfg"), "iconKey=../outside\n");
        assertNull(PrismInstances.iconFile(profiles.getFirst()));
        assertEquals("TotalDebug / run", ProjectRegistry.defaultName(CompanionProfile.forGame(root.resolve("TotalDebug/run"))));
    }
}
