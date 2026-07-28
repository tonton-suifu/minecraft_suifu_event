package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;

import java.util.List;
import java.util.Objects;

/**
 * ロビーを確定する前に生成する、変更不能な開始計画です。
 *
 * <p>プラットフォーム層はこの計画を使って安全地点探索などの失敗し得る準備を行い、
 * すべて成功した後に {@link SharedSurvivalLobby#commitStart(SharedSurvivalStartPlan)}
 * へ渡します。計画を生成しただけではロビーはロックされません。</p>
 */
public final class SharedSurvivalStartPlan {
    private final Object lobbyIdentity;
    private final long participantRevision;
    private final long planSequence;
    private final List<Participant> participants;
    private final GroupRegistry groups;

    SharedSurvivalStartPlan(
            Object lobbyIdentity,
            long participantRevision,
            long planSequence,
            List<Participant> participants,
            GroupRegistry groups
    ) {
        this.lobbyIdentity = Objects.requireNonNull(lobbyIdentity, "lobbyIdentity");
        this.participantRevision = participantRevision;
        this.planSequence = planSequence;
        this.participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
        this.groups = Objects.requireNonNull(groups, "groups");
    }

    /**
     * 計画作成時点の参加者一覧を返します。
     *
     * @return 登録順を保った変更不能な参加者スナップショット
     */
    public List<Participant> participants() {
        return participants;
    }

    /**
     * 計画作成時に割り当てたグループ正本候補を返します。
     *
     * @return コミット成功時にそのまま正本になるグループ台帳
     */
    public GroupRegistry groups() {
        return groups;
    }

    boolean belongsTo(Object identity) {
        return lobbyIdentity == identity;
    }

    long participantRevision() {
        return participantRevision;
    }

    long planSequence() {
        return planSequence;
    }
}
