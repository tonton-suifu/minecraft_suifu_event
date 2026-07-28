package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import java.time.Duration;
import java.util.Objects;

/**
 * 停止中の試合タイマーを永続化するための不変データ。
 *
 * <p>絶対時刻ではなく残り時間を保存するため、サーバー停止中の実時間は
 * 制限時間へ加算されない。期限通知済みかどうかも保存し、再起動をまたいだ
 * 二重通知を防ぐ。</p>
 *
 * @param duration ラウンドに設定された制限時間
 * @param remaining 停止時点の残り時間
 * @param expirationNotified 期限到達通知を実行済みか
 */
public record GameTimerCheckpoint(
        Duration duration,
        Duration remaining,
        boolean expirationNotified
) {
    public GameTimerCheckpoint {
        Objects.requireNonNull(duration, "duration");
        Objects.requireNonNull(remaining, "remaining");
        if (duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("durationは正の値である必要があります");
        }
        if (remaining.isNegative() || remaining.compareTo(duration) > 0) {
            throw new IllegalArgumentException("remainingは0以上かつduration以下である必要があります");
        }
        if (expirationNotified && !remaining.isZero()) {
            throw new IllegalArgumentException("期限通知済みの場合、remainingは0である必要があります");
        }
    }
}
