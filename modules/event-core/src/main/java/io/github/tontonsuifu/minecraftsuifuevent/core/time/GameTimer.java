package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 注入された時計で試合の制限時間を計測する。
 *
 * <p>このクラスはスレッドを生成しない。Minecraftのメインスレッドから
 * {@link #hasExpired()}を確認したとき、期限到達通知を最大1回実行する。</p>
 */
public final class GameTimer {
    /** GAME-001の既定制限時間。 */
    public static final Duration DEFAULT_DURATION = Duration.ofMinutes(90);

    private final GameClock clock;
    private final Duration duration;
    private final Runnable expirationListener;
    private Instant startedAt;
    private boolean expirationNotified;

    /**
     * 90分タイマーを生成する。
     *
     * @param clock 時計
     * @param expirationListener 期限到達時に1回実行する処理
     */
    public GameTimer(GameClock clock, Runnable expirationListener) {
        this(clock, DEFAULT_DURATION, expirationListener);
    }

    /**
     * 任意の制限時間を持つタイマーを生成する。
     *
     * @param clock 時計
     * @param duration 制限時間
     * @param expirationListener 期限到達時に1回実行する処理
     */
    public GameTimer(GameClock clock, Duration duration, Runnable expirationListener) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.duration = Objects.requireNonNull(duration, "duration");
        this.expirationListener = Objects.requireNonNull(expirationListener, "expirationListener");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("durationは正の値である必要があります");
        }
    }

    /**
     * 現在時刻を起点に計測を開始する。
     *
     * @throws IllegalStateException 既に開始済みの場合
     */
    public synchronized void start() {
        if (startedAt != null) {
            throw new IllegalStateException("タイマーは開始済みです");
        }
        startedAt = clock.now();
        expirationNotified = false;
    }

    /**
     * 残り時間を返す。期限後はゼロを返す。
     *
     * @return 残り時間
     * @throws IllegalStateException 未開始の場合
     */
    public synchronized Duration remaining() {
        ensureStarted();
        Duration elapsed = Duration.between(startedAt, clock.now());
        Duration remaining = duration.minus(elapsed);
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }

    /**
     * 期限へ到達したかを返し、初回到達時だけ通知する。
     *
     * @return 期限へ到達している場合はtrue
     */
    public synchronized boolean hasExpired() {
        boolean expired = remaining().isZero();
        if (expired && !expirationNotified) {
            expirationNotified = true;
            expirationListener.run();
        }
        return expired;
    }

    /**
     * 次の試合に備えて未開始状態へ戻す。
     */
    public synchronized void reset() {
        startedAt = null;
        expirationNotified = false;
    }

    /**
     * タイマーが開始済みかを返す。
     *
     * @return 開始済みの場合はtrue
     */
    public synchronized boolean isStarted() {
        return startedAt != null;
    }

    private void ensureStarted() {
        if (startedAt == null) {
            throw new IllegalStateException("タイマーは開始されていません");
        }
    }
}
