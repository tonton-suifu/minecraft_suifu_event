package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;

import java.util.List;
import java.util.Objects;

/**
 * GAME-001の開始処理が完成させた正本群です。
 *
 * <p>この集約自体は不変で、参加者一覧と脱出順位も変更不能なスナップショットです。
 * 共有在庫と共有体力は試合中に更新する正本であるため、レジストリの参照だけを固定します。</p>
 *
 * @param participants 開始時点の参加者
 * @param groups ロビーで確定したグループ正本
 * @param inventories グループ別共有在庫正本
 * @param health グループ別共有体力正本
 * @param escapeRanking 脱出順位。新規試合では空
 * @param <T> プラットフォーム層が使用するアイテム型
 */
public record InitializedSharedSurvivalGame<T>(
        List<Participant> participants,
        GroupRegistry groups,
        GroupInventoryRegistry<T> inventories,
        GroupHealthRegistry health,
        List<EscapeRankingEntry> escapeRanking
) {
    public InitializedSharedSurvivalGame {
        participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
        Objects.requireNonNull(groups, "groups");
        Objects.requireNonNull(inventories, "inventories");
        Objects.requireNonNull(health, "health");
        escapeRanking = List.copyOf(Objects.requireNonNull(escapeRanking, "escapeRanking"));
    }
}
