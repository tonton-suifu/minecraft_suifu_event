package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DeathQueueRecoveryPlanTest {

    @Test
    void sourceと既死亡のメンバーを再killせず未死亡のオフラインメンバーだけkill待ちにする() {
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID source = UUID.randomUUID();
        UUID propagated = UUID.randomUUID();
        UUID offlineNotKilled = UUID.randomUUID();
        Set<UUID> members = Set.of(source, propagated, offlineNotKilled);
        DeathSnapshot death = new DeathSnapshot(
                UUID.randomUUID(),
                source,
                members,
                members,
                Set.of(offlineNotKilled)
        );

        DeathQueueRecoveryPlan plan = DeathQueueRecoveryPlan.create(
                groupId,
                members,
                death,
                Map.of(
                        source, DeathQueueRecoveryPlan.PlayerPresence.ONLINE_ALIVE,
                        propagated, DeathQueueRecoveryPlan.PlayerPresence.DEAD,
                        offlineNotKilled, DeathQueueRecoveryPlan.PlayerPresence.OFFLINE
                )
        );

        assertEquals(
                DeathTransactionLedger.Phase.RELOCATION_REQUIRED,
                plan.playerPhases().get(source)
        );
        assertEquals(
                DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN,
                plan.playerPhases().get(propagated)
        );
        assertEquals(
                DeathTransactionLedger.Phase.KILL_REQUIRED,
                plan.playerPhases().get(offlineNotKilled)
        );
    }

    @Test
    void 不在だが既死亡扱いのメンバーは再killせず再配置待ちにする() {
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID source = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        Set<UUID> members = Set.of(source, member);
        DeathSnapshot death = new DeathSnapshot(
                UUID.randomUUID(),
                source,
                members,
                members,
                Set.of()
        );

        DeathQueueRecoveryPlan plan = DeathQueueRecoveryPlan.create(
                groupId,
                members,
                death,
                Map.of()
        );

        assertEquals(
                DeathTransactionLedger.Phase.RELOCATION_REQUIRED,
                plan.playerPhases().get(source)
        );
        assertEquals(
                DeathTransactionLedger.Phase.RELOCATION_REQUIRED,
                plan.playerPhases().get(member)
        );
    }

    @Test
    void deathSnapshotと確定グループが完全一致しなければ復旧を拒否する() {
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID source = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        UUID unexpected = UUID.randomUUID();
        DeathSnapshot death = new DeathSnapshot(
                UUID.randomUUID(),
                source,
                Set.of(source, unexpected),
                Set.of(source, unexpected),
                Set.of()
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> DeathQueueRecoveryPlan.create(
                        groupId,
                        Set.of(source, member),
                        death,
                        Map.of()
                )
        );
    }

    @Test
    void 台帳への同一復旧計画の再適用は冪等で段階を巻き戻さない() {
        DeathTransactionLedger ledger = new DeathTransactionLedger();
        GroupId groupId = new GroupId(UUID.randomUUID());
        UUID transactionId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        DeathQueueRecoveryPlan initial = new DeathQueueRecoveryPlan(
                groupId,
                transactionId,
                Map.of(playerId, DeathTransactionLedger.Phase.RELOCATION_REQUIRED)
        );
        DeathQueueRecoveryPlan older = new DeathQueueRecoveryPlan(
                groupId,
                transactionId,
                Map.of(playerId, DeathTransactionLedger.Phase.KILL_REQUIRED)
        );

        ledger.restoreAll(List.of(initial));
        ledger.restoreAll(List.of(initial, initial));
        ledger.restoreAll(List.of(older));

        DeathTransactionLedger.Transaction transaction =
                ledger.transaction(groupId, transactionId);
        assertEquals(1, transaction.players.size());
        assertEquals(
                DeathTransactionLedger.Phase.RELOCATION_REQUIRED,
                transaction.players.get(playerId).phase
        );
    }

    @Test
    void 一括復旧の検証失敗時は先行計画も反映しない() {
        DeathTransactionLedger ledger = new DeathTransactionLedger();
        UUID transactionId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        GroupId firstGroup = new GroupId(UUID.randomUUID());
        GroupId conflictingGroup = new GroupId(UUID.randomUUID());
        DeathQueueRecoveryPlan first = new DeathQueueRecoveryPlan(
                firstGroup,
                transactionId,
                Map.of(playerId, DeathTransactionLedger.Phase.KILL_REQUIRED)
        );
        DeathQueueRecoveryPlan conflicting = new DeathQueueRecoveryPlan(
                conflictingGroup,
                transactionId,
                Map.of(playerId, DeathTransactionLedger.Phase.KILL_REQUIRED)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> ledger.restoreAll(List.of(first, conflicting))
        );
        assertEquals(0, ledger.pendingTransactions().size());
    }
}
