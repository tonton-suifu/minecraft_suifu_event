package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import java.time.Instant;

/**
 * 試合時間を取得するための注入可能な時計。
 */
@FunctionalInterface
public interface GameClock {

    /**
     * 現在時刻を返す。
     *
     * @return 現在時刻
     */
    Instant now();
}
