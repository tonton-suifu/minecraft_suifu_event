package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathSnapshot;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Minecraft APIに依存しない、死亡キューの復旧計画です。
 *
 * <p>死亡正本と確定済みグループの完全一致を検証し、再起動時点の接続・死亡状態から
 * 各プレイヤーの再開段階を決定します。既に死亡処理を受けた可能性があるメンバーを
 * 再killしないことを優先し、正本上「未接続のため未死亡」と明示されたメンバーだけを
 * kill対象へ戻します。</p>
 */
record DeathQueueRecoveryPlan(
        GroupId groupId,
        UUID transactionId,
        Map<UUID, DeathTransactionLedger.Phase> playerPhases
) {
    DeathQueueRecoveryPlan {
        Objects.requireNonNull(groupId, "groupId");
        Objects.requireNonNull(transactionId, "transactionId");
        playerPhases = Map.copyOf(Objects.requireNonNull(playerPhases, "playerPhases"));
        if (playerPhases.isEmpty()) {
            throw new IllegalArgumentException("recovery plan must contain pending players");
        }
    }

    /**
     * 永続化された死亡正本から復旧計画を生成します。
     *
     * @param groupId 確定済みグループID
     * @param actualGroupMembers 現在のGroupRegistryに登録されたメンバー
     * @param death 永続化された死亡正本
     * @param presences 起動時に確認できるプレイヤー状態。未指定はOFFLINEとして扱う
     * @return 検証済み復旧計画
     */
    static DeathQueueRecoveryPlan create(
            GroupId groupId,
            Set<UUID> actualGroupMembers,
            DeathSnapshot death,
            Map<UUID, PlayerPresence> presences
    ) {
        Objects.requireNonNull(groupId, "groupId");
        Set<UUID> actualMembers =
                Set.copyOf(Objects.requireNonNull(actualGroupMembers, "actualGroupMembers"));
        Objects.requireNonNull(death, "death");
        Objects.requireNonNull(presences, "presences");
        if (!actualMembers.equals(death.groupMembers())) {
            throw new IllegalArgumentException(
                    "death snapshot members do not exactly match group " + groupId.value()
            );
        }

        Map<UUID, DeathTransactionLedger.Phase> phases = new LinkedHashMap<>();
        for (UUID playerId : death.membersAwaitingRelocation()) {
            PlayerPresence presence =
                    presences.getOrDefault(playerId, PlayerPresence.OFFLINE);
            DeathTransactionLedger.Phase phase;
            if (death.offlineMembersAwaitingDeath().contains(playerId)
                    && !playerId.equals(death.sourcePlayerId())) {
                phase = presence == PlayerPresence.DEAD
                        ? DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN
                        : DeathTransactionLedger.Phase.KILL_REQUIRED;
            } else {
                // sourceと既に伝播死亡済みの可能性があるメンバーは再killしない。
                phase = presence == PlayerPresence.DEAD
                        ? DeathTransactionLedger.Phase.WAITING_FOR_RESPAWN
                        : DeathTransactionLedger.Phase.RELOCATION_REQUIRED;
            }
            phases.put(playerId, phase);
        }
        return new DeathQueueRecoveryPlan(groupId, death.transactionId(), phases);
    }

    /** 起動時点で観測できるプレイヤー状態です。 */
    enum PlayerPresence {
        ONLINE_ALIVE,
        DEAD,
        OFFLINE
    }
}
