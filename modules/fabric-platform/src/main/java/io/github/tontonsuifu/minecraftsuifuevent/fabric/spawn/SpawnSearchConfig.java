package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

/**
 * ランダム再配置先を探索する範囲と上限です。
 *
 * <p>幅はブロック数で指定します。偶数幅の場合は、中心を0、幅を1000とすると
 * {@code -500..499} が探索対象になります。探索回数と上下探索幅には必ず有限の
 * 上限を設け、見つからない場合に危険な座標へフォールバックしないようにします。</p>
 */
public record SpawnSearchConfig(
        int centerX,
        int centerZ,
        int widthX,
        int widthZ,
        int horizontalAttempts,
        int verticalSearchRadius,
        double minimumReservationDistance
) {
    public static final int DEFAULT_WIDTH = 1_000;
    public static final int DEFAULT_HORIZONTAL_ATTEMPTS = 128;
    public static final int DEFAULT_VERTICAL_SEARCH_RADIUS = 16;
    public static final double DEFAULT_MINIMUM_RESERVATION_DISTANCE = 16.0D;

    public SpawnSearchConfig {
        if (widthX <= 0 || widthZ <= 0) {
            throw new IllegalArgumentException("width must be positive");
        }
        if (horizontalAttempts <= 0) {
            throw new IllegalArgumentException("horizontalAttempts must be positive");
        }
        if (verticalSearchRadius < 0) {
            throw new IllegalArgumentException("verticalSearchRadius must not be negative");
        }
        if (!Double.isFinite(minimumReservationDistance)
                || minimumReservationDistance < 0.0D) {
            throw new IllegalArgumentException(
                    "minimumReservationDistance must be finite and not negative"
            );
        }
        // 座標範囲の算出がintを越える設定は、実行時の丸め込みではなく設定時に拒否します。
        checkedMinimum(centerX, widthX);
        checkedMaximum(centerX, widthX);
        checkedMinimum(centerZ, widthZ);
        checkedMaximum(centerZ, widthZ);
    }

    /** GAME-001の既定値（中心0,0、1000x1000）を返します。 */
    public static SpawnSearchConfig defaults() {
        return new SpawnSearchConfig(
                0,
                0,
                DEFAULT_WIDTH,
                DEFAULT_WIDTH,
                DEFAULT_HORIZONTAL_ATTEMPTS,
                DEFAULT_VERTICAL_SEARCH_RADIUS,
                DEFAULT_MINIMUM_RESERVATION_DISTANCE
        );
    }

    int minimumX() {
        return checkedMinimum(centerX, widthX);
    }

    int maximumX() {
        return checkedMaximum(centerX, widthX);
    }

    int minimumZ() {
        return checkedMinimum(centerZ, widthZ);
    }

    int maximumZ() {
        return checkedMaximum(centerZ, widthZ);
    }

    private static int checkedMinimum(int center, int width) {
        return Math.toIntExact((long) center - width / 2L);
    }

    private static int checkedMaximum(int center, int width) {
        return Math.toIntExact((long) center - width / 2L + width - 1L);
    }
}
