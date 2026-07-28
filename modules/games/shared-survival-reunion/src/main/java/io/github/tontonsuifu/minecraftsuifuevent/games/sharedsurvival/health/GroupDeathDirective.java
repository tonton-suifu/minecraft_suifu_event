package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Fabric層が同一tick内で実行するグループ死亡の指示です。
 *
 * <p>{@code onlineMembersToKill} は死亡確定後の伝播対象であり、Fabric層は
 * トーテムによる取り消しを許可しません。実際のkill、リスポーン、テレポートは
 * Minecraft APIを扱うFabric層の責務です。</p>
 */
public record GroupDeathDirective(
        UUID transactionId,
        UUID sourcePlayerId,
        Set<UUID> onlineMembersToKill,
        Set<UUID> offlineMembersAwaitingDeath,
        Set<UUID> membersToRelocate
) {
    public GroupDeathDirective {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourcePlayerId, "sourcePlayerId");
        onlineMembersToKill = Set.copyOf(
                Objects.requireNonNull(onlineMembersToKill, "onlineMembersToKill")
        );
        offlineMembersAwaitingDeath = Set.copyOf(
                Objects.requireNonNull(offlineMembersAwaitingDeath, "offlineMembersAwaitingDeath")
        );
        membersToRelocate = Set.copyOf(
                Objects.requireNonNull(membersToRelocate, "membersToRelocate")
        );
        if (membersToRelocate.isEmpty()
                || !membersToRelocate.contains(sourcePlayerId)
                || !membersToRelocate.containsAll(onlineMembersToKill)
                || !membersToRelocate.containsAll(offlineMembersAwaitingDeath)) {
            throw new IllegalArgumentException("death targets must be relocation members");
        }
        if (onlineMembersToKill.contains(sourcePlayerId)
                || offlineMembersAwaitingDeath.contains(sourcePlayerId)) {
            throw new IllegalArgumentException("confirmed source must not be killed again");
        }
        if (!java.util.Collections.disjoint(
                onlineMembersToKill,
                offlineMembersAwaitingDeath
        )) {
            throw new IllegalArgumentException("online and offline targets overlap");
        }
    }
}
