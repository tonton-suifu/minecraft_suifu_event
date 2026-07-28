package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 進行中のグループ死亡を再起動後も継続するための不変スナップショットです。
 */
public record DeathSnapshot(
        UUID transactionId,
        UUID sourcePlayerId,
        Set<UUID> groupMembers,
        Set<UUID> membersAwaitingRelocation,
        Set<UUID> offlineMembersAwaitingDeath
) {
    public DeathSnapshot {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(sourcePlayerId, "sourcePlayerId");
        groupMembers = Set.copyOf(Objects.requireNonNull(groupMembers, "groupMembers"));
        membersAwaitingRelocation = Set.copyOf(
                Objects.requireNonNull(membersAwaitingRelocation, "membersAwaitingRelocation")
        );
        offlineMembersAwaitingDeath = Set.copyOf(
                Objects.requireNonNull(offlineMembersAwaitingDeath, "offlineMembersAwaitingDeath")
        );
        if (groupMembers.size() < 2 || groupMembers.size() > 3) {
            throw new IllegalArgumentException("group must contain 2 or 3 members");
        }
        if (!groupMembers.contains(sourcePlayerId)) {
            throw new IllegalArgumentException("source player must be a group member");
        }
        if (membersAwaitingRelocation.isEmpty()) {
            throw new IllegalArgumentException("death transaction must have pending relocation");
        }
        if (!groupMembers.containsAll(membersAwaitingRelocation)) {
            throw new IllegalArgumentException("relocation players must be group members");
        }
        if (!membersAwaitingRelocation.containsAll(offlineMembersAwaitingDeath)) {
            throw new IllegalArgumentException("offline death members must await relocation");
        }
    }
}
