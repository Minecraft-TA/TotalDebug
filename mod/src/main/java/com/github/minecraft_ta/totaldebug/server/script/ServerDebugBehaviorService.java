package com.github.minecraft_ta.totaldebug.server.script;

import com.github.minecraft_ta.totaldebug.behavior.DebugBehaviorSavedData;
import com.github.minecraft_ta.totaldebug.behavior.DebugBlockEntity;
import com.github.minecraft_ta.totaldebug.behavior.DebugItem;
import com.github.minecraft_ta.totaldebug.behavior.DebugObjectLink;
import com.github.minecraft_ta.totaldebug.behavior.DebugObjects;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorResult;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Permission checked authoring commands. Installed code belongs to the world, not this player session. */
public final class ServerDebugBehaviorService {
    public static String rejectionReason(ServerPlayer player) {
        var policy = new ServerScriptPolicy(TotalDebugConfig.SERVER.enableScripts.get(),
                TotalDebugConfig.SERVER.enableScriptsOnlyForOp.get());
        return policy.evaluate(player.hasPermissions(player.server.getOperatorUserPermissionLevel())).rejectionReason();
    }

    public DebugBehaviorResult handle(ServerPlayer player, DebugBehaviorRequest request) {
        DebugBehaviorSavedData.requireServerThread(player.serverLevel());
        String rejection = rejectionReason(player);
        if (!rejection.isEmpty()) return new DebugBehaviorResult(request.requestId(), false, rejection, "", null);
        String identity = "";
        java.util.UUID worldSession = null;
        try {
            var data = DebugBehaviorSavedData.get(player.serverLevel());
            data.requireAvailable();
            identity = data.runtimeIdentity();
            worldSession = data.worldSessionId();
            if (request.action() != DebugBehaviorRequest.Action.PREPARE) data.requireWorldSession(request.worldSessionId());
            String message = switch (request.action()) {
                case PREPARE -> data.behavior(request.definitionId()) == null
                        ? data.failure(request.definitionId()) : "Behavior is installed. Apply replaces it for every linked object.";
                case APPLY -> {
                    data.apply(request.definition());
                    yield "Applied " + request.definition().name() + " to all linked objects.";
                }
                case BIND_HELD -> {
                    requireInstalled(data, request);
                    bindHeld(player.getMainHandItem(), request.definitionId(), data.definition(request.definitionId()).kind());
                    player.getInventory().setChanged();
                    player.inventoryMenu.broadcastChanges();
                    yield "Bound the held debug object to " + data.definition(request.definitionId()).name() + ".";
                }
                case BIND_TARGETED_BLOCK -> {
                    requireInstalled(data, request);
                    if (data.definition(request.definitionId()).kind() != DebugBehaviorDefinition.Kind.BLOCK) {
                        throw new IllegalArgumentException("Select a block behavior to bind a debug block");
                    }
                    HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
                    if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK
                            || !player.canInteractWithBlock(blockHit.getBlockPos(), 0.0)
                            || !player.serverLevel().hasChunkAt(blockHit.getBlockPos())
                            || !(player.serverLevel().getBlockEntity(blockHit.getBlockPos()) instanceof DebugBlockEntity block)) {
                        throw new IllegalArgumentException("Look at a loaded debug block within reach to bind it");
                    }
                    block.bind(request.definitionId());
                    yield "Bound the targeted debug block to " + data.definition(request.definitionId()).name() + ".";
                }
            };
            return new DebugBehaviorResult(request.requestId(), true, message, identity, worldSession);
        } catch (Exception | LinkageError exception) {
            String message = exception.getMessage();
            if (message != null && message.length() > 8000) message = message.substring(0, 8000);
            return new DebugBehaviorResult(request.requestId(), false,
                    message == null ? exception.getClass().getSimpleName() : message, identity, worldSession);
        }
    }

    private static void requireInstalled(DebugBehaviorSavedData data, DebugBehaviorRequest request) {
        if (data.behavior(request.definitionId()) == null) throw new IllegalArgumentException(data.failure(request.definitionId()));
    }

    static void bindHeld(ItemStack stack, java.util.UUID definitionId, DebugBehaviorDefinition.Kind kind) {
        boolean valid = kind == DebugBehaviorDefinition.Kind.ITEM ? stack.getItem() instanceof DebugItem
                : stack.getItem() instanceof BlockItem item && item.getBlock() == DebugObjects.DEBUG_BLOCK.get();
        if (stack.isEmpty() || !valid) {
            throw new IllegalArgumentException(kind == DebugBehaviorDefinition.Kind.ITEM
                    ? "Hold a Debug Item in your main hand to bind this item behavior"
                    : "Hold a Debug Block in your main hand to bind this block behavior");
        }
        DebugObjectLink.bind(stack, definitionId);
    }
}
