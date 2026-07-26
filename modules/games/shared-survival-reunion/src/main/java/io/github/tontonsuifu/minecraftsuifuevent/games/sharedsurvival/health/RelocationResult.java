package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;

/** 再配置完了操作の結果です。 */
public record RelocationResult(Status status, HealthSnapshot snapshot) {
    public RelocationResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(snapshot, "snapshot");
    }

    public enum Status {
        RECORDED,
        GROUP_RESTORED,
        DUPLICATE,
        REVISION_MISMATCH,
        NO_DEATH_IN_PROGRESS,
        TRANSACTION_MISMATCH,
        PLAYER_NOT_PENDING
    }
}
