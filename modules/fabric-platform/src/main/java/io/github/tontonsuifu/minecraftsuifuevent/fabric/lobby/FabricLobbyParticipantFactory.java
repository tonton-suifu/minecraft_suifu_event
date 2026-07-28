package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;

import java.util.Objects;
import java.util.UUID;

/**
 * Fabricコマンドで取得したオンラインプレイヤー情報をロビー参加者へ変換する。
 *
 * <p>Minecraftの実体をロビーコーディネーターへ渡さず、UUIDと表示名だけを
 * 不変の {@link Participant} として渡すための境界です。</p>
 */
final class FabricLobbyParticipantFactory {
    private FabricLobbyParticipantFactory() {
    }

    /**
     * UUIDと現在の表示名から参加者スナップショットを作成する。
     *
     * @param playerId オンラインプレイヤーのUUID
     * @param displayName コマンド実行時点の表示名
     * @return ロビーへ渡す参加者
     */
    static Participant fromOnlinePlayer(UUID playerId, String displayName) {
        return new Participant(
                ParticipantId.of(Objects.requireNonNull(playerId, "playerId")),
                Objects.requireNonNull(displayName, "displayName")
        );
    }
}
