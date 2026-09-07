package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.evaluation.CompiledClassBundle;
import com.github.minecraft_ta.totaldebug.evaluation.ScriptClassLoader;
import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.io.IOException;
import java.lang.reflect.Modifier;

/** Validated once before a definition replaces its working installation. Dispatch uses ordinary calls. */
public final class InstalledBehavior {
    private final DebugBehavior behavior;
    private final Kind kind;
    private final boolean hasTick;

    private InstalledBehavior(DebugBehavior behavior, Kind kind, boolean hasTick) {
        this.behavior = behavior;
        this.kind = kind;
        this.hasTick = hasTick;
    }

    public static InstalledBehavior load(String entryClass, String encodedBundle) throws IOException, ReflectiveOperationException {
        var definitions = CompiledClassBundle.decode(encodedBundle);
        if (!definitions.containsKey(entryClass)) {
            throw new IllegalArgumentException("Behavior entry class is absent from the compiled bundle: " + entryClass);
        }
        var loader = new ScriptClassLoader(DebugBehavior.class.getClassLoader(), definitions);
        var type = loader.loadClass(entryClass);
        if (type.getClassLoader() != loader) {
            throw new IllegalArgumentException("Behavior entry class conflicts with a runtime class: " + entryClass);
        }
        if (!Modifier.isPublic(type.getModifiers()) || Modifier.isAbstract(type.getModifiers())) {
            throw new IllegalArgumentException("Behavior must be a public concrete class");
        }
        Kind kind;
        boolean hasTick;
        boolean hasInteraction;
        if (DebugItemBehavior.class.isAssignableFrom(type)) {
            kind = Kind.ITEM;
            hasTick = overrides(type, DebugItemBehavior.class, "inventoryTick", ItemStack.class, Level.class,
                    Entity.class, int.class, boolean.class, CompoundTag.class);
            hasInteraction = overrides(type, DebugItemBehavior.class, "use", Level.class, Player.class,
                    InteractionHand.class, CompoundTag.class)
                    | overrides(type, DebugItemBehavior.class, "useOn", UseOnContext.class, CompoundTag.class);
        } else if (DebugBlockBehavior.class.isAssignableFrom(type)) {
            kind = Kind.BLOCK;
            hasTick = overrides(type, DebugBlockBehavior.class, "tick", Level.class, BlockPos.class,
                    BlockState.class, DebugBlockEntity.class, CompoundTag.class);
            hasInteraction = overrides(type, DebugBlockBehavior.class, "useWithoutItem", BlockState.class,
                    Level.class, BlockPos.class, Player.class, BlockHitResult.class, CompoundTag.class)
                    | overrides(type, DebugBlockBehavior.class, "useItemOn", ItemStack.class, BlockState.class,
                    Level.class, BlockPos.class, Player.class, InteractionHand.class, BlockHitResult.class, CompoundTag.class);
        } else {
            throw new IllegalArgumentException("Behavior must extend DebugItemBehavior or DebugBlockBehavior");
        }
        if (!hasTick && !hasInteraction) {
            throw new IllegalArgumentException("Behavior must override at least one native hook");
        }
        // Resolve every bundled class now, so invalid helper classes reject this installation too.
        for (String name : definitions.keySet()) {
            if (loader.loadClass(name).getClassLoader() != loader) {
                throw new IllegalArgumentException("Bundled behavior class conflicts with a runtime class: " + name);
            }
        }
        return new InstalledBehavior((DebugBehavior) type.getConstructor().newInstance(), kind, hasTick);
    }

    private static boolean overrides(Class<?> type, Class<?> base, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        return type.getMethod(name, parameters).getDeclaringClass() != base;
    }

    static void rethrowFatal(Throwable failure) {
        if (failure instanceof VirtualMachineError fatal) throw fatal;
        if (failure instanceof ThreadDeath death) throw death;
    }

    public Kind kind() {
        return this.kind;
    }

    public boolean hasItemTick() {
        return this.kind == Kind.ITEM && this.hasTick;
    }

    public boolean hasBlockTick() {
        return this.kind == Kind.BLOCK && this.hasTick;
    }

    public DebugItemBehavior item() {
        return (DebugItemBehavior) this.behavior;
    }

    public DebugBlockBehavior block() {
        return (DebugBlockBehavior) this.behavior;
    }
}
