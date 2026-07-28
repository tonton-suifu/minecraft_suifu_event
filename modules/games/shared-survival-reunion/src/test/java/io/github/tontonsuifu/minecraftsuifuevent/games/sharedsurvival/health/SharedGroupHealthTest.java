package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedGroupHealthTest {
    private final UUID memberA = UUID.randomUUID();
    private final UUID memberB = UUID.randomUUID();
    private final UUID memberC = UUID.randomUUID();
    private final Set<UUID> members = Set.of(memberA, memberB, memberC);

    @Test
    void 初期値は最大体力20である() {
        HealthSnapshot snapshot = new SharedGroupHealth().snapshot();

        assertEquals(20.0, snapshot.health());
        assertEquals(0, snapshot.revision());
        assertTrue(snapshot.death().isEmpty());
    }

    @Test
    void 確定ダメージと回復を直列適用し範囲内に丸める() {
        SharedGroupHealth health = new SharedGroupHealth();

        HealthUpdateResult damaged = health.apply(change(0, HealthChangeOperation.Type.DAMAGE, 7.5));
        HealthUpdateResult healed = health.apply(change(1, HealthChangeOperation.Type.HEAL, 100.0));

        assertEquals(HealthUpdateResult.Status.APPLIED, damaged.status());
        assertEquals(12.5, damaged.snapshot().health());
        assertEquals(HealthUpdateResult.Status.APPLIED, healed.status());
        assertEquals(20.0, healed.snapshot().health());
        assertEquals(2, healed.snapshot().revision());
    }

    @Test
    void 同一操作は二重適用せず古いrevisionは正本を返す() {
        SharedGroupHealth health = new SharedGroupHealth();
        UUID operationId = UUID.randomUUID();
        HealthChangeOperation operation = new HealthChangeOperation(
                operationId, 0, memberA, HealthChangeOperation.Type.DAMAGE, 4.0
        );

        assertEquals(HealthUpdateResult.Status.APPLIED, health.apply(operation).status());
        assertEquals(HealthUpdateResult.Status.DUPLICATE, health.apply(operation).status());
        HealthUpdateResult stale = health.apply(change(0, HealthChangeOperation.Type.HEAL, 1.0));

        assertEquals(HealthUpdateResult.Status.REVISION_MISMATCH, stale.status());
        assertEquals(16.0, stale.snapshot().health());
        assertEquals(1, stale.snapshot().revision());
    }

    @Test
    void 同じrevisionの同時操作は一方だけ成立する() throws Exception {
        SharedGroupHealth health = new SharedGroupHealth();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return health.apply(change(0, HealthChangeOperation.Type.DAMAGE, 2.0)).status();
            });
            var second = executor.submit(() -> {
                start.await();
                return health.apply(change(0, HealthChangeOperation.Type.DAMAGE, 3.0)).status();
            });
            start.countDown();

            Set<HealthUpdateResult.Status> statuses = Set.of(
                    first.get(5, TimeUnit.SECONDS),
                    second.get(5, TimeUnit.SECONDS)
            );
            assertEquals(Set.of(
                    HealthUpdateResult.Status.APPLIED,
                    HealthUpdateResult.Status.REVISION_MISMATCH
            ), statuses);
        }
        assertTrue(health.snapshot().health() == 18.0 || health.snapshot().health() == 17.0);
        assertEquals(1, health.snapshot().revision());
    }

    @Test
    void 確定死亡をオンライン死亡とオフライン死亡待ちへ一度だけ分配する() {
        SharedGroupHealth health = new SharedGroupHealth();
        UUID deathId = UUID.randomUUID();

        DeathConfirmationResult result = health.confirmDeath(
                new DeathConfirmation(deathId, 0, memberA),
                members,
                Set.of(memberA, memberB)
        );
        GroupDeathDirective directive = result.directive().orElseThrow();

        assertEquals(DeathConfirmationResult.Status.STARTED, result.status());
        assertEquals(deathId, directive.transactionId());
        assertEquals(memberA, directive.sourcePlayerId());
        assertEquals(Set.of(memberB), directive.onlineMembersToKill());
        assertFalse(directive.onlineMembersToKill().contains(memberA));
        assertEquals(Set.of(memberC), directive.offlineMembersAwaitingDeath());
        assertEquals(members, directive.membersToRelocate());
        assertEquals(0.0, result.snapshot().health());
        assertTrue(health.pendingDeathFor(memberC).isPresent());
        assertTrue(health.pendingDeathFor(memberB).isEmpty());

        assertEquals(
                DeathConfirmationResult.Status.DUPLICATE,
                health.confirmDeath(
                        new DeathConfirmation(deathId, 0, memberA),
                        members,
                        Set.of(memberA, memberB)
                ).status()
        );
        assertEquals(
                DeathConfirmationResult.Status.DEATH_ALREADY_IN_PROGRESS,
                health.confirmDeath(
                        new DeathConfirmation(UUID.randomUUID(), 1, memberB),
                        members,
                        Set.of(memberA, memberB)
                ).status()
        );
    }

    @Test
    void 死亡処理中は体力変化を拒否する() {
        SharedGroupHealth health = deathInProgress();

        HealthUpdateResult result = health.apply(
                change(1, HealthChangeOperation.Type.HEAL, 10.0)
        );

        assertEquals(HealthUpdateResult.Status.DEATH_IN_PROGRESS, result.status());
        assertEquals(0.0, result.snapshot().health());
        assertEquals(1, result.snapshot().revision());
    }

    @Test
    void 全員の再配置が完了した時だけ体力を20へ戻す() {
        SharedGroupHealth health = deathInProgress();
        UUID transactionId = health.snapshot().death().orElseThrow().transactionId();

        RelocationResult first = relocate(health, transactionId, memberA, 1);
        RelocationResult second = relocate(health, transactionId, memberB, 2);
        RelocationResult last = relocate(health, transactionId, memberC, 3);

        assertEquals(RelocationResult.Status.RECORDED, first.status());
        assertEquals(0.0, first.snapshot().health());
        assertEquals(RelocationResult.Status.RECORDED, second.status());
        assertTrue(second.snapshot().death().isPresent());
        assertEquals(RelocationResult.Status.GROUP_RESTORED, last.status());
        assertEquals(20.0, last.snapshot().health());
        assertTrue(last.snapshot().death().isEmpty());
        assertTrue(health.pendingDeathFor(memberC).isEmpty());
    }

    @Test
    void 不正な再配置完了は死亡状態を変更しない() {
        SharedGroupHealth health = deathInProgress();
        UUID transactionId = health.snapshot().death().orElseThrow().transactionId();

        RelocationResult stale = relocate(health, transactionId, memberA, 0);
        RelocationResult wrongTransaction = health.completeRelocation(new RelocationCompletion(
                UUID.randomUUID(), 1, UUID.randomUUID(), memberA
        ));
        RelocationResult unknownPlayer = health.completeRelocation(new RelocationCompletion(
                UUID.randomUUID(), 1, transactionId, UUID.randomUUID()
        ));

        assertEquals(RelocationResult.Status.REVISION_MISMATCH, stale.status());
        assertEquals(RelocationResult.Status.TRANSACTION_MISMATCH, wrongTransaction.status());
        assertEquals(RelocationResult.Status.PLAYER_NOT_PENDING, unknownPlayer.status());
        assertEquals(1, health.snapshot().revision());
    }

    @Test
    void チェックポイントで体力と死亡待ちを復元する() {
        SharedGroupHealth original = deathInProgress();
        UUID transactionId = original.snapshot().death().orElseThrow().transactionId();
        relocate(original, transactionId, memberA, 1);
        HealthCheckpoint checkpoint = original.checkpoint();

        SharedGroupHealth restored = SharedGroupHealth.restore(checkpoint);

        assertNotSame(original, restored);
        assertEquals(original.snapshot(), restored.snapshot());
        assertEquals(
                new PendingDeathDirective(transactionId, memberC),
                restored.pendingDeathFor(memberC).orElseThrow()
        );
        assertEquals(RelocationResult.Status.RECORDED,
                relocate(restored, transactionId, memberB, 2).status());
        assertEquals(RelocationResult.Status.GROUP_RESTORED,
                relocate(restored, transactionId, memberC, 3).status());
    }

    @Test
    void 入力型とチェックポイントの不変条件を検証する() {
        assertThrows(IllegalArgumentException.class, () ->
                new HealthChangeOperation(
                        UUID.randomUUID(), 0, memberA,
                        HealthChangeOperation.Type.DAMAGE, Double.NaN
                ));
        assertThrows(IllegalArgumentException.class, () ->
                new HealthCheckpoint(21.0, 0, Optional.empty()));
        assertThrows(IllegalArgumentException.class, () ->
                new HealthCheckpoint(10.0, 0, Optional.of(new DeathSnapshot(
                        UUID.randomUUID(), memberA, members, members, Set.of(memberC)
                ))));
        assertThrows(IllegalArgumentException.class, () ->
                new DeathSnapshot(
                        UUID.randomUUID(), memberA, members, Set.of(memberA), Set.of(memberC)
                ));
    }

    @Test
    void 所属外プレイヤーや矛盾したオンライン集合を拒否する() {
        SharedGroupHealth health = new SharedGroupHealth();

        assertThrows(IllegalArgumentException.class, () -> health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, UUID.randomUUID()),
                members,
                Set.of(memberA)
        ));
        assertThrows(IllegalArgumentException.class, () -> health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, memberA),
                members,
                Set.of(memberA, UUID.randomUUID())
        ));
        assertThrows(IllegalArgumentException.class, () -> health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, memberA),
                members,
                Set.of(memberB)
        ));
        assertThrows(IllegalArgumentException.class, () -> health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, memberA),
                Set.of(memberA),
                Set.of(memberA)
        ));
        assertThrows(NullPointerException.class, () -> health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, memberA),
                new java.util.HashSet<>(java.util.Arrays.asList(memberA, null)),
                Set.of(memberA)
        ));
        assertEquals(new SharedGroupHealth().snapshot(), health.snapshot());
    }

    private HealthChangeOperation change(
            long expectedRevision,
            HealthChangeOperation.Type type,
            double amount
    ) {
        return new HealthChangeOperation(
                UUID.randomUUID(), expectedRevision, memberA, type, amount
        );
    }

    private SharedGroupHealth deathInProgress() {
        SharedGroupHealth health = new SharedGroupHealth();
        health.confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, memberA),
                members,
                Set.of(memberA, memberB)
        );
        return health;
    }

    private RelocationResult relocate(
            SharedGroupHealth health,
            UUID transactionId,
            UUID playerId,
            long expectedRevision
    ) {
        return health.completeRelocation(new RelocationCompletion(
                UUID.randomUUID(), expectedRevision, transactionId, playerId
        ));
    }
}
