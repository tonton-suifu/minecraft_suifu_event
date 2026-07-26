package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import net.minecraft.world.border.WorldBorder;

import java.util.Optional;

/**
 * 設定矩形とワールドボーダーが重なる整数ブロック座標範囲です。
 */
record HorizontalSearchBounds(int minimumX, int maximumX, int minimumZ, int maximumZ) {

    HorizontalSearchBounds {
        if (minimumX > maximumX || minimumZ > maximumZ) {
            throw new IllegalArgumentException("search bounds must not be empty");
        }
    }

    static Optional<HorizontalSearchBounds> intersect(
            SpawnSearchConfig config,
            WorldBorder border
    ) {
        /*
         * テレポート位置はブロック中央（x+0.5, z+0.5）です。
         * 境界ぎりぎりの丸め誤差を避け、中央がボーダー内となる整数だけを残します。
         */
        int borderMinX = ceilToInt(border.getBoundWest() - 0.5D);
        int borderMaxX = floorToInt(Math.nextDown(border.getBoundEast()) - 0.5D);
        int borderMinZ = ceilToInt(border.getBoundNorth() - 0.5D);
        int borderMaxZ = floorToInt(Math.nextDown(border.getBoundSouth()) - 0.5D);

        int minimumX = Math.max(config.minimumX(), borderMinX);
        int maximumX = Math.min(config.maximumX(), borderMaxX);
        int minimumZ = Math.max(config.minimumZ(), borderMinZ);
        int maximumZ = Math.min(config.maximumZ(), borderMaxZ);
        if (minimumX > maximumX || minimumZ > maximumZ) {
            return Optional.empty();
        }
        return Optional.of(new HorizontalSearchBounds(
                minimumX,
                maximumX,
                minimumZ,
                maximumZ
        ));
    }

    int widthX() {
        return Math.addExact(Math.subtractExact(maximumX, minimumX), 1);
    }

    int widthZ() {
        return Math.addExact(Math.subtractExact(maximumZ, minimumZ), 1);
    }

    private static int ceilToInt(double value) {
        if (!Double.isFinite(value) || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("world border is outside integer coordinates");
        }
        return (int) Math.ceil(value);
    }

    private static int floorToInt(double value) {
        if (!Double.isFinite(value) || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("world border is outside integer coordinates");
        }
        return (int) Math.floor(value);
    }
}
