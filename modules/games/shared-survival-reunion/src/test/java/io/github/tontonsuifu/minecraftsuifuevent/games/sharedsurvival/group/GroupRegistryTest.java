package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupRegistryTest {

    @Test
    @DisplayName("UUIDから所属を復元でき、返却一覧から内部状態を変更できない")
    void findsMembershipByUuidAndReturnsImmutableSnapshot() {
        List<Participant> participants = participants(10);
        List<PlayerGroup> mutableSource =
                new ArrayList<>(new GroupAllocator().allocate(participants, new Random(10L)));
        GroupRegistry registry = new GroupRegistry(mutableSource);
        mutableSource.clear();

        ParticipantId reconnectingId = participants.get(4).id();
        PlayerGroup found = registry.findGroupByParticipant(reconnectingId).orElseThrow();

        assertTrue(found.contains(reconnectingId));
        assertEquals(found.id(), registry.findGroupId(reconnectingId).orElseThrow());
        assertEquals(found, registry.findGroup(found.id()).orElseThrow());
        assertEquals(10, registry.participantCount());
        assertFalse(registry.groups().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> registry.groups().clear());
        assertThrows(UnsupportedOperationException.class, () -> found.members().clear());
    }

    @Test
    @DisplayName("一般参加者用表示は人数だけを持ちメンバー情報を公開しない")
    void participantViewContainsOnlyGroupSize() {
        List<Participant> participants = participants(10);
        GroupRegistry registry = new GroupRegistry(
                new GroupAllocator().allocate(participants, new Random(20L)));

        ParticipantGroupView view = registry.participantView(participants.getFirst().id()).orElseThrow();

        assertTrue(view.memberCount() == 2 || view.memberCount() == 3);
        assertEquals(List.of("memberCount"),
                java.util.Arrays.stream(ParticipantGroupView.class.getRecordComponents())
                        .map(component -> component.getName())
                        .toList());
    }

    @Test
    @DisplayName("同一参加者の複数グループ所属を拒否する")
    void rejectsParticipantAssignedToMultipleGroups() {
        List<Participant> participants = participants(4);
        PlayerGroup first = new PlayerGroup(
                new GroupId(new UUID(1L, 1L)),
                List.of(participants.get(0), participants.get(1)));
        PlayerGroup second = new PlayerGroup(
                new GroupId(new UUID(2L, 2L)),
                List.of(participants.get(0), participants.get(2), participants.get(3)));

        assertThrows(IllegalArgumentException.class,
                () -> new GroupRegistry(List.of(first, second)));
    }

    private static List<Participant> participants(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new Participant(
                        ParticipantId.of(new UUID(1L, index + 1L)),
                        "参加者" + (index + 1)))
                .toList();
    }
}
