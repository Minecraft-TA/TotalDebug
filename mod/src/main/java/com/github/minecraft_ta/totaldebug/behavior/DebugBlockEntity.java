package com.github.minecraft_ta.totaldebug.behavior;

import com.github.minecraft_ta.totaldebug.protocol.behavior.DebugBehaviorDefinition.Kind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public final class DebugBlockEntity extends BlockEntity {
    private DebugObjectLink link = new DebugObjectLink(null);

    public DebugBlockEntity(BlockPos pos, BlockState state) {
        super(DebugObjects.DEBUG_BLOCK_ENTITY.get(), pos, state);
    }

    public DebugObjectLink link() {
        return this.link;
    }

    public void bind(UUID definitionId) {
        if (this.level instanceof ServerLevel serverLevel) DebugBehaviorSavedData.requireServerThread(serverLevel);
        this.link = new DebugObjectLink(definitionId);
        setChanged();
    }

    void setLink(DebugObjectLink link) {
        this.link = DebugObjectLink.load(link.save());
        setChanged();
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.link = DebugObjectLink.load(tag.getCompound("behavior"));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("behavior", this.link.save());
    }

    InstalledBehavior behavior(ServerLevel level) {
        DebugBehaviorSavedData.requireServerThread(level);
        if (isRemoved() || this.link.definitionId() == null) return null;
        var behavior = DebugBehaviorSavedData.get(level).behavior(this.link.definitionId());
        return behavior != null && behavior.kind() == Kind.BLOCK ? behavior : null;
    }

    static void tick(Level level, BlockPos pos, BlockState state, DebugBlockEntity blockEntity) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        var behavior = blockEntity.behavior(serverLevel);
        if (behavior == null || !behavior.hasBlockTick()) return;
        var link = blockEntity.link;
        try {
            behavior.block().tick(level, pos, state, blockEntity, link.state());
        } catch (Throwable failure) {
            InstalledBehavior.rethrowFatal(failure);
            DebugBehaviorSavedData.get(serverLevel).disable(link.definitionId(), failure);
        } finally {
            blockEntity.setChanged();
        }
    }
}
