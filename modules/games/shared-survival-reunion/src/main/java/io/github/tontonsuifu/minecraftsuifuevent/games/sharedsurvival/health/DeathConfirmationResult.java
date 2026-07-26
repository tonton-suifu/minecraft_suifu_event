package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.Optional;

/** 死亡確定の直列化結果です。 */
public record DeathConfirmationResult(
        Status status,
        HealthSnapshot snapshot,
        Optional<GroupDeathDirective> directive
) {
    public DeathConfirmationResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(snapshot, "snapshot");
        directive = Objects.requireNonNull(directive, "directive");
        if ((status == Status.STARTED) != directive.isPresent()) {
            throw new IllegalArgumentException("only STARTED may contain a directive");
        }
    }

    public enum Status {
        STARTED,
        DUPLICATE,
        REVISION_MISMATCH,
        DEATH_ALREADY_IN_PROGRESS
    }
}
