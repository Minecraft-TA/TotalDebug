package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.Identity;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import java.util.List;

/** Builds the inspection header for each kind of resolved subject. */
final class Identities {
    private Identities() {
    }

    static Identity of(ResolvedSubject subject, boolean constructEntities) {
        return switch (subject) {
            case ResolvedSubject.Block block -> block(block, "");
            case ResolvedSubject.Face face -> block(face.block(), " · " + Locations.sideName(face.side()) + " face");
            case ResolvedSubject.Stack stack -> {
                ItemStack item = stack.stack();
                String title = item.isEmpty() ? "Empty slot" : ItemSummaries.describe(item);
                List<Link> code = item.isEmpty()
                        ? List.of()
                        : ClassLinks.item(item, stack.level(), constructEntities);
                yield new Identity(title, item.isEmpty() ? "" : ItemSummaries.itemId(item.getItem()),
                        stack.location(), code);
            }
            case ResolvedSubject.EntitySubject entitySubject -> {
                Entity entity = entitySubject.entity();
                yield new Identity(entity.getName().getString(),
                        BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
                        Locations.describe(entity.level(), entity.blockPosition()), ClassLinks.entity(entity));
            }
            case ResolvedSubject.ItemType type -> {
                ItemStack stack = type.item().getDefaultInstance();
                yield new Identity(stack.getHoverName().getString(), type.ref().itemId(), "",
                        ClassLinks.item(stack, type.level(), constructEntities));
            }
            case ResolvedSubject.Recipe recipe -> {
                Recipe<?> value = recipe.holder().value();
                yield new Identity(recipe.ref().recipeId(),
                        String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(value.getType())), "",
                        List.of(ClassLinks.code("Recipe", value.getClass()),
                                ClassLinks.code("Serializer", value.getSerializer().getClass())));
            }
            case ResolvedSubject.Tag tag -> new Identity(tag.ref().tagId(), tag.ref().registryId(), "", List.of());
            default -> throw new IllegalArgumentException("Unsupported subject " + subject.getClass().getName());
        };
    }

    private static Identity block(ResolvedSubject.Block block, String suffix) {
        return new Identity(block.state().getBlock().getName().getString() + suffix,
                BuiltInRegistries.BLOCK.getKey(block.state().getBlock()).toString(),
                Locations.describe(block.level(), block.pos()),
                ClassLinks.block(block.state(), block.blockEntity()));
    }
}
