# Programmable debug items and blocks

Create a script in Companion and choose **Debug item behavior** or **Debug block behavior**. The editor creates a Java class extending `DebugItemBehavior` or `DebugBlockBehavior` and saves it as a `.tdbehavior` file with a stable definition UUID.

Join a world, edit the Java source, then press **Apply**. Companion compiles the source and asks the server to install its class bundle. A successful Apply replaces the definition for every linked object. A compiler error or rejected installation leaves the previous definition running. Autosaving source does not install it.

The current authoring workflow supports the integrated server. Dedicated-server authoring requires that server's class sources in Companion; source transfer is not implemented. The native objects and world persistence run on the logical server.

Server scripts are disabled by default. The world's `serverconfig/total_debug-server.toml` uses `[scripts] enableScripts = true` to enable them. The existing `enableScriptsOnlyForOp` setting controls who may Apply and Bind.

Use `/give @s total_debug:debug_item` or `/give @s total_debug:debug_block` to obtain an object. Both item types are nonstackable. Hold the object in the main hand, select its behavior in Companion, and press **Bind held**. Each stack can refer to a different definition. For block behavior, either bind the block item before placing it or look at a placed Debug Block and use **Bind targeted block**. The server checks reach and resolves the target itself.

Binding selects the last successfully applied definition. Binding again starts that object's state empty. Replacing a definition through Apply keeps each linked object's state.

Apply and Bind are tied to the server world that accepted the operation. Switching worlds during compilation rejects the installation. The game client also checks that the compiled bundle came from its current runtime inventory.

## Native hooks

Override the methods the script needs. Use `@Override` so Java reports a misspelled method or incorrect signature. A behavior must implement at least one hook. There is no tick checkbox or separate interval scheduler.

Item behavior methods are:

```java
InteractionResultHolder<ItemStack> use(Level level, Player player,
        InteractionHand hand, CompoundTag state)
InteractionResult useOn(UseOnContext context, CompoundTag state)
void inventoryTick(ItemStack stack, Level level, Entity entity,
        int slot, boolean selected, CompoundTag state)
```

Block behavior methods are:

```java
InteractionResult useWithoutItem(BlockState block, Level level, BlockPos pos,
        Player player, BlockHitResult hit, CompoundTag state)
ItemInteractionResult useItemOn(ItemStack stack, BlockState block, Level level,
        BlockPos pos, Player player, InteractionHand hand,
        BlockHitResult hit, CompoundTag state)
void tick(Level level, BlockPos pos, BlockState block,
        DebugBlockEntity blockEntity, CompoundTag state)
```

The bridge preserves the native interaction result, including the returned stack from item `use`. An absent interaction method passes control through Minecraft's normal routing. Hooks run on the Minecraft server thread. Minecraft determines when an inventory item ticks and when a block entity is loaded, eligible to tick, unloaded, or removed. Applying a tick hook to an already loaded block takes effect through its existing native ticker.

Each installation has one Java behavior instance shared by all its linked objects. Put persistent object data in the supplied `state`, for example `state.putInt("uses", state.getInt("uses") + 1)`. Java fields belong to that installation and reset on Apply or world reload. They are not persistent object state. Keep hook work short because it runs during normal server interaction and ticking.

## World saves and failures

The overworld's `data/total_debug_behaviors.dat` owns definitions across dimensions. It stores source, entry class, compiled class bundle, and server runtime identity. Item links and state use item custom data; block entities save their own links and state. Disconnecting Companion or the authoring player does not remove installed definitions.

World load restores compatible code once. Runtime identity includes the ordered runtime class contents, module names, Java runtime version, and behavior API revision, without cache paths. Changed or incompatible code stays disabled and reports that the script must be recompiled and applied again. The saved source remains available in the world data, and Companion keeps the editable `.tdbehavior` file in its profile scripts directory.

A callback exception disables its shared definition, reports the failure in the game log, and preserves the saved source and object state. Open that definition and Apply a corrected version to resume. Earlier world mutations from the callback are not rolled back. Server script configuration and operator restrictions govern Apply and Bind; disabling server scripts also prevents installed callbacks and saved class initialization.

Apply requests are limited to 4 MiB. The shared compiler limits generated classes to 1 MiB. A world stores at most 256 definitions and 32 MiB of source and compiled bundles. Failed or interrupted transfers report a failure. If an acknowledgement is lost after installation, the editor cannot confirm the outcome; applying again replaces the same definition UUID.

Textures currently use fixed registered models. Texture replacement is a separate follow-up; behavior scripts do not register arbitrary new item or block types.
