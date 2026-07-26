package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;

/** 確定ダメージまたは回復の適用結果です。 */
public record HealthUpdateResult(Status status, HealthSnapshot snapshot) {
    public HealthUpdateResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(snapshot, "snapshot");
    }

    public enum Status {
        APPLIED,
        DUPLICATE,
        REVISION_MISMATCH,
        DEATH_IN_PROGRESS
    }
}
