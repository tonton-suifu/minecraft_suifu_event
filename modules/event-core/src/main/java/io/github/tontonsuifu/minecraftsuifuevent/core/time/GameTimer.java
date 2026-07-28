package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.function.BooleanSupplier;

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
    private Duration remainingAtStart;
    private TimerState state = TimerState.IDLE;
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
        if (state != TimerState.IDLE) {
            throw new IllegalStateException("タイマーは開始済みです");
        }
        startedAt = clock.now();
        remainingAtStart = duration;
        state = TimerState.RUNNING;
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
        if (state == TimerState.PAUSED) {
            return remainingAtStart;
        }
        return calculateRunningRemaining();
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
     * 期限到達後の終了処理を試行し、成功した場合だけ通知済みにします。
     *
     * <p>永続化を伴う終了処理は失敗する可能性があります。処理中はチェックポイントへ
     * 通知済み状態を含めるため一時的にフラグを立てますが、処理が {@code false} を返すか
     * 例外を送出した場合は元へ戻し、次のtickで再試行できるようにします。</p>
     *
     * @param completion 期限到達時に実行する終了処理
     * @return 期限到達済みかつ、終了処理が完了済みの場合はtrue
     */
    public synchronized boolean tryNotifyExpiration(BooleanSupplier completion) {
        Objects.requireNonNull(completion, "completion");
        if (!remaining().isZero()) {
            return false;
        }
        if (expirationNotified) {
            return true;
        }

        expirationNotified = true;
        try {
            if (completion.getAsBoolean()) {
                return true;
            }
        } catch (RuntimeException | Error failure) {
            expirationNotified = false;
            throw failure;
        }
        expirationNotified = false;
        return false;
    }

    /**
     * 次の試合に備えて未開始状態へ戻す。
     */
    public synchronized void reset() {
        startedAt = null;
        remainingAtStart = null;
        state = TimerState.IDLE;
        expirationNotified = false;
    }

    /**
     * タイマーが開始済みかを返す。
     *
     * @return 開始済みの場合はtrue
     */
    public synchronized boolean isStarted() {
        return state != TimerState.IDLE;
    }

    /**
     * 現在の残り時間を固定してタイマーを一時停止する。
     *
     * @throws IllegalStateException 実行中でない場合
     */
    public synchronized void pause() {
        ensureState(TimerState.RUNNING, "実行中のタイマーだけを一時停止できます");
        remainingAtStart = calculateRunningRemaining();
        startedAt = null;
        state = TimerState.PAUSED;
    }

    /**
     * 一時停止中の状態を永続化用データへ変換する。
     *
     * @return タイマーのチェックポイント
     * @throws IllegalStateException 一時停止中でない場合
     */
    public synchronized GameTimerCheckpoint checkpoint() {
        ensureState(TimerState.PAUSED, "一時停止中のタイマーだけを保存できます");
        return new GameTimerCheckpoint(duration, remainingAtStart, expirationNotified);
    }

    /**
     * 保存済みチェックポイントを一時停止状態として復元する。
     *
     * <p>復元だけでは時間を進めない。管理者操作に対応する{@link #resume()}が
     * 呼ばれるまで残り時間は固定される。</p>
     *
     * @param checkpoint 保存済みチェックポイント
     * @throws IllegalStateException 未開始状態でない場合
     * @throws IllegalArgumentException 設定時間がこのタイマーと一致しない場合
     */
    public synchronized void restorePaused(GameTimerCheckpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        ensureState(TimerState.IDLE, "未開始のタイマーだけを復元できます");
        if (!duration.equals(checkpoint.duration())) {
            throw new IllegalArgumentException("チェックポイントの制限時間がタイマー設定と一致しません");
        }
        startedAt = null;
        remainingAtStart = checkpoint.remaining();
        expirationNotified = checkpoint.expirationNotified();
        state = TimerState.PAUSED;
    }

    /**
     * 一時停止時点の残り時間から計測を再開する。
     *
     * @throws IllegalStateException 一時停止中でない場合
     */
    public synchronized void resume() {
        ensureState(TimerState.PAUSED, "一時停止中のタイマーだけを再開できます");
        startedAt = clock.now();
        state = TimerState.RUNNING;
    }

    /**
     * タイマーが一時停止中かを返す。
     *
     * @return 一時停止中の場合はtrue
     */
    public synchronized boolean isPaused() {
        return state == TimerState.PAUSED;
    }

    private void ensureStarted() {
        if (state == TimerState.IDLE) {
            throw new IllegalStateException("タイマーは開始されていません");
        }
    }

    private Duration calculateRunningRemaining() {
        Duration elapsed = Duration.between(startedAt, clock.now());
        Duration value = remainingAtStart.minus(elapsed);
        return value.isNegative() ? Duration.ZERO : value;
    }

    private void ensureState(TimerState expected, String message) {
        if (state != expected) {
            throw new IllegalStateException(message);
        }
    }

    private enum TimerState {
        IDLE,
        RUNNING,
        PAUSED
    }
}
