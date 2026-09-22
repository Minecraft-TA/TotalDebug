package com.github.minecraft_ta.totaldebug.client.inspection;

import com.github.minecraft_ta.totaldebug.client.companion.CompanionAppClient;
import com.github.minecraft_ta.totaldebug.inspection.InspectionService;
import net.minecraft.client.Minecraft;
import java.util.Objects;

/** Assembles the client inspection service from Minecraft's client and the Companion connection. */
public final class ClientInspections {
    private ClientInspections() {
    }

    public static ClientInspectionService create(CompanionAppClient companionApp) {
        Objects.requireNonNull(companionApp, "companionApp");
        InspectionService local = InspectionService.vanilla();
        return new ClientInspectionService(
                new ClientWorldAccess.NeoForgeTransport(),
                (subject, includeRaw) -> ClientWorldAccess.inspectLocally(local, subject, includeRaw),
                companionApp::sendInspectionResult,
                Minecraft.getInstance()::execute,
                System::nanoTime
        );
    }
}
