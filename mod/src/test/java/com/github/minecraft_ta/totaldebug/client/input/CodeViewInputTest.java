package com.github.minecraft_ta.totaldebug.client.input;

import com.github.minecraft_ta.totaldebug.protocol.inspection.SubjectRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodeViewInputTest {
    private static final SubjectRef DETACHED = new SubjectRef.ItemType("minecraft:stone");

    @Test
    void aWorldMissInspectsNothing() {
        BlockHitResult miss = BlockHitResult.miss(Vec3.ZERO, Direction.NORTH, BlockPos.ZERO);

        assertTrue(InspectionTargetResolver.resolveWorldTarget(null, miss).isEmpty());
        assertTrue(InspectionTargetResolver.resolveWorldTarget(null, null).isEmpty());
    }

    @Test
    void aScreenWithoutIntegrationOrSlotInspectsNothing() {
        Optional<InspectionTarget> target = InspectionTargetResolver.resolveScreenTarget(
                (screen, mouseX, mouseY) -> Optional.empty(), null, 10, 20, stack -> DETACHED);

        assertTrue(target.isEmpty());
    }

    @Test
    void slotsAreInspectedWhereTheyAreExceptInCreativeTabs() {
        assertEquals(new SubjectRef.PlayerSlotStack(5),
                InspectionTargetResolver.slotSubject(false, true, 5, 3, 32, () -> DETACHED));
        assertEquals(new SubjectRef.MenuSlotStack(3, 2),
                InspectionTargetResolver.slotSubject(false, false, 2, 3, 2, () -> DETACHED));
        assertEquals(DETACHED, InspectionTargetResolver.slotSubject(true, true, 5, 0, 9, () -> DETACHED));
    }

    @Test
    void screenResolverLifecycleRequiresTheSameInstalledInstance() {
        var input = new CodeViewInput(target -> {
        });
        ScreenItemStackResolver installed = (screen, mouseX, mouseY) -> Optional.empty();
        ScreenItemStackResolver other = (screen, mouseX, mouseY) -> Optional.empty();

        input.installScreenItemResolver(installed);

        assertThrows(IllegalStateException.class, () -> input.installScreenItemResolver(other));
        assertThrows(IllegalStateException.class, () -> input.removeScreenItemResolver(other));

        input.removeScreenItemResolver(installed);
    }
}
