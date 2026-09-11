package com.github.minecraft_ta.totalDebugCompanion.session;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Local instance discovery only. Does not launch Prism or alter its configuration. */
public final class PrismInstances {
    private PrismInstances() { }

    public static Path home() {
        String roaming = System.getenv("APPDATA");
        return roaming == null ? Path.of(System.getProperty("user.home"), ".local/share/PrismLauncher")
                : Path.of(roaming, "PrismLauncher");
    }

    public static Path gameDirectory(Path selected) {
        Path path = selected.toAbsolutePath().normalize();
        for (String child : List.of("minecraft", ".minecraft")) {
            if (Files.isDirectory(path.resolve(child))) return path.resolve(child);
        }
        return path;
    }

    public static List<CompanionProfile> discover(Path home) throws IOException {
        Path instances = home.resolve("instances");
        if (!Files.isDirectory(instances)) return List.of();
        var profiles = new ArrayList<CompanionProfile>();
        try (var children = Files.list(instances)) {
            for (Path instance : children.toList()) {
                if (!Files.isRegularFile(instance.resolve("instance.cfg"))) continue;
                Path game = gameDirectory(instance);
                if (!game.equals(instance.toAbsolutePath().normalize())) profiles.add(CompanionProfile.forGame(game));
            }
        }
        profiles.sort(Comparator.comparing(ProjectRegistry::defaultName, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(profiles);
    }

    public static Path iconFile(CompanionProfile profile) throws IOException {
        Path instance = profile.workspaceDirectory().getParent();
        if (instance == null || instance.getParent() == null || instance.getParent().getParent() == null) return null;
        Path config = instance.resolve("instance.cfg");
        if (!Files.isRegularFile(config)) return null;
        String key = null;
        for (String line : Files.readAllLines(config)) {
            if (line.startsWith("iconKey=")) { key = line.substring(8).strip(); break; }
        }
        if (key == null || key.isBlank() || key.contains("/") || key.contains("\\") || key.equals("..")) return null;
        Path icons = instance.getParent().getParent().resolve("icons");
        for (String extension : List.of(".png", ".jpg", ".jpeg", ".gif", "")) {
            Path file = icons.resolve(key + extension);
            if (Files.isRegularFile(file)) return file;
        }
        return null;
    }
}
