package com.github.minecraft_ta.totaldebug.server.inspection;

import com.github.minecraft_ta.totaldebug.inspection.InspectionService;
import com.github.minecraft_ta.totaldebug.tick.TickTaskScheduler;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerInspectionAdmissionTest {
    @Test
    void theOwnerIsAllowedEvenWithoutOperatorLevel() {
        InspectionPolicy policy = new InspectionPolicy(true, true);

        assertTrue(policy.evaluate(true, false).allowed());
        assertTrue(policy.evaluate(false, true).allowed());
        InspectionPolicy.Decision denied = policy.evaluate(false, false);
        assertFalse(denied.allowed());
        assertEquals("Inspection requires operator permission on this server.", denied.rejectionReason());
    }

    @Test
    void disabledInspectionRefusesEveryone() {
        InspectionPolicy.Decision decision = new InspectionPolicy(false, false).evaluate(true, true);

        assertFalse(decision.allowed());
        assertEquals("Inspection is disabled by the server configuration.", decision.rejectionReason());
    }

    @Test
    void aPublicServerAllowsNonOperators() {
        assertTrue(new InspectionPolicy(true, false).evaluate(false, false).allowed());
    }

    @Test
    void pendingRequestsAreBoundedPerPlayerAndInTotal() {
        ServerInspectionService service = new ServerInspectionService(new TickTaskScheduler(),
                new InspectionService(List.of()));
        UUID first = UUID.randomUUID();

        for (int index = 0; index < ServerInspectionService.MAX_PENDING_PER_PLAYER; index++) {
            assertTrue(service.admit(first));
        }
        assertFalse(service.admit(first));
        service.release(first);
        assertTrue(service.admit(first));

        int admitted = ServerInspectionService.MAX_PENDING_PER_PLAYER;
        while (admitted < ServerInspectionService.MAX_PENDING_TOTAL) {
            UUID player = UUID.randomUUID();
            for (int index = 0; index < ServerInspectionService.MAX_PENDING_PER_PLAYER
                    && admitted < ServerInspectionService.MAX_PENDING_TOTAL; index++) {
                assertTrue(service.admit(player));
                admitted++;
            }
        }
        assertFalse(service.admit(UUID.randomUUID()));

        service.stopAll();
        assertTrue(service.admit(first));
    }

    @Test
    void releasingAnUnknownPlayerChangesNothing() {
        ServerInspectionService service = new ServerInspectionService(new TickTaskScheduler(),
                new InspectionService(List.of()));
        UUID player = UUID.randomUUID();

        service.release(player);

        for (int index = 0; index < ServerInspectionService.MAX_PENDING_PER_PLAYER; index++) {
            assertTrue(service.admit(player));
        }
        assertFalse(service.admit(player));
    }
}
