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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalLobbyTest {

    @Test
    @DisplayName("開始時の参加人数は2人以上20人以下だけを受け付ける")
    void validatesParticipantCountWhenConfirmingStart() {
        SharedSurvivalLobby one = lobbyWithParticipants(1);
        assertThrows(IllegalArgumentException.class, () -> one.confirmStart(new Random(1L)));
        assertEquals(LobbyState.WAITING, one.state());

        SharedSurvivalLobby two = lobbyWithParticipants(2);
        assertEquals(2, two.confirmStart(new Random(1L)).participantCount());
        assertEquals(LobbyState.LOCKED, two.state());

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
        for (int participantCount = 2; participantCount <= 20; participantCount++) {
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

    @Test
    @DisplayName("開始計画を作成しただけではロビーをロックしない")
    void prepareStartKeepsLobbyWaiting() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);

        SharedSurvivalStartPlan plan = lobby.prepareStart(new Random(10L));

        assertEquals(LobbyState.WAITING, lobby.state());
        assertEquals(lobby.participants(), plan.participants());
        assertEquals(10, plan.groups().participantCount());
        assertThrows(IllegalStateException.class, lobby::confirmedGroupRegistry);
        assertThrows(UnsupportedOperationException.class,
                () -> plan.participants().add(participant(99, "追加")));
    }

    @Test
    @DisplayName("prepare後に参加または退出が成功した計画は失効しWAITINGを維持する")
    void rejectsPlanAfterParticipantMutation() {
        SharedSurvivalLobby joinedLobby = lobbyWithParticipants(10);
        SharedSurvivalStartPlan beforeJoin = joinedLobby.prepareStart(new Random(11L));
        joinedLobby.join(participant(11, "参加者11"));

        assertThrows(IllegalStateException.class, () -> joinedLobby.commitStart(beforeJoin));
        assertEquals(LobbyState.WAITING, joinedLobby.state());

        SharedSurvivalLobby leftLobby = lobbyWithParticipants(10);
        Participant removed = leftLobby.participants().getLast();
        SharedSurvivalStartPlan beforeLeave = leftLobby.prepareStart(new Random(12L));
        assertTrue(leftLobby.leave(removed.id()));
        // 同じ参加者を同じ登録位置へ戻して一覧が同値になっても、revisionにより古い計画を拒否します。
        leftLobby.join(removed);

        assertEquals(beforeLeave.participants(), leftLobby.participants());
        assertThrows(IllegalStateException.class, () -> leftLobby.commitStart(beforeLeave));
        assertEquals(LobbyState.WAITING, leftLobby.state());
    }

    @Test
    @DisplayName("別ロビーが作成した開始計画は使用できない")
    void rejectsPlanFromAnotherLobby() {
        SharedSurvivalLobby source = lobbyWithParticipants(10);
        SharedSurvivalLobby target = lobbyWithParticipants(10);
        SharedSurvivalStartPlan foreignPlan = source.prepareStart(new Random(13L));

        assertThrows(IllegalArgumentException.class, () -> target.commitStart(foreignPlan));
        assertEquals(LobbyState.WAITING, target.state());
    }

    @Test
    @DisplayName("新しいprepareが成功すると以前の開始計画は失効する")
    void rejectsSupersededPlan() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        SharedSurvivalStartPlan oldPlan = lobby.prepareStart(new Random(14L));
        SharedSurvivalStartPlan latestPlan = lobby.prepareStart(new Random(15L));

        assertThrows(IllegalStateException.class, () -> lobby.commitStart(oldPlan));
        assertEquals(LobbyState.WAITING, lobby.state());
        assertSame(latestPlan.groups(), lobby.commitStart(latestPlan));
    }

    @Test
    @DisplayName("commitした計画のGroupRegistryを再構築せず正本にする")
    void commitsExactRegistryFromPlan() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        SharedSurvivalStartPlan plan = lobby.prepareStart(new Random(16L));

        GroupRegistry committed = lobby.commitStart(plan);

        assertSame(plan.groups(), committed);
        assertSame(plan.groups(), lobby.confirmedGroupRegistry());
        assertEquals(LobbyState.LOCKED, lobby.state());
    }

    @Test
    @DisplayName("同じ開始計画の二重commitを拒否する")
    void rejectsDoubleCommit() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        SharedSurvivalStartPlan plan = lobby.prepareStart(new Random(17L));
        lobby.commitStart(plan);

        assertThrows(IllegalStateException.class, () -> lobby.commitStart(plan));
        assertEquals(LobbyState.LOCKED, lobby.state());
        assertSame(plan.groups(), lobby.confirmedGroupRegistry());
    }

    @Test
    @DisplayName("保存前失敗では確定した最新計画だけを取り消してWAITINGへ戻せる")
    void cancelsOnlyCurrentCommittedPlan() {
        SharedSurvivalLobby lobby = lobbyWithParticipants(10);
        SharedSurvivalStartPlan plan = lobby.prepareStart(new Random(18L));
        lobby.commitStart(plan);

        lobby.cancelCommittedStart(plan);

        assertEquals(LobbyState.WAITING, lobby.state());
        assertThrows(IllegalStateException.class, lobby::confirmedGroupRegistry);
        assertThrows(IllegalStateException.class, () -> lobby.commitStart(plan));

        SharedSurvivalStartPlan retried = lobby.prepareStart(new Random(19L));
        assertSame(retried.groups(), lobby.commitStart(retried));
    }

    @Test
    @DisplayName("別ロビーの計画では確定済みロビーを取り消せない")
    void rejectsCancelFromAnotherLobby() {
        SharedSurvivalLobby locked = lobbyWithParticipants(10);
        SharedSurvivalStartPlan committed = locked.prepareStart(new Random(20L));
        locked.commitStart(committed);
        SharedSurvivalStartPlan foreign =
                lobbyWithParticipants(10).prepareStart(new Random(21L));

        assertThrows(
                IllegalStateException.class,
                () -> locked.cancelCommittedStart(foreign)
        );
        assertEquals(LobbyState.LOCKED, locked.state());
        assertSame(committed.groups(), locked.confirmedGroupRegistry());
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
