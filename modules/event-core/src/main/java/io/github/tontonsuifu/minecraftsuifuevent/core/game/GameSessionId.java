package io.github.tontonsuifu.minecraftsuifuevent.core.game;

import java.util.Objects;
import java.util.UUID;

/**
 * 試合を一意に識別するUUIDベースの値オブジェクト。
 *
 * @param value UUID
 */
public record GameSessionId(UUID value) {

    public GameSessionId {
        Objects.requireNonNull(value, "value");
    }

    /**
     * 新しい試合IDを生成する。
     *
     * @return 新しい試合ID
     */
    public static GameSessionId create() {
        return new GameSessionId(UUID.randomUUID());
    }
}
