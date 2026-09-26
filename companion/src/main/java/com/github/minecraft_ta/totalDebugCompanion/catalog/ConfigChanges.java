package com.github.minecraft_ta.totalDebugCompanion.catalog;

import com.github.minecraft_ta.totalDebugCompanion.storage.ChangeRecord;
import com.github.minecraft_ta.totaldebug.storage.PackCatalog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When configuration edits take effect in the game, and the edits the running game has not applied yet. NeoForge
 * reloads a changed file of a running game unless its config watcher is off; a setting that needs the world rejoined
 * waits until the world it was edited in closes, and one that needs a restart until the game disconnects. Every edit
 * is also entered in the instance's {@link ChangeRecord}, which keeps the value a setting had before Companion first
 * changed it.
 */
public final class ConfigChanges {
    /** When an edit takes effect. */
    public enum Effect {
        NOW("the game reloaded it"),
        REJOIN("takes effect after rejoining the world"),
        RESTART("takes effect after restarting the game"),
        GAME_STARTS("applies when the game starts"),
        WORLD_OPENS("applies when the world opens"),
        NEW_WORLDS("applies to worlds created from now on");

        private final String description;

        Effect(String description) {
            this.description = description;
        }

        public String description() {
            return this.description;
        }

        /** Whether the running game keeps using the previous value until something happens. */
        public boolean pending() {
            return this == REJOIN || this == RESTART;
        }
    }

    /** Where an edited file sits in the game directory. */
    public enum Location { CONFIG, WORLD, DEFAULTS }

    /** An edit the running game has not applied; {@code applied} is the value it still uses. */
    private record Pending(Effect effect, Path world, String applied) {
    }

    private record Key(Path file, String setting) {
    }

    private final Path workspace;
    private final ChangeRecord record;
    private final ConfigGameValues gameValues;
    private final Map<Key, Pending> pending = new ConcurrentHashMap<>();
    private volatile boolean gameRunning;

    /** {@code workspace} is the game directory, and {@code record} keeps every edit. */
    public ConfigChanges(Path workspace, ChangeRecord record) {
        this.workspace = workspace;
        this.record = Objects.requireNonNull(record, "record");
        this.gameValues = new ConfigGameValues(record);
    }

    public ChangeRecord record() {
        return this.record;
    }

    /** Values tried in the running game's memory without writing their file. */
    public ConfigGameValues gameValues() {
        return this.gameValues;
    }

    public void gameConnected() {
        this.gameRunning = true;
    }

    /** The game closed or lost its connection; it reads every file again when it starts. */
    public void gameDisconnected() {
        this.gameRunning = false;
        this.pending.clear();
        this.gameValues.gameDisconnected();
    }

    /** Where a configuration file is: a world's server configuration, the defaults for new worlds, or the config folder. */
    public Location location(Path file) {
        if (this.workspace == null) return Location.CONFIG;
        Path normalized = file.toAbsolutePath().normalize();
        if (normalized.startsWith(this.workspace.resolve("defaultconfigs").toAbsolutePath().normalize())) return Location.DEFAULTS;
        return world(normalized) == null ? Location.CONFIG : Location.WORLD;
    }

    /**
     * Records that {@code target} changed from {@code previous} to {@code written} and tells when the game uses the new
     * value. Blocking; it looks at the game directory.
     */
    public Effect edited(ChangeRecord.Setting target, PackCatalog.ConfigType type, PackCatalog.Restart restart,
                         String previous, String written) {
        this.record.changed(target, ChangeRecord.Level.PACK, previous, written);
        Key key = new Key(target.file(), target.setting());
        Pending earlier = this.pending.get(key);
        Location location = location(target.file());
        Path world = location == Location.WORLD ? world(key.file()) : null;
        Effect effect = effect(type, restart, location, world);
        // The game read the written file, which replaces a value tried in its memory.
        if (effect == Effect.NOW) this.record.dropped(target, ChangeRecord.Level.GAME);
        if (!effect.pending()) {
            this.pending.remove(key);
        } else if (earlier != null && earlier.applied().equals(written)) {
            // Set back to the value the game still uses: nothing is waiting any more.
            this.pending.remove(key);
            return Effect.NOW;
        } else {
            Path openWorld = effect == Effect.REJOIN ? (world != null ? world : Worlds.open(this.workspace)) : null;
            this.pending.put(key, new Pending(effect, openWorld, earlier == null ? previous : earlier.applied()));
        }
        return effect;
    }

    private Effect effect(PackCatalog.ConfigType type, PackCatalog.Restart restart, Location location, Path world) {
        if (location == Location.DEFAULTS) return Effect.NEW_WORLDS;
        if (!this.gameRunning) return location == Location.WORLD ? Effect.WORLD_OPENS : Effect.GAME_STARTS;
        if (type == PackCatalog.ConfigType.STARTUP || restart == PackCatalog.Restart.GAME || !watchesFiles()) {
            return Effect.RESTART;
        }
        if (location == Location.WORLD && !Worlds.isOpen(world)) return Effect.WORLD_OPENS;
        if (restart == PackCatalog.Restart.WORLD) return Worlds.open(this.workspace) == null ? Effect.NOW : Effect.REJOIN;
        return Effect.NOW;
    }

    /** What the running game still waits for before it uses the edited value of a setting, or null. */
    public Effect pending(Path file, String setting) {
        Pending entry = this.pending.get(new Key(file.toAbsolutePath().normalize(), setting));
        return entry == null ? null : entry.effect();
    }

    /** The value a setting had before Companion first changed it, or null when Companion did not change it. */
    public String original(Path file, String setting) {
        return this.record.original(file, setting);
    }

    /** Drops rejoin edits whose world has closed since. Blocking; it looks at the worlds' locks. */
    public void refresh() {
        List<Key> applied = new ArrayList<>();
        this.pending.forEach((key, entry) -> {
            if (entry.effect() == Effect.REJOIN && (entry.world() == null || !Worlds.isOpen(entry.world()))) applied.add(key);
        });
        applied.forEach(this.pending::remove);
    }

    /** The world directory holding {@code file} as {@code saves/<world>/serverconfig/<file>}, or null. */
    private Path world(Path file) {
        if (this.workspace == null) return null;
        Path saves = this.workspace.resolve("saves").toAbsolutePath().normalize();
        for (Path world = file.getParent(); world != null; world = world.getParent()) {
            if (saves.equals(world.getParent())) return file.startsWith(world.resolve("serverconfig")) ? world : null;
        }
        return null;
    }

    /** Whether NeoForge reloads changed configuration files; {@code config/fml.toml} can turn that off. */
    private boolean watchesFiles() {
        if (this.workspace == null) return true;
        Path fml = this.workspace.resolve("config").resolve("fml.toml");
        if (!Files.isRegularFile(fml)) return true;
        try {
            return !Objects.equals(ConfigValues.read(fml).values().get("disableConfigWatcher"), "true");
        } catch (IOException unreadable) {
            return true;
        }
    }
}
