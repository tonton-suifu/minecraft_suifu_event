package io.github.tontonsuifu.minecraftsuifuevent.core.result;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 完了した試合の変更不能な結果スナップショット。
 *
 * @param sessionId 試合ID
 * @param finishedAt 終了時刻
 * @param ranking 順位一覧
 */
public record GameResult(
        GameSessionId sessionId,
        Instant finishedAt,
        List<RankingEntry> ranking
) {

    public GameResult {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(finishedAt, "finishedAt");
        ranking = List.copyOf(Objects.requireNonNull(ranking, "ranking"));
    }
}
