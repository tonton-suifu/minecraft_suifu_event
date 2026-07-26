package io.github.tontonsuifu.minecraftsuifuevent.core.participant;

import java.util.Objects;
import java.util.UUID;

/**
 * 名前変更や再接続の影響を受けない参加者識別子。
 *
 * @param value プレイヤーUUID
 */
public record ParticipantId(UUID value) {

    public ParticipantId {
        Objects.requireNonNull(value, "value");
    }

    /**
     * UUIDから参加者IDを生成する。
     *
     * @param value プレイヤーUUID
     * @return 参加者ID
     */
    public static ParticipantId of(UUID value) {
        return new ParticipantId(value);
    }
}
