package io.github.tontonsuifu.minecraftsuifuevent.fabric.game;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.SpawnSearchConfig;

/**
 * GAME-001のイベント範囲と安全地点探索条件を一元管理する型付き設定です。
 *
 * @param centerX ワールドボーダー中心X
 * @param centerZ ワールドボーダー中心Z
 * @param widthX X方向の範囲
 * @param widthZ Z方向の範囲
 */
public record SharedSurvivalEventConfig(
        int centerX,
        int centerZ,
        int widthX,
        int widthZ
) {
    /** 現行要件の中心0,0・1000x1000設定です。 */
    public static SharedSurvivalEventConfig defaults() {
        return new SharedSurvivalEventConfig(0, 0, 1_000, 1_000);
    }

    public SharedSurvivalEventConfig {
        if (widthX <= 0 || widthZ <= 0) {
            throw new IllegalArgumentException("イベント範囲は正の値で指定してください。");
        }
        if (widthX != widthZ) {
            throw new IllegalArgumentException(
                    "MinecraftのWorldBorderは正方形のため、XとZの幅を一致させてください。"
            );
        }
    }

    /** 同じ中心と範囲を参照する安全地点探索設定を生成します。 */
    public SpawnSearchConfig spawnSearchConfig() {
        SpawnSearchConfig defaults = SpawnSearchConfig.defaults();
        return new SpawnSearchConfig(
                centerX,
                centerZ,
                widthX,
                widthZ,
                defaults.horizontalAttempts(),
                defaults.verticalSearchRadius(),
                defaults.minimumReservationDistance()
        );
    }

    public double borderSize() {
        return widthX;
    }
}
