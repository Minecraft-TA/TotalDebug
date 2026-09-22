package com.github.minecraft_ta.totaldebug.inspection;

import com.github.minecraft_ta.totaldebug.protocol.inspection.InspectionResult;
import com.github.minecraft_ta.totaldebug.protocol.inspection.Link;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Objects;
import java.util.Optional;

/**
 * Binds a subject reference to live objects without loading chunks or generating loot. A reference that cannot be
 * bound yields an explicit unavailable result.
 */
public final class SubjectResolver {
    private SubjectResolver() {
    }

    public sealed interface Resolution permits Resolved, Unavailable {
    }

    public record Resolved(ResolvedSubject subject) implements Resolution {
        public Resolved {
            Objects.requireNonNull(subject, "subject");
        }
    }

    public record Unavailable(InspectionResult result) implements Resolution {
        public Unavailable {
            Objects.requireNonNull(result, "result");
        }
    }

    public static Resolution resolve(SubjectRef reference, WorldAccess access) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(access, "access");
        return switch (reference) {
            case SubjectRef.Block block -> resolveBlock(block, access);
            case SubjectRef.Face face -> {
                Resolution block = resolveBlock(face.block(), access);
                yield block instanceof Resolved resolved
                        ? new Resolved(new ResolvedSubject.Face(face, (ResolvedSubject.Block) resolved.subject(),
                                Locations.direction(face.side())))
                        : block;
            }
            case SubjectRef.Entity entity -> {
                Entity live = access.entity(entity.uuid());
                yield live == null
                        ? unavailable("The entity is not loaded.")
                        : new Resolved(new ResolvedSubject.EntitySubject(entity, live));
            }
            case SubjectRef.StackRef stack -> resolveStack(stack, access);
            case SubjectRef.ItemType type -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(type.itemId()))
                    .<Resolution>map(item -> new Resolved(new ResolvedSubject.ItemType(type, item, access.player().level())))
                    .orElseGet(() -> unavailable("No item is registered as " + type.itemId() + "."));
            case SubjectRef.Recipe recipe -> {
                Optional<RecipeHolder<?>> holder = access.recipes().byKey(ResourceLocation.parse(recipe.recipeId()));
                yield holder.<Resolution>map(value -> new Resolved(new ResolvedSubject.Recipe(recipe, value,
                                access.player().level())))
                        .orElseGet(() -> unavailable("No recipe is loaded as " + recipe.recipeId() + "."));
            }
            case SubjectRef.Tag tag -> new Resolved(new ResolvedSubject.Tag(tag));
        };
    }

    private static Resolution resolveBlock(SubjectRef.Block reference, WorldAccess access) {
        Level level = access.level(Locations.dimension(reference.location()));
        if (level == null) {
            return unavailable("The dimension " + reference.location().dimension() + " is not available.");
        }
        BlockPos pos = Locations.pos(reference.location());
        if (level.isOutsideBuildHeight(pos)) {
            return unavailable("The position is outside the build height.");
        }
        if (!level.isLoaded(pos)) {
            return unavailable("The chunk at " + reference.location().coordinates()
                    + " is not loaded. Inspection does not load chunks.");
        }
        BlockState state = level.getBlockState(pos);
        BlockEntity blockEntity = level.getBlockEntity(pos);
        return new Resolved(new ResolvedSubject.Block(reference, level, pos, state, blockEntity));
    }

    private static Resolution resolveStack(SubjectRef.StackRef reference, WorldAccess access) {
        Player player = access.player();
        return switch (reference) {
            case SubjectRef.HandStack hand -> {
                InteractionHand interactionHand = hand.hand() == SubjectRef.Hand.MAIN
                        ? InteractionHand.MAIN_HAND
                        : InteractionHand.OFF_HAND;
                String location = hand.hand() == SubjectRef.Hand.MAIN ? "Main hand" : "Off hand";
                yield stack(reference, player.getItemInHand(interactionHand), location, null, player.level());
            }
            case SubjectRef.PlayerSlotStack slot -> {
                Inventory inventory = player.getInventory();
                if (slot.slot() >= inventory.getContainerSize()) {
                    yield unavailable("The player inventory has no slot " + slot.slot() + ".");
                }
                yield stack(reference, inventory.getItem(slot.slot()), "Inventory slot " + slot.slot(), null,
                        player.level());
            }
            case SubjectRef.MenuSlotStack slot -> {
                AbstractContainerMenu menu = player.containerMenu;
                if (menu == null || menu.containerId != slot.containerId()) {
                    yield unavailable("The container is no longer open.");
                }
                if (slot.slot() >= menu.slots.size()) {
                    yield unavailable("The open menu has no slot " + slot.slot() + ".");
                }
                yield stack(reference, menu.getSlot(slot.slot()).getItem(), "Slot " + slot.slot() + " of the open menu",
                        null, player.level());
            }
            case SubjectRef.BlockSlotStack slot -> resolveBlockSlot(slot, access);
            case SubjectRef.DetachedStack detached -> {
                ItemStack stack;
                try {
                    stack = DetachedStacks.stack(detached, access.registries());
                } catch (IllegalArgumentException exception) {
                    yield unavailable(exception.getMessage());
                }
                yield new Resolved(new ResolvedSubject.Stack(detached, stack, "No world location", null, null));
            }
        };
    }

    private static Resolution resolveBlockSlot(SubjectRef.BlockSlotStack reference, WorldAccess access) {
        Resolution block = resolveBlock(reference.block(), access);
        if (!(block instanceof Resolved resolved)) {
            return block;
        }
        ResolvedSubject.Block owner = (ResolvedSubject.Block) resolved.subject();
        Optional<String> loot = LootGuard.pendingLoot(owner.level(), owner.pos());
        if (loot.isPresent()) {
            return unavailable("The loot table " + loot.orElseThrow() + " has not been generated. "
                    + "Reading the slot would generate it.");
        }
        if (!(owner.blockEntity() instanceof Container container)) {
            return unavailable("The block has no inventory.");
        }
        if (reference.slot() >= container.getContainerSize()) {
            return unavailable("The inventory has no slot " + reference.slot() + ".");
        }
        String blockName = owner.state().getBlock().getName().getString();
        String location = "Slot " + reference.slot() + " of " + blockName + " at "
                + Locations.describe(owner.level(), owner.pos());
        Link link = Link.to(blockName, reference.block());
        return stack(reference, container.getItem(reference.slot()), location, link, owner.level());
    }

    private static Resolution stack(SubjectRef.StackRef reference, ItemStack stack, String location, Link owner,
                                    Level level) {
        return new Resolved(new ResolvedSubject.Stack(reference, stack.copy(), location, owner, level));
    }

    private static Resolution unavailable(String message) {
        return new Unavailable(InspectionResult.of(InspectionResult.Status.UNAVAILABLE, message));
    }
}
