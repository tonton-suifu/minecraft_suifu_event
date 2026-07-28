package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.TimeLimitResult;

import java.util.Objects;

/**
 * 制限時間終了について、純Java判定と終了保存の双方を表します。
 *
 * @param success 終了保存まで完了した場合はtrue
 * @param domainResult 純Java正本へ制限時間を適用した結果
 * @param message 管理者向け日本語メッセージ
 */
public record TimeLimitCompletionResult(
        boolean success,
        TimeLimitResult domainResult,
        String message
) {
    public TimeLimitCompletionResult {
        Objects.requireNonNull(domainResult, "domainResult");
        Objects.requireNonNull(message, "message");
    }
}
