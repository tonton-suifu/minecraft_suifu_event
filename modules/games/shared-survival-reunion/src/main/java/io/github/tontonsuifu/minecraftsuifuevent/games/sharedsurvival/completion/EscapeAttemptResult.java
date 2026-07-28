package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;

import java.util.Objects;
import java.util.Optional;

/**
 * 合流・脱出判定結果。成功時だけ順位エントリーを含む。
 *
 * @param status 結果種別
 * @param rankingEntry 新たに確定した順位
 */
public record EscapeAttemptResult(
        EscapeAttemptStatus status,
        Optional<EscapeRankingEntry> rankingEntry
) {

    public EscapeAttemptResult {
        Objects.requireNonNull(status, "status");
        rankingEntry = Objects.requireNonNull(rankingEntry, "rankingEntry");
        if ((status == EscapeAttemptStatus.ESCAPED) != rankingEntry.isPresent()) {
            throw new IllegalArgumentException("ESCAPEDの場合だけrankingEntryを指定できます");
        }
    }

    static EscapeAttemptResult rejected(EscapeAttemptStatus status) {
        return new EscapeAttemptResult(status, Optional.empty());
    }

    static EscapeAttemptResult escaped(EscapeRankingEntry entry) {
        return new EscapeAttemptResult(EscapeAttemptStatus.ESCAPED, Optional.of(entry));
    }
}
