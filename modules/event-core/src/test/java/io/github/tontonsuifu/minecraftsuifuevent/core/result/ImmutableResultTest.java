package io.github.tontonsuifu.minecraftsuifuevent.core.result;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImmutableResultTest {

    @Test
    @DisplayName("試合結果は元の順位リスト変更から独立した変更不能スナップショットである")
    void resultOwnsImmutableRankingSnapshot() {
        RankingEntry first = new RankingEntry(1, "group-1", "1位グループ");
        List<RankingEntry> source = new ArrayList<>(List.of(first));
        GameResult result = new GameResult(
                GameSessionId.create(),
                Instant.parse("2026-07-26T01:30:00Z"),
                source
        );

        source.clear();

        assertEquals(List.of(first), result.ranking());
        assertThrows(
                UnsupportedOperationException.class,
                () -> result.ranking().add(new RankingEntry(2, "group-2", "2位グループ"))
        );
    }
}
