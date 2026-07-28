package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.EscapeAttemptStatus;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;

/**
 * 完了判定結果をプレイヤー向けの日本語へ変換します。
 */
final class EscapeResultMessages {
    private EscapeResultMessages() {
    }

    static EscapeCommandResult from(EscapeAttemptResult result) {
        EscapeAttemptStatus status = result.status();
        if (status == EscapeAttemptStatus.ESCAPED) {
            EscapeRankingEntry entry = result.rankingEntry().orElseThrow();
            return new EscapeCommandResult(
                    true,
                    status,
                    "脱出に成功しました。順位は第" + entry.rank() + "位です。"
            );
        }
        String message = switch (status) {
            case ROUND_MISMATCH -> "現在の試合情報が更新されています。もう一度実行してください。";
            case UNKNOWN_GROUP, EXECUTOR_NOT_IN_GROUP ->
                    "あなたは現在の試合グループに所属していません。";
            case MISSING_MEMBER ->
                    "グループ全員がオンラインでなければ脱出できません。";
            case OTHER_GROUP_MEMBER ->
                    "別グループの参加者を含めて脱出することはできません。";
            case DIMENSION_MISMATCH ->
                    "グループ全員が同じディメンションに集まってください。";
            case OUT_OF_RANGE ->
                    "コマンド実行者を中心とする半径5マス以内に全員で集まってください。";
            case ALREADY_ESCAPED -> "あなたのグループはすでに脱出済みです。";
            case TICK_REGRESSION ->
                    "試合時刻の整合性を確認できませんでした。管理者へ連絡してください。";
            case ROUND_FINISHED -> "この試合はすでに終了しています。";
            case ESCAPED -> throw new IllegalStateException("処理済みの成功結果です");
        };
        return new EscapeCommandResult(false, status, message);
    }
}
