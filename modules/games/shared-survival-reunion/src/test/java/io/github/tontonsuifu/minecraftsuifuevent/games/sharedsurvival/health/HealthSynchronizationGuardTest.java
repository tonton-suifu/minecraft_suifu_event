package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthSynchronizationGuardTest {
    @Test
    void 体力反映中の再入を拒否し終了後は再び進入できる() {
        HealthSynchronizationGuard guard = new HealthSynchronizationGuard();

        try (HealthSynchronizationGuard.EnterResult outer = guard.tryEnter()) {
            assertTrue(outer.entered());
            assertTrue(guard.isActive());
            try (HealthSynchronizationGuard.EnterResult nested = guard.tryEnter()) {
                assertFalse(nested.entered());
            }
            assertTrue(guard.isActive());
        }

        assertFalse(guard.isActive());
        try (HealthSynchronizationGuard.EnterResult next = guard.tryEnter()) {
            assertTrue(next.entered());
        }
    }
}
