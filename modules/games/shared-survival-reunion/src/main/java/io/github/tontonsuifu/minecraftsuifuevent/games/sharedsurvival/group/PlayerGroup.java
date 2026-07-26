package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 2人または3人で構成されるグループの不変スナップショット。
 *
 * @param id グループID
 * @param members 所属メンバー
 */
public record PlayerGroup(GroupId id, List<Participant> members) {

    public PlayerGroup {
        Objects.requireNonNull(id, "id");
        members = List.copyOf(Objects.requireNonNull(members, "members"));
        if (members.size() < 2 || members.size() > 3) {
            throw new IllegalArgumentException("グループ人数は2人または3人である必要があります");
        }

        Set<ParticipantId> memberIds = new HashSet<>();
        for (Participant member : members) {
            Objects.requireNonNull(member, "membersにnullは指定できません");
            if (!memberIds.add(member.id())) {
                throw new IllegalArgumentException("同じ参加者をグループ内へ重複登録できません: " + member.id());
            }
        }
    }

    /**
     * 指定参加者が所属するかをUUIDベースで判定する。
     *
     * @param participantId 参加者ID
     * @return 所属する場合はtrue
     */
    public boolean contains(ParticipantId participantId) {
        Objects.requireNonNull(participantId, "participantId");
        return members.stream().anyMatch(member -> member.id().equals(participantId));
    }
}
