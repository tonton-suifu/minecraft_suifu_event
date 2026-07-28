package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import java.util.Objects;

/**
 * Minecraft APIへ依存せずに参加者の現在位置を表す値オブジェクト。
 *
 * @param dimension ディメンションを一意に識別する文字列
 * @param x X座標
 * @param y Y座標
 * @param z Z座標
 */
public record WorldPosition(String dimension, double x, double y, double z) {

    public WorldPosition {
        Objects.requireNonNull(dimension, "dimension");
        if (dimension.isBlank()) {
            throw new IllegalArgumentException("dimensionは空にできません");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("座標は有限値である必要があります");
        }
    }

    /**
     * 同一ディメンションで、3次元距離が指定値以下かを判定する。
     *
     * @param other 比較対象
     * @param inclusiveDistance 境界を含む最大距離
     * @return 条件を満たす場合はtrue
     */
    public boolean isWithin(WorldPosition other, double inclusiveDistance) {
        Objects.requireNonNull(other, "other");
        if (!Double.isFinite(inclusiveDistance) || inclusiveDistance < 0.0D) {
            throw new IllegalArgumentException("inclusiveDistanceは0以上の有限値である必要があります");
        }
        if (!dimension.equals(other.dimension)) {
            return false;
        }
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return Math.hypot(Math.hypot(dx, dy), dz) <= inclusiveDistance;
    }
}
