package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 1グループにつき1つ保持する、サーバー権威の共有体力正本です。
 *
 * <p>すべての更新メソッドを同期化し、revisionが一致する操作だけを受理します。
 * 同じoperation IDの再送は二重適用しません。死亡確定後は再配置が全員分完了するまで
 * ダメージ、回復、追加死亡を受理せず、1つの死亡トランザクションとして扱います。</p>
 */
public final class SharedGroupHealth {
    public static final double MIN_HEALTH = 0.0;
    public static final double MAX_HEALTH = 20.0;
    private static final int DEDUPE_HISTORY_LIMIT = 4096;

    private final Set<UUID> appliedOperationIds = new LinkedHashSet<>();
    private double health = MAX_HEALTH;
    private long revision;
    private MutableDeath death;

    /** 最大値20.0の新しい共有体力を作成します。 */
    public SharedGroupHealth() {
    }

    /** 検証済みチェックポイントから共有体力と進行中の死亡処理を復元します。 */
    public static SharedGroupHealth restore(HealthCheckpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        SharedGroupHealth restored = new SharedGroupHealth();
        restored.health = checkpoint.health();
        restored.revision = checkpoint.revision();
        checkpoint.death().ifPresent(snapshot -> restored.death = MutableDeath.restore(snapshot));
        return restored;
    }

    /**
     * Fabric層で確定したダメージまたは回復を1回だけ適用します。
     *
     * <p>ダメージは0.0、回復は20.0で丸めます。丸めによって数値が変わらない操作も
     * 受理済みとしてrevisionを進め、同じ通知の再送を識別可能にします。</p>
     */
    public synchronized HealthUpdateResult apply(HealthChangeOperation operation) {
        Objects.requireNonNull(operation, "operation");
        if (appliedOperationIds.contains(operation.operationId())) {
            return healthResult(HealthUpdateResult.Status.DUPLICATE);
        }
        if (death != null) {
            return healthResult(HealthUpdateResult.Status.DEATH_IN_PROGRESS);
        }
        if (operation.expectedRevision() != revision) {
            return healthResult(HealthUpdateResult.Status.REVISION_MISMATCH);
        }

        health = switch (operation.type()) {
            case DAMAGE -> Math.max(MIN_HEALTH, health - operation.amount());
            case HEAL -> Math.min(MAX_HEALTH, health + operation.amount());
        };
        remember(operation.operationId());
        revision++;
        return healthResult(HealthUpdateResult.Status.APPLIED);
    }

    /**
     * バニラ処理後に確定した1人の死亡を、グループ全体の死亡へ変換します。
     *
     * @param confirmation 確定死亡。トーテムで防がれた場合は呼び出さない
     * @param groupMemberIds 所属する全プレイヤー
     * @param onlineMemberIds 現在オンラインの所属プレイヤー
     */
    public synchronized DeathConfirmationResult confirmDeath(
            DeathConfirmation confirmation,
            Set<UUID> groupMemberIds,
            Set<UUID> onlineMemberIds
    ) {
        Objects.requireNonNull(confirmation, "confirmation");
        Set<UUID> members = immutableNonEmpty(groupMemberIds, "groupMemberIds");
        Set<UUID> online = Set.copyOf(
                Objects.requireNonNull(onlineMemberIds, "onlineMemberIds")
        );
        if (!members.contains(confirmation.deceasedPlayerId())) {
            throw new IllegalArgumentException("deceased player is not a group member");
        }
        if (!online.contains(confirmation.deceasedPlayerId())) {
            throw new IllegalArgumentException("deceased player must be online");
        }
        if (!members.containsAll(online)) {
            throw new IllegalArgumentException("online players must be group members");
        }
        if (appliedOperationIds.contains(confirmation.operationId())) {
            return deathResult(DeathConfirmationResult.Status.DUPLICATE, Optional.empty());
        }
        // 伝播killから発生した別IDの死亡イベントも、進行中なら再処理しない。
        if (death != null) {
            return deathResult(
                    DeathConfirmationResult.Status.DEATH_ALREADY_IN_PROGRESS,
                    Optional.empty()
            );
        }
        if (confirmation.expectedRevision() != revision) {
            return deathResult(
                    DeathConfirmationResult.Status.REVISION_MISMATCH,
                    Optional.empty()
            );
        }

        Set<UUID> offline = new LinkedHashSet<>(members);
        offline.removeAll(online);
        Set<UUID> propagatedOnlineDeaths = new LinkedHashSet<>(online);
        // 発端本人は既に死亡確定済みなので、二重killせず伝播対象から除外する。
        propagatedOnlineDeaths.remove(confirmation.deceasedPlayerId());
        UUID transactionId = confirmation.operationId();
        death = new MutableDeath(
                transactionId,
                confirmation.deceasedPlayerId(),
                members,
                members,
                offline
        );
        health = MIN_HEALTH;
        remember(confirmation.operationId());
        revision++;

        GroupDeathDirective directive = new GroupDeathDirective(
                transactionId,
                confirmation.deceasedPlayerId(),
                propagatedOnlineDeaths,
                offline,
                members
        );
        return deathResult(
                DeathConfirmationResult.Status.STARTED,
                Optional.of(directive)
        );
    }

    /**
     * 再接続者に未処理の死亡があれば、Fabric層が強制死亡・再配置するための指示を返します。
     *
     * <p>読み取りだけでは保留状態を解除しません。安全な再配置の成功後に
     * {@link #completeRelocation(RelocationCompletion)} を呼び出してください。</p>
     */
    public synchronized Optional<PendingDeathDirective> pendingDeathFor(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        if (death == null || !death.offlineMembersAwaitingDeath.contains(playerId)) {
            return Optional.empty();
        }
        return Optional.of(new PendingDeathDirective(death.transactionId, playerId));
    }

    /**
     * 1人の安全なランダム再配置完了を記録します。
     *
     * <p>最後の1人が完了した同じ同期区間で、死亡トランザクションを終了し共有体力を
     * 20.0へ戻します。これにより一部だけ復活した中間状態を正本として公開しません。</p>
     */
    public synchronized RelocationResult completeRelocation(RelocationCompletion completion) {
        Objects.requireNonNull(completion, "completion");
        if (appliedOperationIds.contains(completion.operationId())) {
            return relocationResult(RelocationResult.Status.DUPLICATE);
        }
        if (death == null) {
            return relocationResult(RelocationResult.Status.NO_DEATH_IN_PROGRESS);
        }
        if (completion.expectedRevision() != revision) {
            return relocationResult(RelocationResult.Status.REVISION_MISMATCH);
        }
        if (!death.transactionId.equals(completion.transactionId())) {
            return relocationResult(RelocationResult.Status.TRANSACTION_MISMATCH);
        }
        if (!death.membersAwaitingRelocation.contains(completion.playerId())) {
            return relocationResult(RelocationResult.Status.PLAYER_NOT_PENDING);
        }

        death.membersAwaitingRelocation.remove(completion.playerId());
        death.offlineMembersAwaitingDeath.remove(completion.playerId());
        remember(completion.operationId());
        revision++;
        if (death.membersAwaitingRelocation.isEmpty()) {
            death = null;
            health = MAX_HEALTH;
            return relocationResult(RelocationResult.Status.GROUP_RESTORED);
        }
        return relocationResult(RelocationResult.Status.RECORDED);
    }

    /** 現在の正本を変更不能な値として取得します。 */
    public synchronized HealthSnapshot snapshot() {
        return new HealthSnapshot(
                health,
                revision,
                death == null ? Optional.empty() : Optional.of(death.snapshot())
        );
    }

    /** サーバー再起動用のチェックポイントを作成します。 */
    public synchronized HealthCheckpoint checkpoint() {
        HealthSnapshot snapshot = snapshot();
        return new HealthCheckpoint(
                snapshot.health(),
                snapshot.revision(),
                snapshot.death()
        );
    }

    private HealthUpdateResult healthResult(HealthUpdateResult.Status status) {
        return new HealthUpdateResult(status, snapshot());
    }

    private DeathConfirmationResult deathResult(
            DeathConfirmationResult.Status status,
            Optional<GroupDeathDirective> directive
    ) {
        return new DeathConfirmationResult(status, snapshot(), directive);
    }

    private RelocationResult relocationResult(RelocationResult.Status status) {
        return new RelocationResult(status, snapshot());
    }

    private void remember(UUID operationId) {
        if (appliedOperationIds.size() >= DEDUPE_HISTORY_LIMIT) {
            appliedOperationIds.remove(appliedOperationIds.iterator().next());
        }
        appliedOperationIds.add(operationId);
    }

    private static Set<UUID> immutableNonEmpty(Set<UUID> values, String name) {
        Set<UUID> result = Set.copyOf(Objects.requireNonNull(values, name));
        if (result.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        if (result.size() < 2 || result.size() > 3) {
            throw new IllegalArgumentException(name + " must contain 2 or 3 players");
        }
        return result;
    }

    /** 外部へ変更可能なコレクションを公開しない、内部専用の死亡状態です。 */
    private static final class MutableDeath {
        private final UUID transactionId;
        private final UUID sourcePlayerId;
        private final Set<UUID> groupMembers;
        private final Set<UUID> membersAwaitingRelocation;
        private final Set<UUID> offlineMembersAwaitingDeath;

        private MutableDeath(
                UUID transactionId,
                UUID sourcePlayerId,
                Set<UUID> groupMembers,
                Set<UUID> membersAwaitingRelocation,
                Set<UUID> offlineMembersAwaitingDeath
        ) {
            this.transactionId = Objects.requireNonNull(transactionId, "transactionId");
            this.sourcePlayerId = Objects.requireNonNull(sourcePlayerId, "sourcePlayerId");
            this.groupMembers = Set.copyOf(groupMembers);
            this.membersAwaitingRelocation = new LinkedHashSet<>(membersAwaitingRelocation);
            this.offlineMembersAwaitingDeath = new LinkedHashSet<>(offlineMembersAwaitingDeath);
            // 公開型でも同じ不変条件を検証する。
            snapshot();
        }

        private static MutableDeath restore(DeathSnapshot snapshot) {
            return new MutableDeath(
                    snapshot.transactionId(),
                    snapshot.sourcePlayerId(),
                    snapshot.groupMembers(),
                    snapshot.membersAwaitingRelocation(),
                    snapshot.offlineMembersAwaitingDeath()
            );
        }

        private DeathSnapshot snapshot() {
            return new DeathSnapshot(
                    transactionId,
                    sourcePlayerId,
                    groupMembers,
                    membersAwaitingRelocation,
                    offlineMembersAwaitingDeath
            );
        }
    }
}
