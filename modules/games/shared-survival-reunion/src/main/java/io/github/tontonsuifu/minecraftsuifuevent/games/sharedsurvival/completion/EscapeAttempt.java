package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * コマンド実行者を中心とした合流・脱出判定の入力。
 *
 * @param roundId 対象ラウンド
 * @param groupId 対象グループ
 * @param executorId コマンド実行者
 * @param positions 判定対象として報告された参加者位置
 * @param tick ラウンド内の論理tick
 */
public record EscapeAttempt(
        RoundId roundId,
        GroupId groupId,
        ParticipantId executorId,
        Map<ParticipantId, WorldPosition> positions,
        long tick
) {

    public EscapeAttempt {
        Objects.requireNonNull(roundId, "roundId");
        Objects.requireNonNull(groupId, "groupId");
        Objects.requireNonNull(executorId, "executorId");
        Objects.requireNonNull(positions, "positions");
        Map<ParticipantId, WorldPosition> copied = new LinkedHashMap<>();
        positions.forEach((participantId, position) -> copied.put(
                Objects.requireNonNull(participantId, "positionsの参加者ID"),
                Objects.requireNonNull(position, "positionsの位置")
        ));
        positions = Map.copyOf(copied);
        if (tick < 0) {
            throw new IllegalArgumentException("tickは0以上である必要があります");
        }
    }
}
