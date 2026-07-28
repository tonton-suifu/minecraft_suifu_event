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
    void expirationCompletionIsRetriedUntilItSucceeds() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        GameTimer timer = new GameTimer(clock, Duration.ofSeconds(1), () -> { });
        AtomicInteger attempts = new AtomicInteger();
        timer.start();
        clock.advance(Duration.ofSeconds(1));

        assertFalse(timer.tryNotifyExpiration(() -> {
            attempts.incrementAndGet();
            return false;
        }));
        timer.pause();
        assertFalse(timer.checkpoint().expirationNotified());
        timer.resume();

        assertTrue(timer.tryNotifyExpiration(() -> {
            attempts.incrementAndGet();
            return true;
        }));
        assertEquals(2, attempts.get());
        timer.pause();
        assertTrue(timer.checkpoint().expirationNotified());
    }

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

    @Test
    @DisplayName("一時停止中の実時間を90分の制限時間へ含めない")
    void excludesWallClockTimeWhilePaused() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        GameTimer timer = new GameTimer(clock, () -> { });
        timer.start();
        clock.advance(Duration.ofMinutes(25));

        timer.pause();
        clock.advance(Duration.ofHours(8));

        assertTrue(timer.isPaused());
        assertEquals(Duration.ofMinutes(65), timer.remaining());

        timer.resume();
        clock.advance(Duration.ofMinutes(64).plusSeconds(59));
        assertFalse(timer.hasExpired());
        clock.advance(Duration.ofSeconds(1));
        assertTrue(timer.hasExpired());
    }

    @Test
    @DisplayName("チェックポイントを復元して残り時間から再開できる")
    void restoresCheckpointPausedAndResumes() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        GameTimer original = new GameTimer(clock, () -> { });
        original.start();
        clock.advance(Duration.ofMinutes(30));
        original.pause();
        GameTimerCheckpoint checkpoint = original.checkpoint();

        clock.advance(Duration.ofDays(2));
        AtomicInteger notifications = new AtomicInteger();
        GameTimer restored = new GameTimer(clock, notifications::incrementAndGet);
        restored.restorePaused(checkpoint);

        assertTrue(restored.isPaused());
        assertEquals(Duration.ofMinutes(60), restored.remaining());
        clock.advance(Duration.ofHours(1));
        assertEquals(Duration.ofMinutes(60), restored.remaining());

        restored.resume();
        clock.advance(Duration.ofMinutes(60));
        assertTrue(restored.hasExpired());
        assertEquals(1, notifications.get());
    }

    @Test
    @DisplayName("期限通知済みチェックポイントを復元しても二重通知しない")
    void doesNotNotifyTwiceAfterRestoringExpiredRound() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        AtomicInteger originalNotifications = new AtomicInteger();
        GameTimer original = new GameTimer(clock, originalNotifications::incrementAndGet);
        original.start();
        clock.advance(Duration.ofMinutes(90));
        assertTrue(original.hasExpired());
        original.pause();

        AtomicInteger restoredNotifications = new AtomicInteger();
        GameTimer restored = new GameTimer(clock, restoredNotifications::incrementAndGet);
        restored.restorePaused(original.checkpoint());
        restored.resume();

        assertTrue(restored.hasExpired());
        assertEquals(1, originalNotifications.get());
        assertEquals(0, restoredNotifications.get());
    }

    @Test
    @DisplayName("不正な制限時間とチェックポイント値を拒否する")
    void rejectsInvalidDurations() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));

        assertThrows(
                IllegalArgumentException.class,
                () -> new GameTimer(clock, Duration.ZERO, () -> { })
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new GameTimer(clock, Duration.ofSeconds(-1), () -> { })
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new GameTimerCheckpoint(
                        Duration.ofMinutes(90),
                        Duration.ofSeconds(-1),
                        false
                )
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new GameTimerCheckpoint(
                        Duration.ofMinutes(90),
                        Duration.ofMinutes(91),
                        false
                )
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new GameTimerCheckpoint(
                        Duration.ofMinutes(90),
                        Duration.ofMinutes(1),
                        true
                )
        );
    }

    @Test
    @DisplayName("未開始または不正状態での停止・保存・復元・再開を拒否する")
    void rejectsOperationsInInvalidStates() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        GameTimer timer = new GameTimer(clock, () -> { });
        GameTimerCheckpoint checkpoint = new GameTimerCheckpoint(
                Duration.ofMinutes(90),
                Duration.ofMinutes(30),
                false
        );

        assertThrows(IllegalStateException.class, timer::pause);
        assertThrows(IllegalStateException.class, timer::checkpoint);
        assertThrows(IllegalStateException.class, timer::resume);

        timer.start();
        assertThrows(IllegalStateException.class, () -> timer.restorePaused(checkpoint));
        assertThrows(IllegalStateException.class, timer::resume);

        timer.pause();
        assertThrows(IllegalStateException.class, timer::pause);
        assertThrows(IllegalStateException.class, timer::start);
    }

    @Test
    @DisplayName("リセットすると復旧状態を破棄して新しい90分ラウンドを開始できる")
    void resetsRestoredTimerForNewRound() {
        FakeClock clock = new FakeClock(Instant.parse("2026-07-26T00:00:00Z"));
        GameTimer timer = new GameTimer(clock, () -> { });
        timer.restorePaused(new GameTimerCheckpoint(
                Duration.ofMinutes(90),
                Duration.ofMinutes(12),
                false
        ));

        timer.reset();

        assertFalse(timer.isStarted());
        assertFalse(timer.isPaused());
        timer.start();
        assertEquals(Duration.ofMinutes(90), timer.remaining());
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
