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
    private final Object lobbyIdentity = new Object();

    private LobbyState state = LobbyState.WAITING;
    private GroupRegistry confirmedGroups;
    private long participantRevision;
    private long nextPlanSequence;
    private long latestPlanSequence = -1L;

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
        participantRevision++;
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
        if (participantsById.remove(participantId) == null) {
            return false;
        }
        participantRevision++;
        return true;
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
     * 参加者を2人または3人のグループへ仮割当し、開始計画を作成します。
     *
     * <p>この処理だけではロビーをロックしません。呼び出し側は安全地点探索などの
     * 失敗し得る準備を終えた後、同じ計画を {@link #commitStart(SharedSurvivalStartPlan)}
     * へ渡してください。新しい計画が正常に作成されると、それ以前の計画は失効します。</p>
     *
     * @param random グループのシャッフルに使う乱数生成器
     * @return 参加者スナップショットと仮グループ台帳を保持する開始計画
     * @throws IllegalStateException 既に確定済みの場合
     * @throws IllegalArgumentException 参加人数が2〜20人でない場合
     */
    public synchronized SharedSurvivalStartPlan prepareStart(RandomGenerator random) {
        requireWaiting();
        Objects.requireNonNull(random, "random");

        // 割当に失敗してもロビー状態と最新計画を変更せず、再試行できるようにします。
        List<Participant> participantSnapshot = participants();
        List<PlayerGroup> groups = groupAllocator.allocate(participantSnapshot, random);
        GroupRegistry registry = new GroupRegistry(groups);
        long planSequence = nextPlanSequence++;
        SharedSurvivalStartPlan plan = new SharedSurvivalStartPlan(
                lobbyIdentity,
                participantRevision,
                planSequence,
                participantSnapshot,
                registry
        );
        latestPlanSequence = planSequence;
        return plan;
    }

    /**
     * 準備済みの開始計画を正本として採用し、ロビーをロックします。
     *
     * <p>別ロビーの計画、最新でない計画、計画作成後に参加者が変化した計画は
     * 拒否します。拒否された場合、ロビーは {@link LobbyState#WAITING} のままです。</p>
     *
     * @param plan {@link #prepareStart(RandomGenerator)} が返した最新の計画
     * @return 計画内に保持されていたものと同一インスタンスのグループ正本
     * @throws IllegalStateException ロビーが確定済み、または計画が失効している場合
     * @throws IllegalArgumentException 別ロビーが生成した計画の場合
     */
    public synchronized GroupRegistry commitStart(SharedSurvivalStartPlan plan) {
        Objects.requireNonNull(plan, "plan");
        requireWaiting();
        if (!plan.belongsTo(lobbyIdentity)) {
            throw new IllegalArgumentException("別のロビーで作成された開始計画は使用できません");
        }
        if (plan.planSequence() != latestPlanSequence
                || plan.participantRevision() != participantRevision
                || !plan.participants().equals(participants())) {
            throw new IllegalStateException("開始計画の作成後にロビーが変更されています");
        }

        // 仮台帳を再構築せず、準備処理が参照した同じインスタンスを正本にします。
        confirmedGroups = plan.groups();
        state = LobbyState.LOCKED;
        return confirmedGroups;
    }

    /**
     * ランタイム正本を一度も保存できなかった開始だけを取り消し、再試行可能にします。
     *
     * <p>呼び出し側は、初回チェックポイントが存在しないことを確認した場合に限り使用します。
     * 別計画や古い計画では確定済みロビーを解除できません。</p>
     *
     * @param plan 直前に確定した、このロビーの最新開始計画
     */
    public synchronized void cancelCommittedStart(SharedSurvivalStartPlan plan) {
        Objects.requireNonNull(plan, "plan");
        if (state != LobbyState.LOCKED
                || !plan.belongsTo(lobbyIdentity)
                || plan.planSequence() != latestPlanSequence
                || plan.participantRevision() != participantRevision
                || confirmedGroups != plan.groups()) {
            throw new IllegalStateException("現在の確定済み開始計画だけを取り消せます");
        }
        confirmedGroups = null;
        state = LobbyState.WAITING;
        // 同じ計画を再commitできないよう無効化し、再試行では必ずprepareStartし直します。
        latestPlanSequence = -1L;
    }

    /**
     * 開始計画の作成とコミットを連続実行する互換用ショートカットです。
     *
     * @param random グループのシャッフルに使う乱数生成器
     * @return 確定したグループ台帳
     * @throws IllegalStateException 既に確定済みの場合
     * @throws IllegalArgumentException 参加人数が2〜20人でない場合
     */
    public synchronized GroupRegistry confirmStart(RandomGenerator random) {
        return commitStart(prepareStart(random));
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

    /**
     * 開始確定時に生成したグループ正本を返します。
     *
     * <p>再構築した同値オブジェクトではなく、{@link #confirmStart(RandomGenerator)} が返した
     * ものと同じインスタンスです。試合初期化後も所属判定の正本を一本化するために使用します。</p>
     *
     * @return 確定済みグループ正本
     * @throws IllegalStateException 開始確定前の場合
     */
    public synchronized GroupRegistry confirmedGroupRegistry() {
        if (confirmedGroups == null) {
            throw new IllegalStateException("グループはまだ確定していません");
        }
        return confirmedGroups;
    }

    private void requireWaiting() {
        if (state != LobbyState.WAITING) {
            throw new IllegalStateException("開始確定後はロビーを変更できません");
        }
    }
}
