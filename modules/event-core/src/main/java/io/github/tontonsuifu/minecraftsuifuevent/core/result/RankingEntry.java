package io.github.tontonsuifu.minecraftsuifuevent.core.result;

import java.util.Objects;

/**
 * 試合結果の1順位を表す不変値。
 *
 * @param rank 1始まりの順位
 * @param subjectId 順位対象の安定した識別子
 * @param displayName 表示名
 */
public record RankingEntry(int rank, String subjectId, String displayName) {

    public RankingEntry {
        if (rank < 1) {
            throw new IllegalArgumentException("rankは1以上である必要があります");
        }
        Objects.requireNonNull(subjectId, "subjectId");
        Objects.requireNonNull(displayName, "displayName");
        if (subjectId.isBlank()) {
            throw new IllegalArgumentException("subjectIdは空にできません");
        }
        if (displayName.isBlank()) {
            throw new IllegalArgumentException("displayNameは空にできません");
        }
    }
}
