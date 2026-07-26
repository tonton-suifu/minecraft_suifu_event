package io.github.tontonsuifu.minecraftsuifuevent.core.time;

import java.time.Instant;

/**
 * システムのUTC時計を利用する本番向け時計。
 */
public final class SystemGameClock implements GameClock {

    @Override
    public Instant now() {
        return Instant.now();
    }
}
