package io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LobbyCommandCoordinatorTest {

    @Test
    void UUIDが同じ参加者の二重登録を拒否する() {
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
        });
        Participant participant = participant(1);

        assertTrue(coordinator.join(participant).success());
        assertFalse(coordinator.join(
                new Participant(participant.id(), "別表示名")).success());
        assertEquals(1, coordinator.participants().size());
    }

    @Test
    void 未参加者の退出を明示的に拒否する() {
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
        });

        LobbyCommandResult result = coordinator.leave(
                ParticipantId.of(UUID.randomUUID()));

        assertFalse(result.success());
        assertTrue(result.message().contains("参加していません"));
    }

    @Test
    void 一人では開始ポートを呼ばない() {
        int[] requests = {0};
        LobbyCommandCoordinator coordinator = coordinator(lobby -> requests[0]++);
        coordinator.join(participant(0));

        LobbyCommandResult result = coordinator.requestStart();

        assertFalse(result.success());
        assertTrue(result.message().contains("2～20人"));
        assertEquals(0, requests[0]);
        assertTrue(coordinator.statusMessage().contains("WAITING"));
    }

    @Test
    void 管理者追加は本人参加と同じ重複とロック規則を使う() {
        LobbyCommandCoordinator coordinator = coordinator(
                lobby -> lobby.confirmStart(new Random(1))
        );
        Participant first = participant(1);

        LobbyCommandResult added = coordinator.adminAdd(first);

        assertTrue(added.success());
        assertTrue(added.message().contains("管理者がplayer-1をロビーへ追加しました"));
        assertTrue(added.message().contains("参加者: 1人"));
        assertFalse(coordinator.adminAdd(first).success());
        coordinator.adminAdd(participant(2));
        coordinator.requestStart();
        assertFalse(coordinator.adminAdd(participant(3)).success());
    }

    @Test
    void 管理者一括追加は空全既登録混在を人数別に報告する() {
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
        });

        LobbyCommandResult empty = coordinator.adminAddAll(List.of());
        assertTrue(empty.success());
        assertTrue(empty.message().contains("追加0人 / 既登録0人 / 失敗0人"));

        coordinator.join(participant(1));
        LobbyCommandResult mixed = coordinator.adminAddAll(java.util.Arrays.asList(
                participant(1),
                participant(2),
                null
        ));
        assertTrue(mixed.success());
        assertTrue(mixed.message().contains("追加1人 / 既登録1人 / 失敗1人"));
        assertEquals(2, coordinator.participants().size());

        LobbyCommandResult allRegistered = coordinator.adminAddAll(List.of(
                participant(1),
                participant(2)
        ));
        assertTrue(allRegistered.success());
        assertTrue(allRegistered.message().contains("追加0人 / 既登録2人 / 失敗0人"));
    }

    @Test
    void 管理者一括追加はロック中に部分追加しない() {
        LobbyCommandCoordinator coordinator = coordinator(
                lobby -> lobby.confirmStart(new Random(1))
        );
        coordinator.join(participant(1));
        coordinator.join(participant(2));
        assertTrue(coordinator.requestStart().success());

        LobbyCommandResult result = coordinator.adminAddAll(List.of(participant(3)));

        assertFalse(result.success());
        assertEquals(2, coordinator.participants().size());
    }

    @Test
    void 開始受理後は一覧を固定し二重開始と参加退出を拒否する() {
        List<List<Participant>> requests = new ArrayList<>();
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
            requests.add(lobby.participants());
            lobby.confirmStart(new Random(1));
        });
        for (int index = 0; index < 10; index++) {
            coordinator.join(participant(index));
        }

        assertTrue(coordinator.requestStart().success());
        assertEquals(1, requests.size());
        assertEquals(10, requests.getFirst().size());
        assertTrue(coordinator.statusMessage().contains("LOCKED"));
        assertFalse(coordinator.requestStart().success());
        assertFalse(coordinator.join(participant(20)).success());
        assertFalse(coordinator.leave(participant(0).id()).success());
    }

    @Test
    void 開始ポート失敗時はWAITINGを維持し再試行できる() {
        int[] attempts = {0};
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
            attempts[0]++;
            if (attempts[0] == 1) {
                throw new IllegalStateException("準備に失敗");
            }
            lobby.confirmStart(new Random(1));
        });
        for (int index = 0; index < 10; index++) {
            coordinator.join(participant(index));
        }

        LobbyCommandResult first = coordinator.requestStart();
        LobbyCommandResult second = coordinator.requestStart();

        assertFalse(first.success());
        assertTrue(first.message().contains("準備に失敗"));
        assertTrue(second.success());
        assertEquals(2, attempts[0]);
    }

    @Test
    void 管理者向け一覧は変更不能なスナップショット() {
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
        });
        coordinator.join(participant(1));

        List<Participant> participants = coordinator.participants();
        coordinator.join(participant(2));

        assertEquals(1, participants.size());
        assertEquals(2, coordinator.participants().size());
    }

    @Test
    void 参加者を維持したまま開始処理を接続できる() {
        LobbyCommandCoordinator coordinator = coordinator(lobby -> {
            throw new IllegalStateException("未接続");
        });
        for (int index = 0; index < 10; index++) {
            coordinator.join(participant(index));
        }

        coordinator.installStartRequestHandler(
                lobby -> lobby.confirmStart(new Random(1)));

        assertTrue(coordinator.requestStart().success());
        assertEquals(10, coordinator.participants().size());
        assertTrue(coordinator.statusMessage().contains("LOCKED"));
    }

    private static LobbyCommandCoordinator coordinator(
            StartRequestHandler handler
    ) {
        return new LobbyCommandCoordinator(new SharedSurvivalLobby(), handler);
    }

    private static Participant participant(int index) {
        return new Participant(
                ParticipantId.of(new UUID(0, index + 1L)),
                "player-" + index
        );
    }
}
