package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySynchronizationGuardTest {
    @Test
    void 正本反映中の再入を拒否し終了後は再び進入できる() {
        InventorySynchronizationGuard guard = new InventorySynchronizationGuard();

        try (InventorySynchronizationGuard.EnterResult outer = guard.tryEnter()) {
            assertTrue(outer.entered());
            assertTrue(guard.isActive());

            try (InventorySynchronizationGuard.EnterResult nested = guard.tryEnter()) {
                assertFalse(nested.entered());
            }
            assertTrue(guard.isActive());
        }

        assertFalse(guard.isActive());
        try (InventorySynchronizationGuard.EnterResult next = guard.tryEnter()) {
            assertTrue(next.entered());
        }
    }
}
