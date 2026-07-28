package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import java.util.Objects;
import java.util.Optional;

/**
 * 初回チェックポイント保存とランタイム有効化の結果です。
 *
 * <p>保存前の失敗だけを再試行可能とし、保存後の有効化失敗は復旧待機として扱います。
 * これにより、永続化済み試合を誤ってロビーからもう一度開始することを防ぎます。</p>
 */
public record NewGameRuntimeStartResult(
        Status status,
        String message,
        Optional<Throwable> cause
) {
    public NewGameRuntimeStartResult {
        Objects.requireNonNull(status, "status");
        message = Objects.requireNonNull(message, "message");
        cause = Objects.requireNonNull(cause, "cause");
        if (status == Status.STARTED && cause.isPresent()) {
            throw new IllegalArgumentException("成功結果に失敗原因は指定できません");
        }
    }

    public static NewGameRuntimeStartResult started() {
        return new NewGameRuntimeStartResult(Status.STARTED, "試合を開始しました", Optional.empty());
    }

    public static NewGameRuntimeStartResult emptyFailure(
            String message,
            Throwable cause
    ) {
        return failure(Status.EMPTY_FAILURE, message, cause);
    }

    public static NewGameRuntimeStartResult recoveringFailure(
            String message,
            Throwable cause
    ) {
        return failure(Status.RECOVERING_FAILURE, message, cause);
    }

    private static NewGameRuntimeStartResult failure(
            Status status,
            String message,
            Throwable cause
    ) {
        return new NewGameRuntimeStartResult(
                status,
                message,
                Optional.ofNullable(cause)
        );
    }

    /**
     * STARTEDは通常開始、EMPTY_FAILUREは保存前失敗、RECOVERING_FAILUREは保存済みです。
     */
    public enum Status {
        STARTED,
        EMPTY_FAILURE,
        RECOVERING_FAILURE
    }
}
