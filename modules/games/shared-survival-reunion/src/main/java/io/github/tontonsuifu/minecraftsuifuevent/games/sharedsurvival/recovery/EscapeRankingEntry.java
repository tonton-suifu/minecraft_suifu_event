package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.Objects;

/**
 * 脱出済みグループの順位を復旧するための不変値です。
 *
 * @param groupId 脱出したグループ
 * @param rank 1から始まる順位
 * @param escapedAtTick ラウンド開始から単調増加する論理tick。同一tickは同順位として扱う。
 *                      サーバー再起動で0へ戻る実行プロセス固有tickは使用しない
 */
public record EscapeRankingEntry(GroupId groupId, int rank, long escapedAtTick) {
    public EscapeRankingEntry {
        Objects.requireNonNull(groupId, "groupId");
        if (rank < 1) {
            throw new IllegalArgumentException("rank must be at least 1");
        }
        if (escapedAtTick < 0) {
            throw new IllegalArgumentException("escapedAtTick must not be negative");
        }
    }
}
