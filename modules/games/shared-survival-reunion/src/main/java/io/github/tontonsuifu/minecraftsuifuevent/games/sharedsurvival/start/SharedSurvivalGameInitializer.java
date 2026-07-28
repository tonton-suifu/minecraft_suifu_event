package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupAllocator;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * 確定済みロビーからGAME-001の新規試合正本を原子的に組み立てます。
 *
 * <p>Minecraftの型を受け取らず、アイテム型と複製方法を呼び出し側から受け取ります。
 * 全グループの初期化と整合性検証が完了するまで、生成途中のレジストリは外部へ公開しません。</p>
 */
public final class SharedSurvivalGameInitializer {
    /** {@link GroupAllocator} と共有する開始可能な最小人数。 */
    public static final int MIN_PARTICIPANTS = GroupAllocator.MIN_PARTICIPANTS;
    /** {@link GroupAllocator} と共有する開始可能な最大人数。 */
    public static final int MAX_PARTICIPANTS = GroupAllocator.MAX_PARTICIPANTS;

    /**
     * ロビーで確定した所属を維持したまま、新しい試合正本を作成します。
     *
     * @param lobby 開始確定済みロビー
     * @param starterItem 各グループの共有在庫slot 0へ設定する初期アイテム
     * @param copier アイテムを完全複製する関数
     * @param <T> プラットフォーム層が使用するアイテム型
     * @return すべての初期化と検証が完了した正本群
     * @throws IllegalStateException ロビーが開始確定前の場合
     * @throws IllegalArgumentException 人数または所属に不整合がある場合
     */
    public <T> InitializedSharedSurvivalGame<T> initialize(
            SharedSurvivalLobby lobby,
            T starterItem,
            UnaryOperator<T> copier
    ) {
        Objects.requireNonNull(lobby, "lobby");
        Objects.requireNonNull(starterItem, "starterItem");
        Objects.requireNonNull(copier, "copier");

        List<Participant> participants = lobby.participants();
        GroupRegistry groups = lobby.confirmedGroupRegistry();
        validateParticipants(participants, groups);

        GroupInventoryRegistry<T> inventories = new GroupInventoryRegistry<>(copier);
        GroupHealthRegistry health = new GroupHealthRegistry();
        for (PlayerGroup group : groups.groups()) {
            // initializeStarterItemが全36枠を空で作り、slot 0だけを初期値へ変更する。
            inventories.inventoryOf(group.id()).initializeStarterItem(starterItem);
            // healthOfが最大体力20.0、死亡処理なしの新しい正本を作る。
            health.healthOf(group.id());
        }

        // 全正本が揃ったことを確認してから、初めて呼び出し側へ公開する。
        if (inventories.size() != groups.groups().size()
                || health.size() != groups.groups().size()) {
            throw new IllegalStateException("全グループの開始正本を生成できませんでした");
        }
        return new InitializedSharedSurvivalGame<>(
                participants,
                groups,
                inventories,
                health,
                List.of()
        );
    }

    private void validateParticipants(
            List<Participant> participants,
            GroupRegistry groups
    ) {
        if (participants.size() < MIN_PARTICIPANTS
                || participants.size() > MAX_PARTICIPANTS) {
            throw new IllegalArgumentException("参加人数は2人以上20人以下である必要があります");
        }

        Map<ParticipantId, Participant> lobbyParticipants = indexParticipants(participants);
        Map<ParticipantId, Participant> groupedParticipants = new LinkedHashMap<>();
        for (PlayerGroup group : groups.groups()) {
            for (Participant member : group.members()) {
                Participant previous = groupedParticipants.putIfAbsent(member.id(), member);
                if (previous != null) {
                    throw new IllegalArgumentException("参加者が複数グループへ所属しています");
                }
            }
        }
        if (!lobbyParticipants.equals(groupedParticipants)) {
            throw new IllegalArgumentException("ロビー参加者とグループ所属が一致しません");
        }
    }

    private Map<ParticipantId, Participant> indexParticipants(List<Participant> participants) {
        Map<ParticipantId, Participant> indexed = new LinkedHashMap<>();
        for (Participant participant : participants) {
            Participant value = Objects.requireNonNull(participant, "participant");
            if (indexed.putIfAbsent(value.id(), value) != null) {
                throw new IllegalArgumentException("ロビー参加者のUUIDが重複しています");
            }
        }
        return indexed;
    }
}
