package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.Optional;

/** グループ共有体力と死亡処理の読み取り専用スナップショットです。 */
public record HealthSnapshot(double health, long revision, Optional<DeathSnapshot> death) {
    public HealthSnapshot {
        if (!Double.isFinite(health)
                || health < SharedGroupHealth.MIN_HEALTH
                || health > SharedGroupHealth.MAX_HEALTH) {
            throw new IllegalArgumentException("health is out of range");
        }
        if (revision < 0) {
            throw new IllegalArgumentException("revision must not be negative");
        }
        death = Objects.requireNonNull(death, "death");
        if (death.isPresent() && Double.compare(health, SharedGroupHealth.MIN_HEALTH) != 0) {
            throw new IllegalArgumentException("health must be zero during group death");
        }
    }
}
