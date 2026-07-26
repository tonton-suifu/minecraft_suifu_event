package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.UUID;

/**
 * 再接続したプレイヤーへ保留中の死亡と再配置を適用する指示です。
 */
public record PendingDeathDirective(UUID transactionId, UUID playerId) {
    public PendingDeathDirective {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(playerId, "playerId");
    }
}
