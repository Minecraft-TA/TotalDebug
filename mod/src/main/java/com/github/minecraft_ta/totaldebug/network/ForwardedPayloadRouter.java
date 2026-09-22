package com.github.minecraft_ta.totaldebug.network;

import com.github.minecraft_ta.totaldebug.TotalDebug;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Dispatches forwarded payloads to the one consumer registered for their message id. */
public final class ForwardedPayloadRouter implements Consumer<ForwardedCompanionPayload> {
    private final Map<ResourceLocation, Consumer<ForwardedCompanionPayload>> routes = new ConcurrentHashMap<>();

    public ForwardedPayloadRouter register(ResourceLocation messageId, Consumer<ForwardedCompanionPayload> consumer) {
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(consumer, "consumer");
        if (this.routes.putIfAbsent(messageId, consumer) != null) {
            throw new IllegalStateException("A forwarded payload consumer is already registered for " + messageId);
        }
        return this;
    }

    @Override
    public void accept(ForwardedCompanionPayload payload) {
        Consumer<ForwardedCompanionPayload> consumer = this.routes.get(payload.messageId());
        if (consumer == null) {
            TotalDebug.LOGGER.warn("Discarding forwarded companion message with unknown id {}", payload.messageId());
            return;
        }
        consumer.accept(payload);
    }
}
