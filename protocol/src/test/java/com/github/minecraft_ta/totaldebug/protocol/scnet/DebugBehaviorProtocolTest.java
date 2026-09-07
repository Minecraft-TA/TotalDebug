package com.github.minecraft_ta.totaldebug.protocol.scnet;

import com.github.minecraft_ta.totaldebug.protocol.CompanionProtocol;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorCodec;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import com.github.tth05.scnet.Client;
import com.github.tth05.scnet.Server;
import com.github.tth05.scnet.util.ByteBufferInputStream;
import com.github.tth05.scnet.util.ByteBufferOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class DebugBehaviorProtocolTest {
    @Test void allOperationsRoundTripAcrossScnetCodec() {
        UUID id = UUID.randomUUID();
        for (DebugBehaviorRequest.Action action : DebugBehaviorRequest.Action.values()) {
            DebugBehaviorDefinition definition = action == DebugBehaviorRequest.Action.APPLY
                    ? new DebugBehaviorDefinition(id, "Glow \"雪\"", DebugBehaviorDefinition.Kind.ITEM,
                    "class Behavior { String s = \"\\n\"; }", "Behavior", "compiled-bundle", "runtime-hash") : null;
            var request = new DebugBehaviorRequest(UUID.randomUUID(), action,
                    action == DebugBehaviorRequest.Action.PREPARE ? null : id, definition,
                    action == DebugBehaviorRequest.Action.PREPARE ? null : UUID.randomUUID(),
                    action == DebugBehaviorRequest.Action.APPLY ? "inventory" : null);
            var outgoing = new DebugBehaviorRequestMessage(request);
            var output = new ByteBufferOutputStream();
            outgoing.write(output);
            var incoming = new DebugBehaviorRequestMessage();
            incoming.read(input(output));
            assertEquals(request, incoming.request());
        }
    }

    @Test void resultRoundTripRetainsIdentityAndFailure() {
        var result = new DebugBehaviorResult(UUID.randomUUID(), false, "Runtime mismatch", "expected-runtime", null);
        var output = new ByteBufferOutputStream();
        new DebugBehaviorResultMessage(result).write(output);
        var incoming = new DebugBehaviorResultMessage();
        incoming.read(input(output));
        assertEquals(result, incoming.result());
    }

    @Test void mutationsRequirePreparedWorldAndSuccessfulResponsesIdentifyIt() {
        UUID requestId = UUID.randomUUID();
        UUID definitionId = UUID.randomUUID();
        assertThrows(NullPointerException.class, () -> new DebugBehaviorRequest(requestId,
                DebugBehaviorRequest.Action.BIND_HELD, definitionId, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequest(requestId,
                DebugBehaviorRequest.Action.PREPARE, definitionId, null, UUID.randomUUID(), null));
        assertThrows(NullPointerException.class, () -> new DebugBehaviorResult(requestId, true, "Ready", "runtime", null));
        String missingWorld = "{\"requestId\":\"" + requestId + "\",\"action\":\"BIND_HELD\",\"definitionId\":\"" + definitionId + "\"}";
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest(missingWorld.getBytes(StandardCharsets.UTF_8)));
    }

    @Test void applyRequiresCompilationInventoryAndOtherActionsCannotCarryIt() {
        UUID definitionId = UUID.randomUUID();
        var definition = new DebugBehaviorDefinition(definitionId, "Behavior", DebugBehaviorDefinition.Kind.ITEM,
                "class Behavior {}", "Behavior", "bundle", "runtime");
        assertThrows(NullPointerException.class, () -> new DebugBehaviorRequest(UUID.randomUUID(),
                DebugBehaviorRequest.Action.APPLY, definitionId, definition, UUID.randomUUID(), null));
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequest(UUID.randomUUID(),
                DebugBehaviorRequest.Action.APPLY, definitionId, definition, UUID.randomUUID(), " "));
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequest(UUID.randomUUID(),
                DebugBehaviorRequest.Action.PREPARE, definitionId, null, null, "inventory"));
    }

    @Test void rejectsOversizeMalformedAndIncompleteMessages() {
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest(new byte[DebugBehaviorCodec.MAX_REQUEST_BYTES + 1]));
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest(new byte[] {(byte) 0xc3, 0x28}));
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest("{}".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest("null".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class, () -> DebugBehaviorCodec.decodeRequest(
                ("{\"requestId\":\"" + UUID.randomUUID() + "\",\"action\":\"UNKNOWN\"}").getBytes(StandardCharsets.UTF_8)));
        ByteBuffer frame = ByteBuffer.allocate(4).putInt(DebugBehaviorCodec.MAX_REQUEST_BYTES + 1).flip();
        assertThrows(IllegalArgumentException.class, () -> new DebugBehaviorRequestMessage().read(new ByteBufferInputStream(frame)));
    }

    @Test @Timeout(10) void endpointBindingsDispatchRequestAndResult() throws Exception {
        assertEquals(26, CompanionProtocol.DEBUG_BEHAVIOR_REQUEST);
        assertEquals(27, CompanionProtocol.DEBUG_BEHAVIOR_RESULT);
        var request = new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.PREPARE, null, null, null, null);
        var result = new DebugBehaviorResult(request.requestId(), true, "Ready", "runtime", UUID.randomUUID());
        try (Server companion = new Server(); Client mod = new Client()) {
            ProtocolBindings.registerCompanion(companion.getMessageProcessor());
            ProtocolBindings.registerMod(mod.getMessageProcessor());
            CompletableFuture<DebugBehaviorRequest> receivedRequest = new CompletableFuture<>();
            CompletableFuture<DebugBehaviorResult> receivedResult = new CompletableFuture<>();
            mod.getMessageBus().listenAlways(DebugBehaviorRequestMessage.class, message -> {
                receivedRequest.complete(message.request());
                mod.getMessageProcessor().enqueueMessage(new DebugBehaviorResultMessage(result));
            });
            companion.getMessageBus().listenAlways(DebugBehaviorResultMessage.class,
                    message -> receivedResult.complete(message.result()));
            companion.bind(new InetSocketAddress("127.0.0.1", 0));
            assertTrue(mod.connect(companion.getLocalAddress()));
            companion.getMessageProcessor().enqueueMessage(new DebugBehaviorRequestMessage(request));
            assertEquals(request, receivedRequest.get(5, TimeUnit.SECONDS));
            assertEquals(result, receivedResult.get(5, TimeUnit.SECONDS));
        }
    }

    private static ByteBufferInputStream input(ByteBufferOutputStream output) {
        return new ByteBufferInputStream(output.getBuffer().duplicate().flip());
    }
}
