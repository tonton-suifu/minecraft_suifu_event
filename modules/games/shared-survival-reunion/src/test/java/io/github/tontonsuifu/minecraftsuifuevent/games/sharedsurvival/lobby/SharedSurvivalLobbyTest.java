package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalLobbyTest {

    @Test
    @DisplayName("開始時の参加人数は10人以上20人以下だけを受け付ける")
    void validatesParticipantCountWhenConfirmingStart() {
        SharedSurvivalLobby nine = lobbyWithParticipants(9);
        assertThrows(IllegalArgumentException.class, () -> nine.confirmStart(new Random(1L)));
        assertEquals(LobbyState.WAITING, nine.state());

        SharedSurvivalLobby ten = lobbyWithParticipants(10);
        assertEquals(10, ten.confirmStart(new Random(1L)).participantCount());
        assertEquals(LobbyState.LOCKED, ten.state());

        SharedSurvivalLobby twenty = lobbyWithParticipants(20);
        assertEquals(20, twenty.confirmStart(new Random(1L)).participantCount());
        assertEquals(LobbyState.LOCKED, twenty.state());

        SharedSurvivalLobby twentyOne = lobbyWithParticipants(21);
        assertThrows(IllegalArgumentException.class, () -> twentyOne.confirmStart(new Random(1L)));
        assertEquals(LobbyState.WAITING, twentyOne.state());
    }

    @Test
    @DisplayName("同じUUIDは表示名が違っても重複登録できない")
    void rejectsDuplicatedUuidAndRetainsOriginalDisplayName() {
        SharedSurvivalLobby lobby = new SharedSurvivalLobby();
        Participant first = participant(1, "最初の表示名");
        lobby.join(first);

        assertThrows(IllegalArgumentException.class,
                () -> lobby.join(new Participant(first.id(), "変更後の表示名")));
        assertEquals(List.of(first), lobby.participants());
        assertEquals("最初の表示名", lobby.participants().getFirst().displayName());
    }

    @Test
    @DisplayName("WAITING中は登録済み参加者だけを退出させられる")
    void allowsLeavingOnlyRegisteredParticipantWhileWaiting() {
        SharedSurvivalLobby lobby = new SharedSurvivalLobby();
        Participant first = participant(1, "参加者1");
        Participant second = participant(2, "参加者2");
        lobby.join(first);
        lobby.join(second);

        assertTrue(lobby.leave(first.id()));
        assertFalse(lobby.leave(first.id()));
        assertEquals(List.of(second), lobby.participants());
    }

    @Test
    @DisplayName("開始確定後は参加・退出・再確定を拒否する")
    void locksLobbyAfterConfirmingStart() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        ParticipantId existingId = lobby.participants().getFirst().id();
        lobby.confirmStart(new Random(2L));

        assertThrows(IllegalStateException.class, () -> lobby.join(participant(99, "追加")));
        assertThrows(IllegalStateException.class, () -> lobby.leave(existingId));
        assertThrows(IllegalStateException.class, () -> lobby.confirmStart(new Random(3L)));
        assertEquals(10, lobby.participantCount());
    }

    @Test
    @DisplayName("確定編成は2人または3人だけで全参加者を一度ずつ含む")
    void allocatesOnlyTwoOrThreePersonGroupsWithoutSingletons() {
        for (int participantCount = 10; participantCount <= 20; participantCount++) {
            SharedSurvivalLobby lobby = lobbyWithParticipants(participantCount);
            GroupRegistry registry = lobby.confirmStart(new Random(participantCount));
            List<Participant> allocated = registry.groups().stream()
                    .flatMap(group -> group.members().stream())
                    .toList();

            assertTrue(registry.groups().stream()
                    .map(PlayerGroup::members)
                    .allMatch(members -> members.size() == 2 || members.size() == 3));
            assertEquals(participantCount, allocated.size());
            assertEquals(participantCount,
                    allocated.stream().map(Participant::id).distinct().count());
        }
    }

    @Test
    @DisplayName("管理者は確定後に全グループと表示名を取得できる")
    void exposesAllConfirmedGroupsAndMemberNamesForAdmin() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        assertThrows(IllegalStateException.class, lobby::groupsForAdmin);

        GroupRegistry registry = lobby.confirmStart(new Random(4L));
        List<PlayerGroup> adminGroups = lobby.groupsForAdmin();

        assertEquals(registry.groups(), adminGroups);
        assertThrows(UnsupportedOperationException.class,
                () -> adminGroups.add(adminGroups.getFirst()));
        assertEquals(
                lobby.participants().stream().map(Participant::displayName).sorted().toList(),
                adminGroups.stream()
                        .flatMap(group -> group.members().stream())
                        .map(Participant::displayName)
                        .sorted()
                        .toList());
    }

    @Test
    @DisplayName("参加者一覧はロビー内部を変更できないスナップショットである")
    void returnsImmutableParticipantSnapshot() {
        SharedSurvivalLobby lobby = new SharedSurvivalLobby();
        lobby.join(participant(1, "参加者1"));
        List<Participant> snapshot = lobby.participants();

        lobby.join(participant(2, "参加者2"));

        assertEquals(1, snapshot.size());
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.add(participant(3, "参加者3")));
    }

    private static SharedSurvivalLobby lobbyWithParticipants(int count) {
        SharedSurvivalLobby lobby = new SharedSurvivalLobby();
        for (Participant participant : participants(count)) {
            lobby.join(participant);
        }
        return lobby;
    }

    private static List<Participant> participants(int count) {
        List<Participant> participants = new ArrayList<>(count);
        for (int index = 1; index <= count; index++) {
            participants.add(participant(index, "参加者" + index));
        }
        return participants;
    }

    private static Participant participant(int number, String displayName) {
        return new Participant(
                ParticipantId.of(new UUID(0L, number)),
                displayName);
    }
}
