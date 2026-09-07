package com.github.minecraft_ta.totaldebug.gametest;

import com.github.minecraft_ta.totaldebug.behavior.DebugBehaviorSavedData;
import com.github.minecraft_ta.totaldebug.behavior.DebugBlockEntity;
import com.github.minecraft_ta.totaldebug.behavior.DebugObjectLink;
import com.github.minecraft_ta.totaldebug.behavior.DebugObjects;
import com.github.minecraft_ta.totaldebug.config.TotalDebugConfig;
import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorRequest;
import com.github.minecraft_ta.totaldebug.server.script.ServerDebugBehaviorService;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@PrefixGameTestTemplate(false)
public final class NativeBehaviorGameTests {
    @BeforeBatch(batch = "defaultBatch")
    public static void enableBehaviorFixtures(ServerLevel level) {
        // This test mod is loaded only in the isolated GameTest world.
        TotalDebugConfig.SERVER.enableScripts.set(true);
    }

    @GameTest(templateNamespace = "total_debug_tests", template = "empty", timeoutTicks = 100)
    public static void itemCallbacksCopiesAndPersistence(GameTestHelper helper) throws Exception {
        var data = DebugBehaviorSavedData.get(helper.getLevel());
        UUID id = definitionId("itemCallbacksCopiesAndPersistence");
        install(data, id, "ItemProbe", DebugBehaviorDefinition.Kind.ITEM);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var stack = new ItemStack(DebugObjects.DEBUG_ITEM.get());
        helper.assertValueEqual(stack.getMaxStackSize(), 1, "debug item stack limit");
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString("unrelated", "preserved"));
        DebugObjectLink.bind(stack, id);
        var copy = stack.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var useResult = stack.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertValueEqual(useResult.getResult(), InteractionResult.CONSUME, "native item use result");
        helper.assertTrue(useResult.getObject() == stack, "Item use must retain the script's returned stack");
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit(helper.absolutePos(new BlockPos(1, 1, 1))));
        helper.assertValueEqual(DebugObjects.DEBUG_ITEM.get().useOn(context), InteractionResult.FAIL, "native item useOn result");
        DebugObjects.DEBUG_ITEM.get().inventoryTick(stack, helper.getLevel(), player, 0, true);
        var state = DebugObjectLink.read(stack).state();
        helper.assertValueEqual(state.getInt("uses"), 1, "item use state");
        helper.assertValueEqual(state.getInt("useOn"), 1, "item useOn state");
        helper.assertValueEqual(state.getInt("ticks"), 1, "item inventory tick state");
        helper.assertTrue(state.getBoolean("selected"), "Native selected context must reach the hook");
        helper.assertTrue(DebugObjectLink.read(copy).state().isEmpty(), "Item copies must have independent state");
        helper.assertValueEqual(stack.get(DataComponents.CUSTOM_DATA).copyTag().getString("unrelated"), "preserved", "unrelated custom data");

        var saved = stack.save(helper.getLevel().registryAccess());
        var restored = ItemStack.parseOptional(helper.getLevel().registryAccess(), (CompoundTag) saved);
        helper.assertValueEqual(DebugObjectLink.read(restored).definitionId(), id, "saved item definition");
        helper.assertValueEqual(DebugObjectLink.read(restored).state(), state, "saved item state");
        var consuming = DebugObjectLink.read(stack);
        consuming.state().putBoolean("consume", true);
        consuming.write(stack);
        DebugObjects.DEBUG_ITEM.get().useOn(context);
        helper.assertTrue(stack.isEmpty(), "Persisting callback state must not resurrect a consumed stack");
        helper.succeed();
    }

    @GameTest(templateNamespace = "total_debug_tests", template = "empty", timeoutTicks = 100)
    public static void blockPlacementCallbacksAndPersistence(GameTestHelper helper) throws Exception {
        var data = DebugBehaviorSavedData.get(helper.getLevel());
        UUID id = definitionId("blockPlacementCallbacksAndPersistence");
        install(data, id, "BlockProbe", DebugBehaviorDefinition.Kind.BLOCK);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var stack = new ItemStack(DebugObjects.DEBUG_BLOCK_ITEM.get());
        DebugObjectLink.bind(stack, id);
        var link = DebugObjectLink.read(stack);
        link.state().putInt("placed", 7);
        link.write(stack);
        var spare = stack.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos relative = new BlockPos(2, 2, 2);
        helper.setBlock(relative.below(), Blocks.STONE);
        BlockPos pos = helper.absolutePos(relative);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit(pos.below()));
        helper.assertTrue(DebugObjects.DEBUG_BLOCK_ITEM.get().useOn(context).consumesAction(), "Bound block item must place normally");
        helper.assertTrue(stack.isEmpty(), "Survival placement must consume the block item");
        helper.assertBlockPresent(DebugObjects.DEBUG_BLOCK.get(), relative);
        DebugBlockEntity blockEntity = helper.getBlockEntity(relative);
        helper.assertValueEqual(blockEntity.link().definitionId(), id, "placed block definition");
        helper.assertValueEqual(blockEntity.link().state().getInt("placed"), 7, "placement state transfer");
        var blockState = helper.getLevel().getBlockState(pos);
        var hit = hit(pos);
        helper.assertValueEqual(blockState.useWithoutItem(helper.getLevel(), player, hit), InteractionResult.CONSUME,
                "native block empty-hand interaction result");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        helper.assertValueEqual(blockState.useItemOn(player.getMainHandItem(), helper.getLevel(), player, InteractionHand.MAIN_HAND, hit),
                ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION, "native block item interaction result");
        helper.assertValueEqual(blockEntity.link().state().getInt("uses"), 1, "block use state");
        helper.assertValueEqual(blockEntity.link().state().getInt("useItemOn"), 1, "block item use state");
        helper.assertValueEqual(DebugObjectLink.read(spare).state().getInt("uses"), 0, "placed object and spare stack independent state");

        var saved = blockEntity.saveWithFullMetadata(helper.getLevel().registryAccess());
        helper.getLevel().removeBlockEntity(pos);
        helper.assertTrue(blockEntity.isRemoved(), "Native removal must mark the old block entity removed");
        var restored = new DebugBlockEntity(pos, blockState);
        restored.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.getLevel().setBlockEntity(restored);
        helper.assertValueEqual(restored.link().definitionId(), id, "restored block definition");
        helper.assertValueEqual(restored.link().state(), blockEntity.link().state(), "restored block state");
        helper.succeed();
    }

    @GameTest(templateNamespace = "total_debug_tests", template = "empty", timeoutTicks = 100)
    public static void replacementUsesNativeTickingAndRemoval(GameTestHelper helper) throws Exception {
        var data = DebugBehaviorSavedData.get(helper.getLevel());
        UUID id = definitionId("replacementUsesNativeTickingAndRemoval");
        install(data, id, "BlockProbe", DebugBehaviorDefinition.Kind.BLOCK);
        var firstPos = new BlockPos(1, 1, 1);
        var secondPos = new BlockPos(3, 1, 1);
        helper.setBlock(firstPos, DebugObjects.DEBUG_BLOCK.get());
        helper.setBlock(secondPos, DebugObjects.DEBUG_BLOCK.get());
        DebugBlockEntity first = helper.getBlockEntity(firstPos);
        DebugBlockEntity second = helper.getBlockEntity(secondPos);
        first.bind(id);
        second.bind(id);
        second.link().state().putInt("ticks", 100);
        helper.runAfterDelay(3, () -> {
            helper.assertValueEqual(first.link().state().getInt("ticks"), 0, "absent native tick hook");
            applyUnchecked(data, id, "BlockTickProbe", DebugBehaviorDefinition.Kind.BLOCK);
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(first.link().state().getInt("ticks") > 0, "Apply must enable ticks on an existing block entity");
                helper.assertValueEqual(second.link().state().getInt("ticks") - first.link().state().getInt("ticks"), 100,
                        "linked block entities retain independent state during replacement");
                int removedTicks = first.link().state().getInt("ticks");
                helper.destroyBlock(firstPos);
                helper.assertTrue(first.isRemoved(), "Destroyed block entity must be removed");
                var ticker = DebugObjects.DEBUG_BLOCK.get().getTicker(helper.getLevel(), first.getBlockState(), DebugObjects.DEBUG_BLOCK_ENTITY.get());
                ticker.tick(helper.getLevel(), first.getBlockPos(), first.getBlockState(), first);
                helper.assertValueEqual(first.link().state().getInt("ticks"), removedTicks, "removed block entity dispatch guard");
                applyUnchecked(data, id, "BlockProbe", DebugBehaviorDefinition.Kind.BLOCK);
                int stoppedTicks = second.link().state().getInt("ticks");
                helper.runAfterDelay(3, () -> {
                    helper.assertValueEqual(first.link().state().getInt("ticks"), removedTicks, "removed block entity must stay unticked");
                    helper.assertValueEqual(second.link().state().getInt("ticks"), stoppedTicks, "replacement may remove a tick hook");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(templateNamespace = "total_debug_tests", template = "empty", timeoutTicks = 100)
    public static void callbackFailureDisablesSharedDefinitionAndSavesPartialState(GameTestHelper helper) throws Exception {
        var data = DebugBehaviorSavedData.get(helper.getLevel());
        UUID id = definitionId("callbackFailureDisablesSharedDefinitionAndSavesPartialState");
        install(data, id, "ItemProbe", DebugBehaviorDefinition.Kind.ITEM);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        var first = new ItemStack(DebugObjects.DEBUG_ITEM.get());
        DebugObjectLink.bind(first, id);
        var second = first.copy();
        var link = DebugObjectLink.read(first);
        link.state().putBoolean("throw", true);
        link.write(first);
        player.setItemInHand(InteractionHand.MAIN_HAND, first);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit(helper.absolutePos(new BlockPos(1, 1, 1))));
        helper.assertValueEqual(DebugObjects.DEBUG_ITEM.get().useOn(context), InteractionResult.PASS, "failed callback fallback");
        helper.assertValueEqual(DebugObjectLink.read(first).state().getInt("useOn"), 1, "partial state survives callback failure");
        helper.assertTrue(data.behavior(id) == null, "Failing callback must disable its shared definition");
        player.setItemInHand(InteractionHand.MAIN_HAND, second);
        DebugObjects.DEBUG_ITEM.get().inventoryTick(second, helper.getLevel(), player, 0, true);
        helper.assertTrue(DebugObjectLink.read(second).state().isEmpty(), "Disabled definition must stop other linked objects");
        helper.succeed();
    }

    private static BlockHitResult hit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
    }

    @GameTest(templateNamespace = "total_debug_tests", template = "empty", timeoutTicks = 100)
    public static void serverAuthoringBindsHeldItemAndRejectsStaleWorld(GameTestHelper helper) throws Exception {
        var player = helper.makeMockServerPlayerInLevel();
        var service = new ServerDebugBehaviorService();
        UUID id = definitionId("serverAuthoringBindsHeldItemAndRejectsStaleWorld");
        var prepareRequest = new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.PREPARE, id, null, null, null);
        TotalDebugConfig.SERVER.enableScripts.set(false);
        try {
            helper.assertFalse(service.handle(player, prepareRequest).success(), "Server authoring must obey the scripts enable policy");
        } finally {
            TotalDebugConfig.SERVER.enableScripts.set(true);
        }
        var prepared = service.handle(player, prepareRequest);
        helper.assertTrue(prepared.success(), "PREPARE must succeed for an allowed server player");
        var data = DebugBehaviorSavedData.get(helper.getLevel());
        var definition = definition(data, id, "ItemProbe", DebugBehaviorDefinition.Kind.ITEM);
        var applied = service.handle(player, new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.APPLY,
                id, definition, prepared.worldSessionId(), "gametest-precompiled-fixtures"));
        helper.assertTrue(applied.success(), "Server APPLY must install the prepared class bundle: " + applied.message());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DebugObjects.DEBUG_ITEM.get()));
        var stale = service.handle(player, new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.BIND_HELD,
                id, null, UUID.randomUUID(), null));
        helper.assertFalse(stale.success(), "An old world token must reject binding");
        helper.assertTrue(DebugObjectLink.read(player.getMainHandItem()).definitionId() == null, "Rejected bind must leave the held stack unbound");
        var bound = service.handle(player, new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.BIND_HELD,
                id, null, prepared.worldSessionId(), null));
        helper.assertTrue(bound.success(), "Server BIND_HELD must bind the actual held stack: " + bound.message());
        helper.assertValueEqual(DebugObjectLink.read(player.getMainHandItem()).definitionId(), id, "server-authorized held binding");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        helper.assertFalse(service.handle(player, new DebugBehaviorRequest(UUID.randomUUID(), DebugBehaviorRequest.Action.BIND_HELD,
                id, null, prepared.worldSessionId(), null)).success(), "Binding must reject a normal item");
        player.getServer().getPlayerList().remove(player);
        player.discard();
        helper.succeed();
    }

    private static UUID definitionId(String test) {
        return UUID.nameUUIDFromBytes(("total-debug-gametest:" + test).getBytes(StandardCharsets.UTF_8));
    }

    private static void applyUnchecked(DebugBehaviorSavedData data, UUID id, String fixture, DebugBehaviorDefinition.Kind kind) {
        try {
            install(data, id, fixture, kind);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot install behavior fixture " + fixture, failure);
        }
    }

    private static void install(DebugBehaviorSavedData data, UUID id, String fixture, DebugBehaviorDefinition.Kind kind) throws Exception {
        data.apply(definition(data, id, fixture, kind));
    }

    private static DebugBehaviorDefinition definition(DebugBehaviorSavedData data, UUID id, String fixture, DebugBehaviorDefinition.Kind kind) throws Exception {
        String entry = "behaviorfixtures." + fixture;
        byte[] bytes = resource("behavior-fixtures/behaviorfixtures/" + fixture + ".bin");
        String source = new String(resource("behavior-sources/behaviorfixtures/" + fixture + ".java"), StandardCharsets.UTF_8);
        return new DebugBehaviorDefinition(id, fixture, kind, source, entry,
                CompiledClassBundle.encode(Map.of(entry, bytes)), data.runtimeIdentity());
    }

    private static byte[] resource(String path) throws IOException {
        try (var input = NativeBehaviorGameTests.class.getClassLoader().getResourceAsStream(path)) {
            if (input == null) throw new IOException("Missing prepared GameTest fixture: " + path);
            return input.readAllBytes();
        }
    }
}
