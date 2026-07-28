package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion;

import java.util.Objects;
import java.util.UUID;

/**
 * 前ラウンドの遅延操作を次ラウンドへ適用しないためのラウンド識別子。
 *
 * @param value UUID
 */
public record RoundId(UUID value) {

    public RoundId {
        Objects.requireNonNull(value, "value");
    }

    /** 新しいラウンド識別子を生成する。 */
    public static RoundId create() {
        return new RoundId(UUID.randomUUID());
    }
}
