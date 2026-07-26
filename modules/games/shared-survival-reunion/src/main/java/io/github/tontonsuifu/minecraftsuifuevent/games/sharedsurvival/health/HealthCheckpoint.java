package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.Optional;

/**
 * 共有体力を永続化するための値です。
 *
 * <p>操作IDの履歴は通信再送対策の一時情報であるため保存しません。</p>
 */
public record HealthCheckpoint(double health, long revision, Optional<DeathSnapshot> death) {
    public HealthCheckpoint {
        // HealthSnapshotと同じ不変条件を一箇所で検証する。
        HealthSnapshot validated = new HealthSnapshot(
                health,
                revision,
                Objects.requireNonNull(death, "death")
        );
        health = validated.health();
        death = validated.death();
    }
}
