package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;

import java.util.List;
import java.util.Objects;

/** チェックポイントから再構築された、復旧待機状態で利用する純Javaオブジェクト群です。 */
public record RestoredSharedSurvivalState<T>(
        GameSessionId sessionId,
        GameTimerCheckpoint timer,
        List<Participant> participants,
        GroupRegistry groups,
        GroupInventoryRegistry<T> inventories,
        GroupHealthRegistry health,
        List<EscapeRankingEntry> escapeRanking
) {
    public RestoredSharedSurvivalState {
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(timer, "timer");
        participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
        Objects.requireNonNull(groups, "groups");
        Objects.requireNonNull(inventories, "inventories");
        Objects.requireNonNull(health, "health");
        escapeRanking = List.copyOf(Objects.requireNonNull(escapeRanking, "escapeRanking"));
    }
}
