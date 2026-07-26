package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import java.util.Objects;
import java.util.UUID;

/**
 * サーバーで確定したダメージまたは回復を共有体力へ反映する操作です。
 *
 * @param operationId 操作の一意なID
 * @param expectedRevision 操作者が参照した共有体力のrevision
 * @param actorId 原因となったプレイヤー
 * @param type 変化の種類
 * @param amount 正の有限値で表す変化量
 */
public record HealthChangeOperation(
        UUID operationId,
        long expectedRevision,
        UUID actorId,
        Type type,
        double amount
) {
    public HealthChangeOperation {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(type, "type");
        if (expectedRevision < 0) {
            throw new IllegalArgumentException("expectedRevision must not be negative");
        }
        if (!Double.isFinite(amount) || amount <= 0.0) {
            throw new IllegalArgumentException("amount must be positive and finite");
        }
    }

    public enum Type {
        DAMAGE,
        HEAL
    }
}
