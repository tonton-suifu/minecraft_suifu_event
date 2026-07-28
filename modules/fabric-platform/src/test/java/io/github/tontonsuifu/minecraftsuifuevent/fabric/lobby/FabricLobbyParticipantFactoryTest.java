package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FabricLobbyParticipantFactoryTest {

    @Test
    void オンラインプレイヤーのUUIDと表示名をロビー参加者へ変換する() {
        UUID playerId = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

        var participant = FabricLobbyParticipantFactory.fromOnlinePlayer(
                playerId,
                "TonTon_1234"
        );

        assertEquals(playerId, participant.id().value());
        assertEquals("TonTon_1234", participant.displayName());
    }
}
