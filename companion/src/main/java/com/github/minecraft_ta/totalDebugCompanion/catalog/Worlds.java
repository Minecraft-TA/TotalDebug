package com.github.minecraft_ta.totalDebugCompanion.catalog;

import com.github.minecraft_ta.totaldebug.protocol.nbt.NbtData;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/** The worlds in a game directory's {@code saves}, and which one the running game has open. Blocking. */
public final class Worlds {
    private static final int MAX_LEVEL_BYTES = 16 * 1024 * 1024;

    /**
     * A world: its folder, the name the game shows, when it was played last, whether the game has it open, and the
     * data packs its {@code level.dat} enables and disables, empty when that file cannot be read.
     */
    public record World(Path directory, String name, Instant lastPlayed, boolean open, List<String> enabledPacks,
                        List<String> disabledPacks) {
        public World {
            enabledPacks = List.copyOf(enabledPacks);
            disabledPacks = List.copyOf(disabledPacks);
        }
    }

    private Worlds() {
    }

    /** The worlds, the one played last first. */
    public static List<World> list(Path workspace) {
        List<World> worlds = new ArrayList<>();
        if (workspace == null) return worlds;
        try (DirectoryStream<Path> saves = Files.newDirectoryStream(workspace.resolve("saves"), Files::isDirectory)) {
            for (Path world : saves) {
                if (Files.isRegularFile(world.resolve("level.dat"))) worlds.add(read(world));
            }
        } catch (IOException noSaves) {
            // Without saves there are no worlds.
        }
        worlds.sort(Comparator.comparing(World::lastPlayed).reversed());
        return worlds;
    }

    /** How many worlds the game has, without reading them. */
    public static int count(Path workspace) {
        int count = 0;
        if (workspace == null) return count;
        try (DirectoryStream<Path> saves = Files.newDirectoryStream(workspace.resolve("saves"), Files::isDirectory)) {
            for (Path world : saves) {
                if (Files.isRegularFile(world.resolve("level.dat"))) count++;
            }
        } catch (IOException noSaves) {
            // Without saves there are no worlds.
        }
        return count;
    }

    /** Reads a world's {@code level.dat}; a file that cannot be read leaves the folder's name and time. */
    static World read(Path world) {
        String name = world.getFileName().toString();
        Instant lastPlayed = Instant.EPOCH;
        List<String> enabled = List.of();
        List<String> disabled = List.of();
        try {
            lastPlayed = Files.getLastModifiedTime(world.resolve("level.dat")).toInstant();
            byte[] named;
            try (InputStream input = new GZIPInputStream(Files.newInputStream(world.resolve("level.dat")))) {
                named = input.readNBytes(MAX_LEVEL_BYTES + 1);
            }
            if (named.length > MAX_LEVEL_BYTES) throw new IOException("level.dat is larger than " + MAX_LEVEL_BYTES + " bytes");
            if (named.length >= 3 && named[0] == 10 && named[1] == 0 && named[2] == 0) {
                // The root compound is written with an empty name; the reader takes the type and the payload.
                byte[] unnamed = new byte[named.length - 2];
                unnamed[0] = named[0];
                System.arraycopy(named, 3, unnamed, 1, named.length - 3);
                if (NbtData.read(unnamed) instanceof NbtData.CompoundTag root
                        && root.entries().get("Data") instanceof NbtData.CompoundTag data) {
                    if (data.entries().get("LevelName") instanceof NbtData.StringTag levelName && !levelName.value().isBlank()) {
                        name = levelName.value();
                    }
                    if (data.entries().get("LastPlayed") instanceof NbtData.LongTag played && played.value() > 0) {
                        lastPlayed = Instant.ofEpochMilli(played.value());
                    }
                    if (data.entries().get("DataPacks") instanceof NbtData.CompoundTag packs) {
                        enabled = strings(packs.entries().get("Enabled"));
                        disabled = strings(packs.entries().get("Disabled"));
                    }
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            // The folder's name and time still identify the world.
        }
        return new World(world, name, lastPlayed, isOpen(world), enabled, disabled);
    }

    private static List<String> strings(NbtData.Tag tag) {
        List<String> values = new ArrayList<>();
        if (tag instanceof NbtData.ListTag list) {
            for (NbtData.Tag item : list.items()) {
                if (item instanceof NbtData.StringTag text) values.add(text.value());
            }
        }
        return values;
    }

    /** The world the game has open, found by its held session lock, or null. */
    public static Path open(Path workspace) {
        if (workspace == null) return null;
        try (DirectoryStream<Path> saves = Files.newDirectoryStream(workspace.resolve("saves"), Files::isDirectory)) {
            for (Path world : saves) {
                if (isOpen(world)) return world;
            }
        } catch (IOException noSaves) {
            // Without saves no world is open.
        }
        return null;
    }

    /** The world played last, by the time its {@code level.dat} was written, or null without worlds. */
    public static Path lastPlayed(Path workspace) {
        if (workspace == null) return null;
        Path latest = null;
        FileTime latestTime = null;
        try (DirectoryStream<Path> saves = Files.newDirectoryStream(workspace.resolve("saves"), Files::isDirectory)) {
            for (Path world : saves) {
                Path level = world.resolve("level.dat");
                if (!Files.isRegularFile(level)) continue;
                FileTime time = Files.getLastModifiedTime(level);
                if (latestTime == null || time.compareTo(latestTime) > 0) {
                    latest = world;
                    latestTime = time;
                }
            }
        } catch (IOException noSaves) {
            // Without saves there is no world.
        }
        return latest;
    }

    /**
     * Whether a game holds the world's {@code session.lock}. Windows refuses to read a locked file, so looking never
     * takes the lock there; elsewhere the lock is taken and released at once.
     */
    public static boolean isOpen(Path world) {
        if (world == null) return false;
        Path lock = world.resolve("session.lock");
        if (!Files.isRegularFile(lock)) return false;
        try {
            Files.readAllBytes(lock);
        } catch (IOException locked) {
            return true;
        }
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) return false;
        try (FileChannel channel = FileChannel.open(lock, StandardOpenOption.WRITE)) {
            FileLock held = channel.tryLock();
            if (held == null) return true;
            held.release();
            return false;
        } catch (OverlappingFileLockException ownLock) {
            return true;
        } catch (IOException unreadable) {
            return false;
        }
    }
}
