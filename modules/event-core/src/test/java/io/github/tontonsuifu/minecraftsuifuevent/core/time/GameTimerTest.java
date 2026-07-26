package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameTimerTest {

    @Test
    @DisplayName("90分直前では終了せず境界到達時に終了を一度だけ通知する")
    void expiresExactlyAtNinetyMinuteBoundaryOnce() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        AtomicInteger notifications = new AtomicInteger();
        GameTimer timer = new GameTimer(clock, notifications::incrementAndGet);
        timer.start();

        clock.advance(Duration.ofMinutes(90).minusMillis(1));
        assertFalse(timer.hasExpired());
        assertEquals(Duration.ofMillis(1), timer.remaining());
        assertEquals(0, notifications.get());

        clock.advance(Duration.ofMillis(1));
        assertTrue(timer.hasExpired());
        assertTrue(timer.hasExpired());
        assertEquals(Duration.ZERO, timer.remaining());
        assertEquals(1, notifications.get());
    }

    @Test
    @DisplayName("期限を越えて初めて確認しても終了通知は一度だけ実行する")
    void expiresWhenPolledAfterBoundary() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        AtomicInteger notifications = new AtomicInteger();
        GameTimer timer = new GameTimer(clock, notifications::incrementAndGet);
        timer.start();

        clock.advance(Duration.ofMinutes(91));

        assertTrue(timer.hasExpired());
        assertEquals(Duration.ZERO, timer.remaining());
        assertEquals(1, notifications.get());
    }

    @Test
    @DisplayName("リセット後は次の試合として再び90分を計測できる")
    void canRestartAfterReset() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        AtomicInteger notifications = new AtomicInteger();
        GameTimer timer = new GameTimer(clock, notifications::incrementAndGet);
        timer.start();
        clock.advance(Duration.ofMinutes(90));
        assertTrue(timer.hasExpired());

        timer.reset();
        timer.start();
        assertFalse(timer.hasExpired());
        clock.advance(Duration.ofMinutes(90));
        assertTrue(timer.hasExpired());

        assertEquals(2, notifications.get());
    }

    @Test
    @DisplayName("未開始タイマーの残り時間参照を拒否する")
    void rejectsReadingBeforeStart() {
        GameTimer timer = new GameTimer(
                new FakeClock(Instant.parse("2026-07-26T00:00:00Z")),
                () -> { }
        );

        assertThrows(IllegalStateException.class, timer::remaining);
    }

    private static final class FakeClock implements GameClock {
        private Instant current;

        private FakeClock(Instant initial) {
            this.current = initial;
        }

        @Override
        public Instant now() {
            return current;
        }

        private void advance(Duration duration) {
            current = current.plus(duration);
        }
    }
}
