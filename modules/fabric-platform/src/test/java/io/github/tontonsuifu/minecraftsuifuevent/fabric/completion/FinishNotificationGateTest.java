package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FinishNotificationGateTest {

    @Test
    void 保存失敗後は再試行して成功できる() {
        FinishNotificationGate gate = new FinishNotificationGate();
        GameSessionId sessionId = new GameSessionId(UUID.randomUUID());
        AtomicInteger calls = new AtomicInteger();
        RoundFinishHandler handler = handler(
                tick -> calls.incrementAndGet() >= 2
        );

        assertFalse(gate.finishAllEscaped(sessionId, 100, handler));
        assertFalse(gate.isNotified(sessionId));
        assertTrue(gate.finishAllEscaped(sessionId, 101, handler));
        assertTrue(gate.isNotified(sessionId));
        assertEquals(2, calls.get());
    }

    @Test
    void 例外後も再試行でき成功後は重複保存しない() {
        FinishNotificationGate gate = new FinishNotificationGate();
        GameSessionId sessionId = new GameSessionId(UUID.randomUUID());
        AtomicInteger calls = new AtomicInteger();
        RoundFinishHandler handler = handler(tick -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("一時的な保存失敗");
            }
            return true;
        });

        assertFalse(gate.finishByTimeLimit(sessionId, 200, handler));
        assertTrue(gate.finishByTimeLimit(sessionId, 201, handler));
        assertTrue(gate.finishByTimeLimit(sessionId, 202, handler));
        assertEquals(2, calls.get());
    }

    private static RoundFinishHandler handler(FinishAttempt attempt) {
        return new RoundFinishHandler() {
            @Override
            public boolean finishAllEscaped(long tick) {
                return attempt.finish(tick);
            }

            @Override
            public boolean finishByTimeLimit(long tick) {
                return attempt.finish(tick);
            }
        };
    }

    @FunctionalInterface
    private interface FinishAttempt {
        boolean finish(long tick);
    }
}
