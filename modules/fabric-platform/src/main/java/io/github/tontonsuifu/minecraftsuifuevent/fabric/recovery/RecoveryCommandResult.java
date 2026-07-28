package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import java.util.Objects;

/** 管理者による復旧操作の結果です。 */
public record RecoveryCommandResult(boolean success, String message) {
    public RecoveryCommandResult {
        Objects.requireNonNull(message, "message");
        if (message.isBlank()) {
            throw new IllegalArgumentException("messageは空にできません");
        }
    }

    static RecoveryCommandResult success(String message) {
        return new RecoveryCommandResult(true, message);
    }

    static RecoveryCommandResult failure(String message) {
        return new RecoveryCommandResult(false, message);
    }
}
