package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.InitializedSharedSurvivalGame;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * 新規試合用の初期チェックポイントを組み立てる純Javaの部品です。
 *
 * <p>Minecraftのサーバー操作を含めないため、初期タイマー、セッションID、
 * および可変アイテムの複製規則をJUnitで単独検証できます。</p>
 *
 * @param <T> 共有インベントリのアイテム型
 */
final class NewGameCheckpointFactory<T> {
    private final Duration duration;
    private final Supplier<GameSessionId> sessionIdSupplier;
    private final UnaryOperator<T> copier;

    NewGameCheckpointFactory(
            Duration duration,
            Supplier<GameSessionId> sessionIdSupplier,
            UnaryOperator<T> copier
    ) {
        this.duration = Objects.requireNonNull(duration, "duration");
        this.sessionIdSupplier = Objects.requireNonNull(
                sessionIdSupplier,
                "sessionIdSupplier"
        );
        this.copier = Objects.requireNonNull(copier, "copier");
    }

    /**
     * 初期化済み試合を、開始直前の停止状態を表すチェックポイントへ変換します。
     *
     * @param game 開始時に確定した参加者・グループ・共有状態
     * @return 残り時間が制限時間と等しく、期限通知前の初期チェックポイント
     */
    SharedSurvivalCheckpoint<T> create(InitializedSharedSurvivalGame<T> game) {
        Objects.requireNonNull(game, "game");
        GameSessionId sessionId = Objects.requireNonNull(
                sessionIdSupplier.get(),
                "sessionIdSupplier result"
        );
        GameTimerCheckpoint timer = new GameTimerCheckpoint(
                duration,
                duration,
                false
        );
        return SharedSurvivalCheckpoint.capture(
                sessionId,
                timer,
                game.participants(),
                game.groups(),
                game.inventories(),
                game.health(),
                game.escapeRanking(),
                copier
        );
    }
}
