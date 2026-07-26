package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 確定済みグループと参加者UUIDの対応を保持する読み取り専用レジストリ。
 *
 * <p>接続オブジェクトではなくUUIDを検索キーにするため、ログアウトで接続が破棄されても
 * 再接続後に同じ所属を復元できる。構築後は変更できず、ラウンド更新時はレジストリごと
 * 交換することで途中状態の観測を防ぐ。</p>
 */
public final class GroupRegistry {
    private final Map<GroupId, PlayerGroup> groupsById;
    private final Map<ParticipantId, GroupId> groupIdsByParticipant;
    private final List<PlayerGroup> groups;

    /**
     * グループ一覧から双方向索引を構築する。
     *
     * @param groups 確定済みグループ
     */
    public GroupRegistry(List<PlayerGroup> groups) {
        Objects.requireNonNull(groups, "groups");

        Map<GroupId, PlayerGroup> byGroup = new LinkedHashMap<>();
        Map<ParticipantId, GroupId> byParticipant = new LinkedHashMap<>();
        for (PlayerGroup group : groups) {
            Objects.requireNonNull(group, "groupsにnullは指定できません");
            if (byGroup.putIfAbsent(group.id(), group) != null) {
                throw new IllegalArgumentException("グループIDが重複しています: " + group.id().value());
            }
            for (Participant member : group.members()) {
                GroupId existing = byParticipant.putIfAbsent(member.id(), group.id());
                if (existing != null) {
                    throw new IllegalArgumentException(
                            "参加者が複数グループへ所属しています: " + member.id().value());
                }
            }
        }

        this.groupsById = Map.copyOf(byGroup);
        this.groupIdsByParticipant = Map.copyOf(byParticipant);
        this.groups = List.copyOf(new ArrayList<>(byGroup.values()));
    }

    /**
     * グループIDからグループを検索する。
     *
     * @param groupId グループID
     * @return 該当グループ
     */
    public Optional<PlayerGroup> findGroup(GroupId groupId) {
        Objects.requireNonNull(groupId, "groupId");
        return Optional.ofNullable(groupsById.get(groupId));
    }

    /**
     * 参加者UUIDから所属グループを検索する唯一の窓口。
     *
     * @param participantId 参加者ID
     * @return 所属グループ
     */
    public Optional<PlayerGroup> findGroupByParticipant(ParticipantId participantId) {
        Objects.requireNonNull(participantId, "participantId");
        GroupId groupId = groupIdsByParticipant.get(participantId);
        return groupId == null ? Optional.empty() : findGroup(groupId);
    }

    /**
     * 参加者UUIDから所属グループIDを検索する。
     *
     * @param participantId 参加者ID
     * @return 所属グループID
     */
    public Optional<GroupId> findGroupId(ParticipantId participantId) {
        Objects.requireNonNull(participantId, "participantId");
        return Optional.ofNullable(groupIdsByParticipant.get(participantId));
    }

    /**
     * 一般参加者へ公開可能な人数だけの所属表示を返す。
     *
     * @param participantId 参加者ID
     * @return メンバー名とグループIDを含まない表示
     */
    public Optional<ParticipantGroupView> participantView(ParticipantId participantId) {
        return findGroupByParticipant(participantId)
                .map(group -> new ParticipantGroupView(group.members().size()));
    }

    /**
     * 全グループの変更不能スナップショットを返す。
     *
     * @return 構築時の順序を保持したグループ一覧
     */
    public List<PlayerGroup> groups() {
        return groups;
    }

    /**
     * 所属済み参加者数を返す。
     *
     * @return 参加者数
     */
    public int participantCount() {
        return groupIdsByParticipant.size();
    }
}
