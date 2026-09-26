package com.github.minecraft_ta.totaldebug.client;

import com.github.minecraft_ta.totaldebug.client.catalog.KeyBindingEdits;
import com.github.minecraft_ta.totaldebug.client.catalog.PackCatalogCapture;
import com.github.minecraft_ta.totaldebug.client.catalog.PackCatalogPublisher;
import com.github.minecraft_ta.totaldebug.client.companion.CompanionAppClient;
import com.github.minecraft_ta.totaldebug.client.companion.CompanionProgressActionBar;
import com.github.minecraft_ta.totaldebug.client.decompile.ClientCodeOpenService;
import com.github.minecraft_ta.totaldebug.client.input.CodeViewInput;
import com.github.minecraft_ta.totaldebug.client.inspection.ItemIcons;
import com.github.minecraft_ta.totaldebug.client.inspection.ResourceSnapshots;
import com.github.minecraft_ta.totaldebug.client.input.WorldSubject;
import com.github.minecraft_ta.totaldebug.client.resource.PackStackPublisher;
import com.github.minecraft_ta.totaldebug.client.resource.ResourceReloads;
import com.github.minecraft_ta.totaldebug.client.script.ClientScriptService;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.protocol.message.InspectSubjectPayload;
import com.github.minecraft_ta.totaldebug.protocol.scnet.KeyBindingResultMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.PackStackMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.ReloadResultMessage;
import com.github.minecraft_ta.totaldebug.protocol.scnet.ConfigValueResultMessage;
import com.github.minecraft_ta.totaldebug.resource.ConfigValues;
import com.github.minecraft_ta.totaldebug.resource.GameOverlay;
import com.github.minecraft_ta.totaldebug.protocol.scnet.ServerManifestMessage;
import com.github.minecraft_ta.totaldebug.network.ServerSourceRequestPayload;
import com.github.minecraft_ta.totaldebug.storage.InstancePaths;
import net.minecraft.client.Minecraft;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Owns the client-only runtime assembled after Minecraft has reached client setup. */
public final class TotalDebugClient {
    private static volatile TotalDebugClient instance;

    private final CompanionAppClient companionApp;
    private final ClientCodeOpenService codeOpen;
    private final CodeViewOperation codeView;
    private final CodeViewInput codeViewInput;
    private final ClientScriptService scripts;
    private final ResourceSnapshots resources;
    private final PackCatalogPublisher catalogs;
    private final PackStackPublisher packStacks;
    private final AtomicReference<PackCatalogCapture> catalogCapture = new AtomicReference<>();
    private volatile boolean snapshotRequested;
    private volatile String gameSessionId;

    private TotalDebugClient(Path gameDirectory) {
        Path totalDebugDirectory = gameDirectory
                .resolve("total-debug")
                .toAbsolutePath()
                .normalize();
        InstancePaths paths = new InstancePaths(totalDebugDirectory);
        CompanionAppClient companionApp = new CompanionAppClient(
                totalDebugDirectory,
                TotalDebugConfig.CLIENT.companionDevelopmentJar.get()
        );
        this.companionApp = companionApp;
        TotalDebug.get().network().setManifestReceiver(payload -> companionApp.acceptServerManifest(payload.message()));
        companionApp.setServerSourceRequestHandler(request -> Minecraft.getInstance().execute(() -> {
            var connection = Minecraft.getInstance().getConnection();
            if (connection != null && connection.hasChannel(ServerSourceRequestPayload.TYPE)) {
                connection.send(new ServerSourceRequestPayload(request));
            }
        }));
        companionApp.setProgressListener(progress -> CompanionProgressActionBar.show(Minecraft.getInstance(), progress));
        this.codeOpen = new ClientCodeOpenService(companionApp);
        this.resources = new ResourceSnapshots(paths.previews(), companionApp::sendResourceSnapshot);
        this.catalogs = new PackCatalogPublisher(
                paths.catalog(),
                () -> Minecraft.getInstance().getLanguageManager().getSelected(),
                (inventoryId, language, modules) -> {
                    PackCatalogCapture capture = new PackCatalogCapture(inventoryId, language, modules);
                    PackCatalogCapture previous = this.catalogCapture.getAndSet(capture);
                    if (previous != null) {
                        previous.result().cancel(false);
                    }
                    return capture.result();
                },
                companionApp::sendPackCatalog
        );
        this.packStacks = new PackStackPublisher(gameDirectory, stack -> companionApp.sendPackStack(new PackStackMessage(stack)));
        companionApp.setPackCatalogHandler((inventoryId, modules) -> {
            this.packStacks.republish();
            // Icons are drawn from the resource snapshot, which must follow the current packs even when the
            // saved catalog is reused.
            this.snapshotRequested = true;
            this.catalogs.request(inventoryId, modules);
        });
        companionApp.setKeyBindingHandler(message -> Minecraft.getInstance().execute(() ->
                companionApp.sendKeyBindingResult(new KeyBindingResultMessage(KeyBindingEdits.apply(message.payload())))));
        companionApp.setReloadHandler(message -> Minecraft.getInstance().execute(() -> ResourceReloads.reload(message.payload(),
                result -> companionApp.sendReloadResult(new ReloadResultMessage(result)))));
        companionApp.setOverlayHandler(message -> GameOverlay.set(message.payload().path(), message.payload().content()));
        companionApp.setConfigValueHandler(message -> Minecraft.getInstance().execute(() ->
                companionApp.sendConfigValueResult(new ConfigValueResultMessage(ConfigValues.apply(message.payload())))));
        this.codeView = new CodeViewOperation(new CodeViewOperation.Actions() {
            @Override
            public void inspect(WorldSubject subject) {
                TotalDebugClient.this.codeOpen.inspect(new InspectSubjectPayload(
                        gameSession(),
                        subject.subject().format(),
                        subject.identity(),
                        subject.icon().map(ItemIcons.Icon::model).orElse(""),
                        subject.icon().map(ItemIcons.Icon::tints).orElse(Map.of())
                ));
                TotalDebugClient.this.resources.prepare();
            }

            @Override
            public void openClass(Class<?> targetClass) {
                TotalDebugClient.this.codeOpen.openClass(targetClass);
            }

            @Override
            public void focusCompanion() {
                TotalDebugClient.this.codeOpen.focusCompanion();
            }
        });
        this.codeViewInput = new CodeViewInput(this.codeView::inspectOrFocus, this::openOrFocus);
        this.scripts = new ClientScriptService(companionApp, TotalDebug.get().tickTasks(), () -> this.gameSessionId);
        TotalDebug.get().network().installForwardedCompanionReceiver(this.scripts::handleForwardedPayload);
        companionApp.setScriptRequestHandler(this.scripts::handleRunRequest);
        companionApp.setStopScriptHandler(this.scripts::stopScript);
        companionApp.setSessionClosedHandler(() -> {
            this.scripts.close();
            // What Companion tried in the game ends with it, so the game uses the packs' and files' own content again.
            Set<String> tried = GameOverlay.clear();
            Minecraft.getInstance().execute(() -> {
                ConfigValues.restoreFiles();
                if (!tried.isEmpty()) ResourceReloads.reloadAfterClearing(tried);
            });
        });
        companionApp.startDiscovery(() -> TotalDebugConfig.CLIENT.useCompanionApp.get());
    }

    public static synchronized void initialize(Minecraft minecraft) {
        Objects.requireNonNull(minecraft, "minecraft");
        if (instance != null) {
            throw new IllegalStateException("TotalDebug client was initialized more than once");
        }
        instance = new TotalDebugClient(minecraft.gameDirectory.toPath());
    }

    public static TotalDebugClient get() {
        TotalDebugClient current = instance;
        if (current == null) {
            throw new IllegalStateException("TotalDebug client has not been initialized yet");
        }
        return current;
    }

    public static Optional<TotalDebugClient> current() {
        return Optional.ofNullable(instance);
    }

    public void openOrFocus(Optional<Class<?>> targetClass) {
        this.codeView.openOrFocus(targetClass);
    }

    public void openClass(Class<?> targetClass) {
        this.codeOpen.openClass(targetClass);
    }

    public CodeViewInput codeViewInput() {
        return this.codeViewInput;
    }

    /**
     * Advances a pending pack catalog capture once resources have finished loading, then publishes the resource
     * snapshot Companion draws its icons from. Client thread only.
     */
    public void onClientTick() {
        if (Minecraft.getInstance().getOverlay() != null) {
            return;
        }
        this.packStacks.tick();
        PackCatalogCapture capture = this.catalogCapture.get();
        if (capture != null) {
            if (!capture.step() || !this.catalogCapture.compareAndSet(capture, null)) {
                return;
            }
            this.snapshotRequested = true;
        }
        if (this.snapshotRequested) {
            this.snapshotRequested = false;
            this.resources.prepare();
        }
    }

    public void onServerDisconnect() {
        synchronized (this) {
            this.gameSessionId = null;
        }
        this.companionApp.acceptServerManifest(ServerManifestMessage.unavailable("Disconnected from the game server"));
        this.scripts.onServerDisconnect();
    }

    /** Identifies the world joined since the last logout, so a run against a left world is rejected. */
    private synchronized String gameSession() {
        if (this.gameSessionId == null) {
            this.gameSessionId = UUID.randomUUID().toString();
        }
        return this.gameSessionId;
    }
}
