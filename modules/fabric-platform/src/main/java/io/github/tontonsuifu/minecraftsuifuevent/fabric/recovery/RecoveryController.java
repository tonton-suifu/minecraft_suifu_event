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
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpointPhase;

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
     * 初期状態を保存してから、新規試合のランタイムを有効化します。
     *
     * <p>チェックポイントの原子的保存を最初の確定境界とします。保存に失敗した場合は
     * EMPTYを維持し、ランタイムを有効化しません。保存後の有効化に失敗した場合は、
     * 保存済み状態をRECOVERINGとして保持するため、管理者が{@link #resume()}で
     * 再試行できます。</p>
     *
     * @param initialCheckpoint 開始時点の全正本を含むチェックポイント
     * @return 開始操作の成否と管理者向けメッセージ
     */
    public RecoveryCommandResult startNewGame(
            SharedSurvivalCheckpoint<T> initialCheckpoint
    ) {
        assertOwnerThread();
        ensureInitialized();
        if (status != RecoveryRuntimeStatus.EMPTY) {
            return RecoveryCommandResult.failure(
                    "復旧対象または進行中の試合があるため、新規試合を開始できません。"
            );
        }
        if (snapshotSupplier == null) {
            return RecoveryCommandResult.failure(
                    "保存用スナップショット取得処理が未設定のため、新規試合を開始できません。"
            );
        }
        if (activation == null) {
            return RecoveryCommandResult.failure(
                    "開始先ランタイムが未設定のため、新規試合を開始できません。"
            );
        }

        final RestoredSharedSurvivalState<T> initialState;
        try {
            validateInitialCheckpoint(initialCheckpoint);
            initialState = initialCheckpoint.restore();
        } catch (RuntimeException exception) {
            errorMessage = "新規試合の初期状態が不正です: " + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }

        try {
            // ワールド変更より先に、再起動後も復旧できる原子的な正本を確定する。
            coordinator.save(initialCheckpoint);
        } catch (IOException | RuntimeException exception) {
            errorMessage = "新規試合の初期チェックポイント保存に失敗しました: "
                    + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }

        restoredState = initialState;
        session = new GameSession(initialState.sessionId());
        timer = new GameTimer(
                clock,
                initialState.timer().duration(),
                expirationListener
        );
        timer.restorePaused(initialState.timer());
        status = RecoveryRuntimeStatus.RECOVERING;
        runningTicksSinceSave = 0;

        try {
            activation.activate(restoredState);
        } catch (Exception exception) {
            // 保存済み正本を復旧入口へ揃え、タイマーを止めたまま再試行可能にする。
            session = GameSession.restoreForRecovery(initialState.sessionId());
            errorMessage = "新規試合ランタイムの有効化に失敗しました: "
                    + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }

        session.transitionTo(GameState.COUNTDOWN);
        session.transitionTo(GameState.RUNNING);
        timer.resume();
        status = RecoveryRuntimeStatus.RUNNING;
        errorMessage = null;
        return RecoveryCommandResult.success("新規試合を開始しました。");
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
        if (status == RecoveryRuntimeStatus.FINISHED) {
            return RecoveryCommandResult.failure(
                    "試合は終了済みです。次ラウンドを始める前にリセットしてください。"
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
     * 現在の試合を終了し、再起動後も終了状態が維持されるよう保存します。
     *
     * <p>保存に失敗した場合はタイマーを再開し、RUNNING状態を維持します。</p>
     */
    public RecoveryCommandResult finishCurrentGame() {
        assertOwnerThread();
        ensureInitialized();
        if (status != RecoveryRuntimeStatus.RUNNING) {
            return RecoveryCommandResult.failure("進行中の試合だけを終了できます。");
        }
        if (snapshotSupplier == null) {
            return RecoveryCommandResult.failure(
                    "保存用スナップショット取得処理が未設定のため終了できません。"
            );
        }

        timer.pause();
        try {
            SharedSurvivalCheckpoint<T> checkpoint =
                    snapshotSupplier.capture(session, timer);
            validateCapturedSession(checkpoint);
            SharedSurvivalCheckpoint<T> finished = checkpoint.finishedCopy();
            coordinator.save(finished);

            restoredState = finished.restore();
            session.transitionTo(GameState.FINISHED);
            status = RecoveryRuntimeStatus.FINISHED;
            runningTicksSinceSave = 0;
            errorMessage = null;
            return RecoveryCommandResult.success("試合終了を保存しました。");
        } catch (Exception exception) {
            timer.resume();
            errorMessage = "試合終了の保存に失敗しました: " + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }
    }

    /**
     * 終了済み試合の保存データを削除し、次ラウンドを開始できる状態へ戻します。
     *
     * <p>削除に失敗した場合は終了状態とメモリ上の正本を保持します。</p>
     */
    public RecoveryCommandResult resetFinishedGame() {
        assertOwnerThread();
        ensureInitialized();
        if (status != RecoveryRuntimeStatus.FINISHED) {
            return RecoveryCommandResult.failure("終了済みの試合だけをリセットできます。");
        }
        try {
            coordinator.clear();
        } catch (IOException | RuntimeException exception) {
            errorMessage = "終了済み試合のリセットに失敗しました: " + safeMessage(exception);
            return RecoveryCommandResult.failure(errorMessage);
        }

        restoredState = null;
        session = null;
        timer = null;
        runningTicksSinceSave = 0;
        status = RecoveryRuntimeStatus.EMPTY;
        errorMessage = null;
        return RecoveryCommandResult.success("終了済み試合をリセットしました。");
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

    /**
     * 復旧または終了済みチェックポイントから再構築した状態を読み取り専用用途へ返します。
     *
     * <p>FINISHED時の観戦復元など、ゲーム用runtimeを有効化せずに所属と順位を参照するための
     * 入口です。呼び出し側は返されたレジストリを変更してはいけません。</p>
     */
    public Optional<RestoredSharedSurvivalState<T>> restoredState() {
        assertOwnerThread();
        return Optional.ofNullable(restoredState);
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
            timer = new GameTimer(
                    clock,
                    restoredState.timer().duration(),
                    expirationListener
            );
            timer.restorePaused(restoredState.timer());
            if (checkpoint.phase() == SharedSurvivalCheckpointPhase.FINISHED) {
                session = GameSession.restoreFinished(restoredState.sessionId());
                status = RecoveryRuntimeStatus.FINISHED;
            } else {
                session = GameSession.restoreForRecovery(restoredState.sessionId());
                status = RecoveryRuntimeStatus.RECOVERING;
            }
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
        if (checkpoint.phase() != SharedSurvivalCheckpointPhase.ACTIVE) {
            throw new IllegalArgumentException(
                    "進行中ランタイムのスナップショットはACTIVEである必要があります"
            );
        }
    }

    private void validateInitialCheckpoint(
            SharedSurvivalCheckpoint<T> checkpoint
    ) {
        Objects.requireNonNull(checkpoint, "initialCheckpoint");
        if (checkpoint.phase() != SharedSurvivalCheckpointPhase.ACTIVE) {
            throw new IllegalArgumentException(
                    "新規試合の初期チェックポイントはACTIVEである必要があります"
            );
        }
        if (!checkpoint.timer().remaining().equals(checkpoint.timer().duration())) {
            throw new IllegalArgumentException(
                    "新規試合の残り時間は制限時間の全時間と一致する必要があります"
            );
        }
        if (checkpoint.timer().expirationNotified()) {
            throw new IllegalArgumentException(
                    "新規試合の期限通知済みフラグはfalseである必要があります"
            );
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
