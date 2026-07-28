package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptStatus;

import java.util.Objects;

/**
 * {@code /event escape}の表示用結果です。
 *
 * @param success コマンドが脱出を確定した場合はtrue
 * @param status 純Java完了判定の結果。試合未稼働など判定前はnull
 * @param message プレイヤーへ表示する日本語メッセージ
 */
public record EscapeCommandResult(
        boolean success,
        EscapeAttemptStatus status,
        String message
) {
    public EscapeCommandResult {
        Objects.requireNonNull(message, "message");
    }

    static EscapeCommandResult unavailable(String message) {
        return new EscapeCommandResult(false, null, message);
    }
}
