package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSession;
import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameState;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.CheckpointCoordinator;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.RecoveryLoadResult;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.RecoveryLoadStatus;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameClock;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimer;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;

import java.io.IOException;
import java.util.Objects;
import java.util.Optional;

/**
 * Fabric APIに依存しない、復旧待機・再開・定期保存の制御本体です。
 *
 * <p>生成したスレッドをサーバーメインスレッドとして固定し、異なるスレッドからの
 * 操作を拒否します。現在の同期保存は約1秒ごとにメインスレッドで行います。
 * 将来、負荷計測後に単一writerへスナップショットを渡す方式へ置き換えられるよう、
 * captureポートと永続化調整役を分離しています。</p>
 *
 * @param <T> 共有在庫のスロット値
 */
public final class RecoveryController<T> {
    public static final int PERIODIC_SAVE_INTERVAL_TICKS = 20;

    private final CheckpointCoordinator<SharedSurvivalCheckpoint<T>> coordinator;
    private final GameClock clock;
    private final Runnable expirationListener;
    private final Thread ownerThread;

    private RecoveryRuntimeStatus status = RecoveryRuntimeStatus.EMPTY;
    private String errorMessage;
    private RestoredSharedSurvivalState<T> restoredState;
    private GameSession session;
    private GameTimer timer;
    private RecoveryActivation<T> activation;
    private CheckpointSnapshotSupplier<T> snapshotSupplier;
    private int runningTicksSinceSave;
    private boolean initialized;

    public RecoveryController(
            CheckpointCoordinator<SharedSurvivalCheckpoint<T>> coordinator,
            GameClock clock,
            Runnable expirationListener
    ) {
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.expirationListener = Objects.requireNonNull(
                expirationListener,
                "expirationListener"
        );
        this.ownerThread = Thread.currentThread();
    }

    /**
     * 永続化ファイルを一度だけ読み、復旧対象があれば停止したタイマーを構築します。
     * 読み込み失敗や内容不整合をEMPTYへ読み替えることはありません。
     */
    public void initialize() {
        assertOwnerThread();
        if (initialized) {
            throw new IllegalStateException("復旧コントローラーは初期化済みです");
        }
        initialized = true;
        try {
            RecoveryLoadResult<SharedSurvivalCheckpoint<T>> loaded =
                    coordinator.loadForRecovery();
            applyLoadResult(loaded);
        } catch (IOException | RuntimeException exception) {
            markCorrupted("チェックポイントの読み込みに失敗しました: " + safeMessage(exception));
        }
    }

    public void installActivation(RecoveryActivation<T> activation) {
        assertOwnerThread();
        this.activation = Objects.requireNonNull(activation, "activation");
    }

    public void installSnapshotSupplier(CheckpointSnapshotSupplier<T> snapshotSupplier) {
        assertOwnerThread();
        this.snapshotSupplier = Objects.requireNonNull(snapshotSupplier, "snapshotSupplier");
    }

    /**
     * 全員の接続状態とは無関係に、管理者判断で復旧試合を再開します。
     */
    public RecoveryCommandResult resume() {
        assertOwnerThread();
        ensureInitialized();
        if (status == RecoveryRuntimeStatus.EMPTY) {
            return RecoveryCommandResult.failure("復旧できる試合データがありません。");
        }
        if (status == RecoveryRuntimeStatus.CORRUPTED) {
            return RecoveryCommandResult.failure(
                    "チェックポイントが破損しているため再開できません。"
            );
        }
        if (status == RecoveryRuntimeStatus.RUNNING) {
            return RecoveryCommandResult.failure("試合はすでに再開されています。");
        }
        if (activation == null) {
            return RecoveryCommandResult.failure(
                    "復旧先ランタイムが未設定のため再開できません。"
            );
        }

        try {
            // 正本の接続が完了するまで、状態遷移とタイマー再開を行わない。
            activation.activate(restoredState);
            session.transitionTo(GameState.RUNNING);
            timer.resume();
            status = RecoveryRuntimeStatus.RUNNING;
            errorMessage = null;
            runningTicksSinceSave = 0;
            return RecoveryCommandResult.success("試合を復旧し、残り時間から再開しました。");
        } catch (Exception exception) {
            errorMessage = "復旧先ランタイムの有効化に失敗しました: " + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }
    }

    /**
     * サーバーtick終端から呼び出し、RUNNING中だけ20tickごとに同期保存します。
     */
    public void endServerTick() {
        assertOwnerThread();
        if (!initialized || status != RecoveryRuntimeStatus.RUNNING) {
            return;
        }
        runningTicksSinceSave++;
        if (runningTicksSinceSave < PERIODIC_SAVE_INTERVAL_TICKS) {
            return;
        }
        runningTicksSinceSave = 0;
        saveCurrentRunningState();
    }

    /**
     * 正常停止前にタイマーを止め、最終スナップショットを同期保存します。
     */
    public void stopAndSave() {
        assertOwnerThread();
        if (!initialized || status != RecoveryRuntimeStatus.RUNNING) {
            return;
        }
        timer.pause();
        if (snapshotSupplier == null) {
            errorMessage = "保存用スナップショット取得処理が未設定のため、最終保存できません。";
            return;
        }
        try {
            SharedSurvivalCheckpoint<T> checkpoint =
                    snapshotSupplier.capture(session, timer);
            validateCapturedSession(checkpoint);
            coordinator.save(checkpoint);
            errorMessage = null;
        } catch (Exception exception) {
            errorMessage = "サーバー停止時の最終保存に失敗しました: " + safeMessage(exception);
        }
    }

    public RecoveryRuntimeStatus status() {
        assertOwnerThread();
        return status;
    }

    public Optional<String> errorMessage() {
        assertOwnerThread();
        return Optional.ofNullable(errorMessage);
    }

    public Optional<GameSession> session() {
        assertOwnerThread();
        return Optional.ofNullable(session);
    }

    public Optional<GameTimer> timer() {
        assertOwnerThread();
        return Optional.ofNullable(timer);
    }

    private void saveCurrentRunningState() {
        if (snapshotSupplier == null) {
            errorMessage = "保存用スナップショット取得処理が未設定のため、定期保存できません。";
            return;
        }

        SharedSurvivalCheckpoint<T> checkpoint;
        timer.pause();
        try {
            checkpoint = snapshotSupplier.capture(session, timer);
            validateCapturedSession(checkpoint);
        } catch (Exception exception) {
            errorMessage = "定期保存用スナップショットの取得に失敗しました: "
                    + safeMessage(exception);
            return;
        } finally {
            // 保存I/O中まで制限時間を止めないよう、immutable snapshot取得直後に再開する。
            timer.resume();
        }

        try {
            coordinator.save(checkpoint);
            errorMessage = null;
        } catch (IOException | RuntimeException exception) {
            // 試合状態は初期化せず、エラーを保持して次回tickの再試行に委ねる。
            errorMessage = "チェックポイントの定期保存に失敗しました: "
                    + safeMessage(exception);
        }
    }

    private void applyLoadResult(
            RecoveryLoadResult<SharedSurvivalCheckpoint<T>> loaded
    ) {
        if (loaded.status() == RecoveryLoadStatus.EMPTY) {
            status = RecoveryRuntimeStatus.EMPTY;
            return;
        }
        if (loaded.status() == RecoveryLoadStatus.CORRUPTED) {
            markCorrupted(loaded.failureReason().orElse(
                    "チェックポイントが破損しています。"
            ));
            return;
        }

        try {
            SharedSurvivalCheckpoint<T> checkpoint =
                    loaded.checkpoint().orElseThrow();
            restoredState = checkpoint.restore();
            session = GameSession.restoreForRecovery(restoredState.sessionId());
            timer = new GameTimer(
                    clock,
                    restoredState.timer().duration(),
                    expirationListener
            );
            timer.restorePaused(restoredState.timer());
            status = RecoveryRuntimeStatus.RECOVERING;
            errorMessage = null;
        } catch (RuntimeException exception) {
            markCorrupted("チェックポイントの状態復元に失敗しました: " + safeMessage(exception));
        }
    }

    private void validateCapturedSession(SharedSurvivalCheckpoint<T> checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        if (!checkpoint.sessionId().equals(session.id())) {
            throw new IllegalArgumentException("保存対象の試合IDが現在の試合と一致しません");
        }
    }

    private void markCorrupted(String reason) {
        status = RecoveryRuntimeStatus.CORRUPTED;
        errorMessage = reason;
        restoredState = null;
        session = null;
        timer = null;
    }

    private void ensureInitialized() {
        if (!initialized) {
            throw new IllegalStateException("復旧コントローラーが初期化されていません");
        }
    }

    private void assertOwnerThread() {
        if (Thread.currentThread() != ownerThread) {
            throw new IllegalStateException("復旧処理はサーバーメインスレッド限定です");
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
