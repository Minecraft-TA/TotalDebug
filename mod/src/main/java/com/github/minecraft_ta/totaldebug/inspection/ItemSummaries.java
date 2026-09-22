package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.inspection.rules.StackState;
import com.mojang.serialization.Codec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.TreeMap;

/** Display text and comparison keys for item stacks and their components. */
public final class ItemSummaries {
    private ItemSummaries() {
    }

    public static String itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static String name(ItemStack stack) {
        return stack.getHoverName().getString();
    }

    /** {@code Iron Ingot ×64}, or {@code Empty}. */
    public static String describe(ItemStack stack) {
        return stack.isEmpty() ? "Empty" : name(stack) + " ×" + stack.getCount();
    }

    public static StackState state(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) {
            return StackState.EMPTY;
        }
        return new StackState(itemId(stack.getItem()), name(stack), stack.getCount(), stack.getMaxStackSize(),
                componentsKey(stack, registries));
    }

    /** Empty when the stack has its item's default components; otherwise a digest of its component patch. */
    public static String componentsKey(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.getComponentsPatch().isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(";");
        patch(stack, registries).forEach((type, value) -> joiner.add(type + "=" + value.orElse("<removed>")));
        return Digests.sha1(joiner.toString());
    }

    /** {@code minecraft:iron_ingot×64}, with a components digest when the stack differs from its defaults. */
    public static String canonical(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) {
            return "empty";
        }
        String key = componentsKey(stack, registries);
        return itemId(stack.getItem()) + "×" + stack.getCount() + (key.isEmpty() ? "" : "#" + key);
    }

    /** The stack's component patch as type id to value text; an empty value means the component is removed. */
    public static Map<String, Optional<String>> patch(ItemStack stack, HolderLookup.Provider registries) {
        Map<String, Optional<String>> patch = new TreeMap<>();
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : stack.getComponentsPatch().entrySet()) {
            DataComponentType<?> type = entry.getKey();
            patch.put(typeId(type), entry.getValue().map(value -> valueText(type, value, registries)));
        }
        return patch;
    }

    public static Map<String, String> defaults(Item item, HolderLookup.Provider registries) {
        Map<String, String> defaults = new TreeMap<>();
        DataComponentMap components = item.components();
        for (TypedDataComponent<?> component : components) {
            defaults.put(typeId(component.type()), valueText(component.type(), component.value(), registries));
        }
        return defaults;
    }

    public static String typeId(DataComponentType<?> type) {
        return String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type));
    }

    /** The value encoded with the component's codec as SNBT; transient components use their string form. */
    @SuppressWarnings("unchecked")
    public static String valueText(DataComponentType<?> type, Object value, HolderLookup.Provider registries) {
        Codec<Object> codec = (Codec<Object>) type.codec();
        if (codec == null) {
            return String.valueOf(value);
        }
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return codec.encodeStart(ops, value).result().map(Tag::toString).orElseGet(() -> String.valueOf(value));
    }
}
