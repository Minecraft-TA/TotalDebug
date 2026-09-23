package com.github.minecraft_ta.totaldebug.client.input;

import com.github.minecraft_ta.totaldebug.inspection.DetachedStacks;
import com.github.minecraft_ta.totaldebug.inspection.Locations;
import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/** Turns what the player is looking at or hovering into a subject for inspection. */
final class InspectionTargetResolver {
    private InspectionTargetResolver() {
    }

    static Optional<InspectionTarget> resolveWorldTarget(Minecraft minecraft) {
        return minecraft.level == null ? Optional.empty() : resolveWorldTarget(minecraft.level, minecraft.hitResult);
    }

    /** A block hit inspects the block and focuses the hit side; an entity hit inspects the entity. */
    static Optional<InspectionTarget> resolveWorldTarget(Level level, HitResult hitResult) {
        if (hitResult == null || hitResult.getType() == HitResult.Type.MISS) {
            return Optional.empty();
        }
        if (hitResult instanceof BlockHitResult blockHit) {
            return Optional.of(new InspectionTarget(Locations.block(level, blockHit.getBlockPos()),
                    Locations.sideName(blockHit.getDirection())));
        }
        if (hitResult instanceof EntityHitResult entityHit) {
            return Optional.of(InspectionTarget.of(new SubjectRef.Entity(entityHit.getEntity().getUUID())));
        }
        return Optional.empty();
    }

    /**
     * A stack from a screen integration such as JEI has no world location and is inspected as a detached stack.
     * Otherwise the hovered container slot is inspected where it is.
     */
    static Optional<InspectionTarget> resolveScreenTarget(
            ScreenItemStackResolver screenResolver,
            Screen screen,
            double mouseX,
            double mouseY,
            Function<ItemStack, SubjectRef> detached
    ) {
        Optional<ItemStack> integrated = screenResolver.resolve(screen, mouseX, mouseY);
        if (integrated.isPresent()) {
            return integrated.filter(stack -> !stack.isEmpty()).map(stack -> InspectionTarget.of(detached.apply(stack)));
        }
        if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
            return Optional.empty();
        }
        Slot slot = containerScreen.getSlotUnderMouse();
        if (slot == null || !slot.hasItem()) {
            return Optional.empty();
        }
        return Optional.of(InspectionTarget.of(slotSubject(
                screen instanceof CreativeModeInventoryScreen,
                slot.container instanceof Inventory,
                slot.getContainerSlot(),
                containerScreen.getMenu().containerId,
                slot.index,
                () -> detached.apply(slot.getItem())
        )));
    }

    /**
     * Creative tabs show client-only stacks, so they are inspected as detached stacks. Player inventory slots use
     * inventory numbering, which stays valid when menus change; other slots belong to the open menu.
     */
    static SubjectRef slotSubject(boolean creative, boolean playerInventory, int inventorySlot, int containerId,
                                  int menuSlot, Supplier<SubjectRef> detached) {
        if (creative) {
            return detached.get();
        }
        if (playerInventory) {
            return new SubjectRef.PlayerSlotStack(inventorySlot);
        }
        return new SubjectRef.MenuSlotStack(containerId, menuSlot);
    }

    static SubjectRef detached(Minecraft minecraft, ItemStack stack) {
        return DetachedStacks.reference(stack, minecraft.level.registryAccess());
    }
}
