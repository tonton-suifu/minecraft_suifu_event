package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupAllocator;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * GAME-001 の参加受付と開始時のグループ確定を管理する。
 *
 * <p>参加者の同一性は表示名ではなく UUID を内包する {@link ParticipantId} で判定する。
 * グループ確定に失敗した場合は {@link LobbyState#WAITING} のままとし、
 * 人数調整後に再試行できる。</p>
 */
public final class SharedSurvivalLobby {
    private final GroupAllocator groupAllocator;
    private final Map<ParticipantId, Participant> participantsById = new LinkedHashMap<>();

    private LobbyState state = LobbyState.WAITING;
    private GroupRegistry confirmedGroups;

    /**
     * 標準のグループ割当器を使用する空のロビーを作成する。
     */
    public SharedSurvivalLobby() {
        this(new GroupAllocator());
    }

    SharedSurvivalLobby(GroupAllocator groupAllocator) {
        this.groupAllocator = Objects.requireNonNull(groupAllocator, "groupAllocator");
    }

    /**
     * 参加者をロビーへ登録する。
     *
     * @param participant UUID と表示名を保持する参加者
     * @throws IllegalStateException ロビーが確定済みの場合
     * @throws IllegalArgumentException 同じ UUID が既に登録されている場合
     */
    public synchronized void join(Participant participant) {
        requireWaiting();
        Objects.requireNonNull(participant, "participant");
        if (participantsById.putIfAbsent(participant.id(), participant) != null) {
            throw new IllegalArgumentException(
                    "同じUUIDの参加者は重複登録できません: " + participant.id().value());
        }
    }

    /**
     * UUID が一致する参加者をロビーから退出させる。
     *
     * @param participantId 退出する参加者のID
     * @return 登録済み参加者を削除した場合は {@code true}
     * @throws IllegalStateException ロビーが確定済みの場合
     */
    public synchronized boolean leave(ParticipantId participantId) {
        requireWaiting();
        Objects.requireNonNull(participantId, "participantId");
        return participantsById.remove(participantId) != null;
    }

    /**
     * 現在の登録順を保った変更不能な参加者一覧を返す。
     *
     * @return 参加者一覧のスナップショット
     */
    public synchronized List<Participant> participants() {
        return List.copyOf(participantsById.values());
    }

    /**
     * 現在の参加人数を返す。
     *
     * @return 参加人数
     */
    public synchronized int participantCount() {
        return participantsById.size();
    }

    /**
     * 現在のロビー状態を返す。
     *
     * @return ロビー状態
     */
    public synchronized LobbyState state() {
        return state;
    }

    /**
     * 参加者を2人または3人のグループへ割り当て、ロビーを確定する。
     *
     * <p>開始時点の参加人数が10〜20人でなければ確定しない。
     * 実際の編成規則と1人グループの禁止は {@link GroupAllocator} に委譲する。</p>
     *
     * @param random グループのシャッフルに使う乱数生成器
     * @return 確定したグループ台帳
     * @throws IllegalStateException 既に確定済みの場合
     * @throws IllegalArgumentException 参加人数が10〜20人でない場合
     */
    public synchronized GroupRegistry confirmStart(RandomGenerator random) {
        requireWaiting();
        Objects.requireNonNull(random, "random");

        // 割当に成功してから状態を更新し、人数不足などの失敗時は再試行可能にする。
        List<PlayerGroup> groups = groupAllocator.allocate(participants(), random);
        GroupRegistry registry = new GroupRegistry(groups);
        confirmedGroups = registry;
        state = LobbyState.LOCKED;
        return registry;
    }

    /**
     * 管理者確認用に、確定した全グループとメンバーを返す。
     *
     * @return 確定順を保った変更不能なグループ一覧
     * @throws IllegalStateException 開始確定前の場合
     */
    public synchronized List<PlayerGroup> groupsForAdmin() {
        if (confirmedGroups == null) {
            throw new IllegalStateException("グループはまだ確定していません");
        }
        return confirmedGroups.groups();
    }

    private void requireWaiting() {
        if (state != LobbyState.WAITING) {
            throw new IllegalStateException("開始確定後はロビーを変更できません");
        }
    }
}
