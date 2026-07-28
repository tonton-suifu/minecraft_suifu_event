package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.UUID;

/**
 * トーテム等のバニラ処理を終えた後に通知される、確定済みの死亡です。
 */
public record DeathConfirmation(
        UUID operationId,
        long expectedRevision,
        UUID deceasedPlayerId
) {
    public DeathConfirmation {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(deceasedPlayerId, "deceasedPlayerId");
        if (expectedRevision < 0) {
            throw new IllegalArgumentException("expectedRevision must not be negative");
        }
    }
}
