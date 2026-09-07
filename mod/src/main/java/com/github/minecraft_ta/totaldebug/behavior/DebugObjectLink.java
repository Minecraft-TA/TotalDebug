package com.github.minecraft_ta.totaldebug.behavior;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Objects;
import java.util.UUID;

/** The definition link and persistent state of one item stack or block entity. */
public final class DebugObjectLink {
    private static final String KEY = "total_debug_behavior";
    private final UUID definitionId;
    private final CompoundTag state;

    public DebugObjectLink(UUID definitionId) {
        this(definitionId, new CompoundTag());
    }

    private DebugObjectLink(UUID definitionId, CompoundTag state) {
        this.definitionId = definitionId;
        this.state = state;
    }

    public UUID definitionId() {
        return this.definitionId;
    }

    public CompoundTag state() {
        return this.state;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        if (this.definitionId != null) tag.putUUID("definition", this.definitionId);
        tag.put("state", this.state.copy());
        return tag;
    }

    public static DebugObjectLink load(CompoundTag tag) {
        return new DebugObjectLink(tag.hasUUID("definition") ? tag.getUUID("definition") : null,
                tag.getCompound("state").copy());
    }

    public static DebugObjectLink read(ItemStack stack) {
        return load(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY));
    }

    public static void bind(ItemStack stack, UUID definitionId) {
        new DebugObjectLink(Objects.requireNonNull(definitionId, "definitionId")).write(stack);
    }

    public void write(ItemStack stack) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(KEY, save()));
    }

    /** Preserve state without undoing a callback that consumed the stack or changed its binding. */
    void writeAfterCallback(ItemStack stack) {
        if (!stack.isEmpty() && Objects.equals(this.definitionId, read(stack).definitionId())) write(stack);
    }
}
