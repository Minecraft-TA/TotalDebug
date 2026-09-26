package com.github.minecraft_ta.totalDebugCompanion.pack;

import com.github.minecraft_ta.totaldebug.protocol.message.PackStackPayload;
import com.github.minecraft_ta.totaldebug.protocol.message.SetOverlayPayload;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * The resource packs of a game directory: the enabled ones in the order the game applies them, highest first, as the
 * running game names them or {@code options.txt} lists them while no game runs, then the packs in
 * {@code resourcepacks} that are not enabled.
 */
public final class ResourcePacks {
    /**
     * A pack: its id such as {@code file/Faithful}, the title shown, its folder or file, or null for packs the game
     * builds itself such as the mods' resources, and whether it is enabled.
     */
    public record Pack(String id, String title, Path source, boolean enabled) {
        public Pack {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(title, "title");
        }

        /** Whether this is the pack Companion writes edited resources into. */
        public boolean managed() {
            return this.id.equals(ResourceEdits.PACK_ID);
        }

        /** Whether this is the pack holding what Companion tries in the running game. */
        public boolean tried() {
            return this.id.equals(TRIED_ID);
        }
    }

    /** The id of the running game's in-memory pack. */
    public static final String TRIED_ID = SetOverlayPayload.PACK_ID;

    private ResourcePacks() {
    }

    /** Lists the packs; {@code stack} is what the running game named, or null while none runs. Blocking. */
    public static List<Pack> list(Path workspace, PackStackPayload stack) throws IOException {
        Path folder = workspace.resolve("resourcepacks");
        List<Pack> packs = new ArrayList<>();
        Set<String> enabled = new HashSet<>();
        if (stack != null) {
            for (PackStackPayload.Pack pack : stack.resourcePacks().reversed()) {
                enabled.add(pack.id());
                packs.add(new Pack(pack.id(), pack.title(), pack.source().isEmpty() ? null : Path.of(pack.source()), true));
            }
        } else {
            for (String id : enabledInOptions(workspace.resolve("options.txt")).reversed()) {
                enabled.add(id);
                Path source = id.startsWith("file/") ? folder.resolve(id.substring("file/".length())) : null;
                packs.add(new Pack(id, title(id), source != null && Files.exists(source) ? source : null, true));
            }
        }
        if (Files.isDirectory(folder)) {
            List<Pack> available = new ArrayList<>();
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(folder)) {
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    boolean pack = Files.isRegularFile(entry.resolve("pack.mcmeta"))
                            || Files.isRegularFile(entry) && name.toLowerCase(Locale.ROOT).endsWith(".zip");
                    if (!pack || enabled.contains("file/" + name)) continue;
                    available.add(new Pack("file/" + name, title("file/" + name), entry, false));
                }
            }
            available.sort((first, second) -> first.title().compareToIgnoreCase(second.title()));
            packs.addAll(available);
        }
        return packs;
    }

    /** The ids {@code options.txt} enables, lowest first; the game's defaults when it has no line for them. */
    static List<String> enabledInOptions(Path options) throws IOException {
        if (!Files.isRegularFile(options)) return List.of("vanilla", "mod_resources");
        for (String line : Files.readAllLines(options, StandardCharsets.UTF_8)) {
            if (!line.startsWith("resourcePacks:")) continue;
            List<String> ids = new ArrayList<>();
            try {
                for (JsonElement id : JsonParser.parseString(line.substring("resourcePacks:".length())).getAsJsonArray()) {
                    ids.add(id.getAsString());
                }
            } catch (RuntimeException invalid) {
                throw new IOException("options.txt lists its resource packs in a form that cannot be read: " + invalid.getMessage(), invalid);
            }
            return ids;
        }
        return List.of("vanilla", "mod_resources");
    }

    /** A title for a pack the running game has not named: its folder or file name, or the game's name for its own. */
    static String title(String id) {
        return switch (id) {
            case "vanilla" -> "Default";
            case "mod_resources" -> "Mod resources";
            case TRIED_ID -> "TotalDebug, in the game only";
            default -> {
                String name = id.startsWith("file/") ? id.substring("file/".length()) : id;
                yield name.toLowerCase(Locale.ROOT).endsWith(".zip") ? name.substring(0, name.length() - 4) : name;
            }
        };
    }
}
