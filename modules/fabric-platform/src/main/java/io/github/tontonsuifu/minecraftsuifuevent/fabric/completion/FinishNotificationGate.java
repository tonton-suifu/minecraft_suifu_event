package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;

import java.util.Objects;

/**
 * 終了保存が成功した場合だけ通知済みとする再試行ゲートです。
 *
 * <p>保存ポートがfalseを返す場合と例外を投げる場合のどちらも失敗として扱い、
 * 次回呼び出しを許可します。</p>
 */
final class FinishNotificationGate {
    private GameSessionId notifiedSessionId;

    boolean finishAllEscaped(
            GameSessionId sessionId,
            long tick,
            RoundFinishHandler handler
    ) {
        return notifyOnce(
                sessionId,
                () -> handler.finishAllEscaped(tick)
        );
    }

    boolean finishByTimeLimit(
            GameSessionId sessionId,
            long tick,
            RoundFinishHandler handler
    ) {
        return notifyOnce(
                sessionId,
                () -> handler.finishByTimeLimit(tick)
        );
    }

    boolean isNotified(GameSessionId sessionId) {
        return Objects.requireNonNull(sessionId, "sessionId")
                .equals(notifiedSessionId);
    }

    void reset() {
        notifiedSessionId = null;
    }

    private boolean notifyOnce(
            GameSessionId sessionId,
            FinishOperation operation
    ) {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(operation, "operation");
        if (sessionId.equals(notifiedSessionId)) {
            return true;
        }
        boolean succeeded;
        try {
            succeeded = operation.finish();
        } catch (RuntimeException failure) {
            succeeded = false;
        }
        if (succeeded) {
            notifiedSessionId = sessionId;
        }
        return succeeded;
    }

    @FunctionalInterface
    private interface FinishOperation {
        boolean finish();
    }
}
