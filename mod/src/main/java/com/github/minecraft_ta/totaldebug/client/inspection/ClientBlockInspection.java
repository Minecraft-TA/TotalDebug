package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import com.github.minecraft_ta.totaldebug.client.companion.CompanionAppClient;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.inspection.BlockInspectionCapture;
import com.github.minecraft_ta.totaldebug.network.ForwardedCompanionPayload;
import com.github.minecraft_ta.totaldebug.network.InspectBlockPayload;
import com.github.minecraft_ta.totaldebug.protocol.inspection.BlockTarget;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionAppearance;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionCodec;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionRequest;
import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.model.RegistryAwareItemModelShaper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Minecraft-thread capture routing; only the explicit launch/focus operation runs in a worker. */
public final class ClientBlockInspection {
    private final CompanionAppClient companion;
    private final InspectionResources resources;
    private final Map<String, Long> pending = new HashMap<>();
    private String worldSession = UUID.randomUUID().toString();
    private final AtomicBoolean opening = new AtomicBoolean();

    public ClientBlockInspection(CompanionAppClient companion, Path dataDirectory) {
        this.companion = companion;
        this.resources =
                new InspectionResources(dataDirectory.resolve("cache/inspection-previews"));
    }

    public void open(BlockHitResult hit) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var pos = hit.getBlockPos();
        var target =
                new BlockTarget(
                        worldSession,
                        level.dimension().location().toString(),
                        pos.getX(),
                        pos.getY(),
                        pos.getZ(),
                        BlockTarget.Face.UNSIDED);
        if (!TotalDebugConfig.CLIENT.useCompanionApp.get()) {
            var player = Minecraft.getInstance().player;
            if (player != null)
                player.displayClientMessage(
                        Component.literal("TotalDebug Companion is disabled in the client config"),
                        false);
            return;
        }
        if (!opening.compareAndSet(false, true)) return;
        resources.request(Minecraft.getInstance().getResourceManager());
        CompletableFuture.runAsync(
                () -> {
                    try {
                        companion.inspectAndFocus(
                                target,
                                () ->
                                        Minecraft.getInstance()
                                                .submit(
                                                        () ->
                                                                Minecraft.getInstance()
                                                                        .mouseHandler
                                                                        .releaseMouse())
                                                .join());
                    } catch (Exception failure) {
                        TotalDebug.LOGGER.warn("Unable to open block inspector", failure);
                        Minecraft.getInstance()
                                .execute(
                                        () -> {
                                            if (Minecraft.getInstance().player != null)
                                                Minecraft.getInstance()
                                                        .player
                                                        .displayClientMessage(
                                                                Component.literal(
                                                                        "Unable to open inspector: "
                                                                                + failure
                                                                                        .getMessage()),
                                                                false);
                                        });
                    } finally {
                        opening.set(false);
                    }
                });
    }

    public void request(InspectionRequest request) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(
                () -> {
                    if (!worldSession.equals(request.target().sessionId())) {
                        companion.sendInspectionResult(
                                InspectionResult.failed(
                                        request.id(),
                                        "World changed; select the block again with F6"));
                        return;
                    }
                    pending.entrySet()
                            .removeIf(
                                    entry ->
                                            System.nanoTime() - entry.getValue() > 10_000_000_000L);
                    if (pending.size() >= 4) {
                        companion.sendInspectionResult(
                                InspectionResult.failed(
                                        request.id(), "Too many pending inspections"));
                        return;
                    }
                    var connection = minecraft.getConnection();
                    if (connection != null && connection.hasChannel(InspectBlockPayload.TYPE)) {
                        pending.put(request.id(), System.nanoTime());
                        connection.send(new InspectBlockPayload(request));
                    } else {
                        send(
                                BlockInspectionCapture.capture(
                                        minecraft.level,
                                        request,
                                        false,
                                        "The server does not provide inspection; showing client"
                                                + " state"));
                    }
                });
    }

    public boolean receive(ForwardedCompanionPayload payload) {
        if (!payload.messageId().equals(InspectBlockPayload.RESULT)) return false;
        try {
            InspectionResult result =
                    InspectionCodec.decode(
                            new String(payload.body(), StandardCharsets.UTF_8),
                            InspectionResult.class);
            if (pending.remove(result.id()) != null) send(result);
        } catch (RuntimeException failure) {
            TotalDebug.LOGGER.warn("Invalid block inspection response", failure);
        }
        return true;
    }

    public void cancelPending() {
        Minecraft.getInstance().execute(pending::clear);
    }

    public void disconnected() {
        Minecraft.getInstance()
                .execute(
                        () -> {
                            worldSession = UUID.randomUUID().toString();
                            for (String id : pending.keySet())
                                companion.sendInspectionResult(
                                        InspectionResult.failed(
                                                id,
                                                "World or Companion session changed; select the"
                                                        + " block again with F6"));
                            pending.clear();
                        });
    }

    private void send(InspectionResult result) {
        if (result.capture() == null) {
            companion.sendInspectionResult(result);
            return;
        }
        var minecraft = Minecraft.getInstance();
        var future = resources.request(minecraft.getResourceManager());
        String archive = "", detail = "Preparing item previews";
        int layers = 0;
        var preparation = InspectionAppearance.State.PREPARING;
        if (future.isDone()) {
            try {
                var ready = future.join();
                archive = ready.archive().toString();
                layers = ready.layers();
                detail = "";
                preparation = InspectionAppearance.State.READY;
            } catch (RuntimeException failure) {
                preparation = InspectionAppearance.State.FAILED;
                Throwable cause = failure;
                while (cause.getCause() != null) cause = cause.getCause();
                detail = String.valueOf(cause.getMessage());
                if (detail.length() > 1024) detail = detail.substring(0, 1024);
            }
        }
        var items = new LinkedHashMap<String, InspectionAppearance.Item>();
        Set<String> ids = new HashSet<>();
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(result.capture().blockId()));
        ids.add(BuiltInRegistries.ITEM.getKey(block.asItem()).toString());
        result.capture().slots().forEach(slot -> ids.add(slot.itemId()));
        for (String id : ids) {
            try {
                var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
                if (item == Items.AIR) continue;
                var stack = item.getDefaultInstance();
                var shaper =
                        (RegistryAwareItemModelShaper)
                                minecraft.getItemRenderer().getItemModelShaper();
                var model = shaper.getLocation(stack);
                if (model == null || !model.variant().equals("inventory")) continue;
                var colors = new LinkedHashMap<Integer, Integer>();
                var random = RandomSource.create(42);
                for (var pass : shaper.getItemModel(stack).getRenderPasses(stack, true)) {
                    for (int side = 0; side <= 6; side++) {
                        random.setSeed(42);
                        for (var quad :
                                pass.getQuads(
                                        null, side == 6 ? null : Direction.values()[side], random))
                            if (quad.isTinted() && colors.size() < 32)
                                colors.put(
                                        quad.getTintIndex(),
                                        minecraft
                                                .getItemColors()
                                                .getColor(stack, quad.getTintIndex()));
                    }
                }
                var preview =
                        new InspectionAppearance.Item(
                                model.id().getNamespace() + ":item/" + model.id().getPath(),
                                colors);
                items.put(id, preview);
                if (item == block.asItem()) items.put(result.capture().blockId(), preview);
            } catch (RuntimeException failure) {
                TotalDebug.LOGGER.debug("No item preview metadata for {}", id, failure);
            }
        }
        companion.sendInspectionResult(
                new InspectionResult(
                        result.id(),
                        result.capture(),
                        result.error(),
                        new InspectionAppearance(archive, layers, items, preparation, detail)));
    }
}
