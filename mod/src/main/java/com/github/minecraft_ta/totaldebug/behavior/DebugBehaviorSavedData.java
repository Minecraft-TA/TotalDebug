package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.runtime.BehaviorRuntimeIdentity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Owns installed definitions for every dimension of one server world. Access on its server thread. */
public final class DebugBehaviorSavedData extends SavedData {
    private static final String NAME = "total_debug_behaviors";
    private static final int FORMAT = 1;
    private static final int MAX_DEFINITIONS = 256;
    private static final long MAX_SAVED_BYTES = 32L * 1024 * 1024;
    private final String runtimeIdentity;
    private final UUID worldSessionId = UUID.randomUUID();
    private final Loader loader;
    private final BooleanSupplier enabled;
    private final Map<UUID, DebugBehaviorDefinition> definitions = new LinkedHashMap<>();
    private final Map<UUID, InstalledBehavior> installed = new LinkedHashMap<>();
    private final Map<UUID, String> failures = new LinkedHashMap<>();
    private final Map<UUID, String> callbackFailures = new LinkedHashMap<>();
    private final ListTag unreadable = new ListTag();
    private CompoundTag unsupported;
    private String unavailable;

    @FunctionalInterface
    interface Loader {
        InstalledBehavior load(String entryClass, String bundle) throws Exception;
    }

    DebugBehaviorSavedData(String runtimeIdentity, Loader loader) {
        this(runtimeIdentity, loader, () -> true);
    }

    DebugBehaviorSavedData(String runtimeIdentity, Loader loader, BooleanSupplier enabled) {
        this.runtimeIdentity = Objects.requireNonNull(runtimeIdentity);
        this.loader = Objects.requireNonNull(loader);
        this.enabled = Objects.requireNonNull(enabled);
    }

    public static DebugBehaviorSavedData get(ServerLevel level) {
        requireServerThread(level);
        return level.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(
                () -> create(), (tag, registries) -> {
                    var data = create();
                    data.restore(tag);
                    return data;
                }, null), NAME);
    }

    private static DebugBehaviorSavedData create() {
        try {
            return new DebugBehaviorSavedData(BehaviorRuntimeIdentity.discover(), InstalledBehavior::load,
                    () -> TotalDebugConfig.SERVER.enableScripts.get());
        } catch (IOException | RuntimeException exception) {
            var data = new DebugBehaviorSavedData("", InstalledBehavior::load);
            data.unavailable = "Cannot establish the server runtime identity for debug behaviors: " + describe(exception);
            TotalDebug.LOGGER.error(data.unavailable, exception);
            return data;
        }
    }

    public static void requireServerThread(ServerLevel level) {
        if (!level.getServer().isSameThread()) {
            throw new IllegalStateException("Debug behavior operations must run on the Minecraft server thread");
        }
    }

    public String runtimeIdentity() { return this.runtimeIdentity; }

    public UUID worldSessionId() { return this.worldSessionId; }

    public void requireWorldSession(UUID expectedSession) {
        if (!this.worldSessionId.equals(expectedSession)) {
            throw new IllegalArgumentException("The server world changed after this operation began. Select the intended world and try again.");
        }
    }

    public InstalledBehavior behavior(UUID id) { return this.enabled.getAsBoolean() ? this.installed.get(id) : null; }

    public DebugBehaviorDefinition definition(UUID id) { return this.definitions.get(id); }

    public String failure(UUID id) {
        if (this.unavailable != null) return this.unavailable;
        if (!this.enabled.getAsBoolean()) return "Server-side scripts are disabled by the server configuration";
        if (this.unsupported != null) return "Unsupported saved debug behavior format; the world behavior file requires manual recovery";
        return this.failures.getOrDefault(id, "No installed behavior with this definition ID. Apply the script first.");
    }

    /** Validate and load completely before publishing a replacement to linked objects. */
    public void apply(DebugBehaviorDefinition definition) throws Exception {
        requireAvailable();
        if (this.unsupported != null) throw new IllegalStateException(failure(definition.id()));
        requireCompatible(definition);
        var previous = this.definitions.get(definition.id());
        if (previous != null && previous.kind() != definition.kind()) {
            throw new IllegalArgumentException("A saved definition cannot change between item and block behavior");
        }
        if (previous == null && this.definitions.size() >= MAX_DEFINITIONS) {
            throw new IllegalStateException("This world already has " + MAX_DEFINITIONS + " debug behavior definitions");
        }
        long size = this.definitions.values().stream().mapToLong(DebugBehaviorSavedData::size).sum()
                - (previous == null ? 0 : size(previous)) + size(definition);
        if (size > MAX_SAVED_BYTES) throw new IllegalStateException("Saved debug behavior definitions exceed 32 MiB");
        InstalledBehavior candidate = this.loader.load(definition.entryClass(), definition.classBundle());
        if (candidate.kind() != definition.kind()) throw new IllegalArgumentException("Compiled behavior does not match its item/block kind");
        this.definitions.put(definition.id(), definition);
        this.installed.put(definition.id(), candidate);
        this.failures.remove(definition.id());
        this.callbackFailures.remove(definition.id());
        setDirty();
    }

    public void disable(UUID id, Throwable exception) {
        if (this.installed.remove(id) != null) {
            String reason = "Behavior callback failed. Correct the script and Apply again: " + describe(exception);
            this.failures.put(id, reason);
            this.callbackFailures.put(id, reason);
            setDirty();
            TotalDebug.LOGGER.error("Disabled debug behavior {}: {}", id, reason, exception);
        }
    }

    void restore(CompoundTag root) {
        if (root.getInt("format") != FORMAT) {
            this.unsupported = root.copy();
            TotalDebug.LOGGER.error("Unsupported saved debug behavior format {}", root.getInt("format"));
            return;
        }
        ListTag saved = root.getList("definitions", Tag.TAG_COMPOUND);
        for (int index = 0; index < saved.size(); index++) {
            CompoundTag tag = saved.getCompound(index);
            DebugBehaviorDefinition definition;
            try {
                definition = readDefinition(tag);
                if (this.definitions.containsKey(definition.id())) throw new IllegalArgumentException("Duplicate definition ID");
                this.definitions.put(definition.id(), definition);
            } catch (RuntimeException exception) {
                this.unreadable.add(tag.copy());
                TotalDebug.LOGGER.error("Cannot read saved debug behavior entry {}. Preserving its data: {}", index, describe(exception));
                continue;
            }
            if (tag.contains("disabled", Tag.TAG_STRING)) this.callbackFailures.put(definition.id(), tag.getString("disabled"));
            try {
                requireCompatible(definition);
                if (!this.enabled.getAsBoolean()) throw new IllegalStateException("Server-side scripts are disabled by the server configuration");
                if (tag.contains("disabled", Tag.TAG_STRING)) throw new IllegalStateException(tag.getString("disabled"));
                InstalledBehavior behavior = this.loader.load(definition.entryClass(), definition.classBundle());
                if (behavior.kind() != definition.kind()) throw new IllegalArgumentException("Saved behavior kind does not match its class");
                this.installed.put(definition.id(), behavior);
            } catch (Exception | LinkageError exception) {
                String reason = "Recompile required. Open " + definition.name() + " in Companion and Apply again: " + describe(exception);
                this.failures.put(definition.id(), reason);
                TotalDebug.LOGGER.warn("Debug behavior {} is unavailable: {}", definition.id(), reason);
            }
        }
    }

    private void requireCompatible(DebugBehaviorDefinition definition) {
        requireAvailable();
        if (!this.runtimeIdentity.equals(definition.runtimeIdentity())) {
            throw new IllegalArgumentException("The server runtime changed. Recompile and Apply this behavior for the current runtime.");
        }
    }

    public void requireAvailable() {
        if (this.unavailable != null) throw new IllegalStateException(this.unavailable);
        if (this.unsupported != null) throw new IllegalStateException(failure(null));
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        if (this.unsupported != null) return this.unsupported.copy();
        root.putInt("format", FORMAT);
        ListTag entries = new ListTag();
        this.definitions.forEach((id, definition) -> {
            CompoundTag tag = writeDefinition(definition);
            if (this.callbackFailures.containsKey(id)) tag.putString("disabled", this.callbackFailures.get(id));
            entries.add(tag);
        });
        this.unreadable.forEach(tag -> entries.add(tag.copy()));
        root.put("definitions", entries);
        return root;
    }

    private static CompoundTag writeDefinition(DebugBehaviorDefinition definition) {
        var tag = new CompoundTag();
        tag.putUUID("id", definition.id());
        tag.putString("name", definition.name());
        tag.putString("kind", definition.kind().name());
        tag.putByteArray("source", definition.source().getBytes(StandardCharsets.UTF_8));
        tag.putString("entryClass", definition.entryClass());
        tag.putByteArray("classBundle", definition.classBundle().getBytes(StandardCharsets.UTF_8));
        tag.putString("runtimeIdentity", definition.runtimeIdentity());
        return tag;
    }

    private static DebugBehaviorDefinition readDefinition(CompoundTag tag) {
        return new DebugBehaviorDefinition(tag.getUUID("id"), tag.getString("name"),
                DebugBehaviorDefinition.Kind.valueOf(tag.getString("kind")),
                new String(tag.getByteArray("source"), StandardCharsets.UTF_8), tag.getString("entryClass"),
                new String(tag.getByteArray("classBundle"), StandardCharsets.UTF_8), tag.getString("runtimeIdentity"));
    }

    private static long size(DebugBehaviorDefinition definition) {
        return definition.source().getBytes(StandardCharsets.UTF_8).length
                + definition.classBundle().getBytes(StandardCharsets.UTF_8).length;
    }

    private static String describe(Throwable exception) {
        String message = Objects.requireNonNullElse(exception.getMessage(), exception.getClass().getSimpleName());
        return message.length() > 2000 ? message.substring(0, 2000) : message;
    }
}
