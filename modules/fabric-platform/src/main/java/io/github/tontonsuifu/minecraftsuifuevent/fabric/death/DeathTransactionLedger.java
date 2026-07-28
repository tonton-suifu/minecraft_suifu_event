package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Objects;

/**
 * Minecraft APIに依存せず、死亡トランザクションの待機状態と重複を管理します。
 */
final class DeathTransactionLedger {
    private static final int COMPLETED_HISTORY_LIMIT = 4096;

    private final Map<UUID, Transaction> pending = new LinkedHashMap<>();
    private final Set<UUID> completed = new LinkedHashSet<>();

    Transaction transaction(GroupId groupId, UUID transactionId) {
        if (completed.contains(transactionId)) {
            return null;
        }
        Transaction transaction = pending.computeIfAbsent(
                transactionId,
                ignored -> new Transaction(groupId, transactionId)
        );
        transaction.requireSameGroup(groupId);
        return transaction;
    }

    /**
     * 復旧チェックポイントから複数の死亡トランザクションを一括復元します。
     *
     * <p>すべての計画を先に検証してから台帳へ反映するため、不正な計画が一つでも
     * 含まれる場合は台帳を部分的に変更しません。同じ計画を再適用しても、既存段階を
     * 巻き戻さず不足分だけを補うため冪等です。</p>
     */
    void restoreAll(List<DeathQueueRecoveryPlan> plans) {
        Objects.requireNonNull(plans, "plans");
        Map<UUID, DeathQueueRecoveryPlan> uniquePlans = new LinkedHashMap<>();
        for (DeathQueueRecoveryPlan plan : plans) {
            Objects.requireNonNull(plan, "recovery plan");
            DeathQueueRecoveryPlan duplicate =
                    uniquePlans.putIfAbsent(plan.transactionId(), plan);
            if (duplicate != null && !duplicate.equals(plan)) {
                throw new IllegalArgumentException(
                        "duplicate death transaction has different recovery plans"
                );
            }
            Transaction existing = pending.get(plan.transactionId());
            if (existing != null) {
                existing.requireSameGroup(plan.groupId());
            }
            if (completed.contains(plan.transactionId())) {
                throw new IllegalStateException(
                        "completed death transaction cannot be restored"
                );
            }
        }

        for (DeathQueueRecoveryPlan plan : uniquePlans.values()) {
            Transaction transaction = transaction(plan.groupId(), plan.transactionId());
            for (Map.Entry<UUID, Phase> entry : plan.playerPhases().entrySet()) {
                transaction.enqueue(entry.getKey(), entry.getValue());
            }
        }
    }

    List<Transaction> pendingTransactions() {
        return List.copyOf(pending.values());
    }

    boolean completeIfDomainFinished(UUID transactionId, boolean domainDeathFinished) {
        Transaction transaction = pending.get(transactionId);
        if (transaction == null
                || !transaction.players.isEmpty()
                || !domainDeathFinished) {
            return false;
        }
        pending.remove(transactionId);
        if (completed.size() >= COMPLETED_HISTORY_LIMIT) {
            completed.remove(completed.iterator().next());
        }
        completed.add(transactionId);
        return true;
    }

    boolean isPending(UUID transactionId) {
        return pending.containsKey(transactionId);
    }

    /**
     * activationの解除時に一時キューと重複排除履歴を破棄します。
     *
     * <p>共有体力正本は変更しないため、次回activationでチェックポイントから
     * 同じ死亡トランザクションを安全に再構築できます。</p>
     */
    void clear() {
        pending.clear();
        completed.clear();
    }

    enum Phase {
        KILL_REQUIRED,
        WAITING_FOR_RESPAWN,
        RELOCATION_REQUIRED
    }

    static final class Player {
        final UUID playerId;
        Phase phase;

        private Player(UUID playerId, Phase phase) {
            this.playerId = playerId;
            this.phase = phase;
        }
    }

    static final class Transaction {
        final GroupId groupId;
        final UUID transactionId;
        final Map<UUID, Player> players = new LinkedHashMap<>();
        final Set<ReservedSpawnLocation> reservedLocations = new LinkedHashSet<>();

        private Transaction(GroupId groupId, UUID transactionId) {
            this.groupId = groupId;
            this.transactionId = transactionId;
        }

        void requireSameGroup(GroupId actualGroupId) {
            if (!groupId.equals(actualGroupId)) {
                throw new IllegalArgumentException(
                        "one death transaction cannot span multiple groups"
                );
            }
        }

        void enqueue(UUID playerId, Phase requestedPhase) {
            players.compute(playerId, (ignored, current) -> {
                if (current == null) {
                    return new Player(playerId, requestedPhase);
                }
                // より進んだ段階を巻き戻さず、重複通知を冪等に処理する。
                if (requestedPhase.ordinal() > current.phase.ordinal()) {
                    current.phase = requestedPhase;
                }
                return current;
            });
        }
    }
}
