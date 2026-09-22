package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.Optional;

/** Converts stacks without a world location to and from subject references. */
public final class DetachedStacks {
    private DetachedStacks() {
    }

    /**
     * A detached reference carrying the stack's component patch, or the item type when the patch is too large to
     * carry in a reference.
     */
    public static SubjectRef reference(ItemStack stack, HolderLookup.Provider registries) {
        String itemId = ItemSummaries.itemId(stack.getItem());
        int count = Math.clamp(stack.getCount(), 1, 1_000_000);
        String snbt = "";
        DataComponentPatch patch = stack.getComponentsPatch();
        if (!patch.isEmpty()) {
            Optional<Tag> encoded = DataComponentPatch.CODEC
                    .encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), patch)
                    .result();
            if (encoded.isEmpty()) {
                return new SubjectRef.ItemType(itemId);
            }
            snbt = encoded.orElseThrow().toString();
        }
        try {
            return SubjectRef.DetachedStack.of(itemId, count, snbt);
        } catch (IllegalArgumentException tooLarge) {
            return new SubjectRef.ItemType(itemId);
        }
    }

    /** Rebuilds the stack a detached reference describes. */
    public static ItemStack stack(SubjectRef.DetachedStack reference, HolderLookup.Provider registries) {
        Holder<Item> item = BuiltInRegistries.ITEM.getHolder(ResourceLocation.parse(reference.itemId()))
                .orElseThrow(() -> new IllegalArgumentException("Unknown item " + reference.itemId()));
        DataComponentPatch patch = DataComponentPatch.EMPTY;
        String snbt = reference.componentsSnbt();
        if (!snbt.isEmpty()) {
            CompoundTag tag;
            try {
                tag = TagParser.parseTag(snbt);
            } catch (CommandSyntaxException exception) {
                throw new IllegalArgumentException("Invalid stack components: " + exception.getMessage(), exception);
            }
            patch = DataComponentPatch.CODEC
                    .parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
                    .getOrThrow(message -> new IllegalArgumentException("Invalid stack components: " + message));
        }
        return new ItemStack(item, reference.count(), patch);
    }
}
