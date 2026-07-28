package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryCommandResult;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * 次試合リセットの実行順を固定する小さなオーケストレーターです。
 */
final class RoundResetSequence {
    private RoundResetSequence() {
    }

    static RecoveryCommandResult execute(
            Supplier<RecoveryCommandResult> clearCheckpoint,
            Runnable clearRuntime,
            Runnable clearCompletion,
            Runnable clearLobby
    ) {
        Objects.requireNonNull(clearCheckpoint, "clearCheckpoint");
        Objects.requireNonNull(clearRuntime, "clearRuntime");
        Objects.requireNonNull(clearCompletion, "clearCompletion");
        Objects.requireNonNull(clearLobby, "clearLobby");

        RecoveryCommandResult result =
                Objects.requireNonNull(clearCheckpoint.get(), "clear result");
        if (!result.success()) {
            return result;
        }
        clearRuntime.run();
        clearCompletion.run();
        clearLobby.run();
        return result;
    }
}
