package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.UUID;

/** 1人分の死亡・安全地点への再配置が完了したことを表す操作です。 */
public record RelocationCompletion(
        UUID operationId,
        long expectedRevision,
        UUID transactionId,
        UUID playerId
) {
    public RelocationCompletion {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(playerId, "playerId");
        if (expectedRevision < 0) {
            throw new IllegalArgumentException("expectedRevision must not be negative");
        }
    }
}
