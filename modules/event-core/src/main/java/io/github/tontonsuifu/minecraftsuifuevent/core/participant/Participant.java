package io.github.tontonsuifu.minecraftsuifuevent.core.participant;

import java.util.Objects;

/**
 * 試合へ登録された参加者の不変スナップショット。
 *
 * @param id 参加者ID
 * @param displayName 登録時の表示名
 */
public record Participant(ParticipantId id, String displayName) {

    public Participant {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        if (displayName.isBlank()) {
            throw new IllegalArgumentException("displayNameは空にできません");
        }
    }
}
