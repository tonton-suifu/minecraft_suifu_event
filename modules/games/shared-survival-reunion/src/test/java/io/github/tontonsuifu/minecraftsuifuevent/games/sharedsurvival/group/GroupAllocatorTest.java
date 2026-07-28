package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupAllocatorTest {
    private final GroupAllocator allocator = new GroupAllocator();

    @Test
    @DisplayName("2〜20人を各1000seedで2人組と3人組へ重複・欠落なく編成する")
    void allocatesEverySupportedCountForOneThousandSeeds() {
        for (int participantCount = 2; participantCount <= 20; participantCount++) {
            List<Participant> participants = participants(participantCount);
            Set<ParticipantId> expected = participantIds(participants);

            for (long seed = 0; seed < 1_000; seed++) {
                List<PlayerGroup> groups = allocator.allocate(participants, new Random(seed));
                List<Participant> allocated = groups.stream()
                        .flatMap(group -> group.members().stream())
                        .toList();

                assertTrue(groups.stream().allMatch(group ->
                                group.members().size() == 2 || group.members().size() == 3),
                        "不正なグループ人数: participants=" + participantCount + ", seed=" + seed);
                assertEquals(participantCount, allocated.size());
                assertEquals(expected, participantIds(allocated));
                assertEquals(participantCount, participantIds(allocated).size());
            }
        }
    }

    @Test
    @DisplayName("余り1は3+1ではなく2+2へ変換して3人組を最大化する")
    void avoidsSingletonByReplacingThreePlusOneWithTwoPlusTwo() {
        for (int participantCount : List.of(4, 7, 10, 13, 16, 19)) {
            List<PlayerGroup> groups =
                    allocator.allocate(participants(participantCount), new Random(1234L));
            long twoPersonGroups = groups.stream()
                    .filter(group -> group.members().size() == 2)
                    .count();
            long threePersonGroups = groups.stream()
                    .filter(group -> group.members().size() == 3)
                    .count();

            assertEquals(2, twoPersonGroups);
            assertEquals((participantCount - 4) / 3, threePersonGroups);
        }
    }

    @Test
    @DisplayName("同じ参加順とseedではグループIDを含め同じ編成を再現する")
    void reproducesAllocationWithSameSeed() {
        List<Participant> participants = participants(20);

        List<PlayerGroup> first = allocator.allocate(participants, new Random(987654321L));
        List<PlayerGroup> second = allocator.allocate(participants, new Random(987654321L));

        assertEquals(first, second);
    }

    @Test
    @DisplayName("乱数が同じ値を返し続けてもグループIDは重複しない")
    void keepsGroupIdsUniqueWithDegenerateRandomGenerator() {
        RandomGenerator constantRandom = () -> 0L;

        List<PlayerGroup> groups = allocator.allocate(participants(20), constantRandom);
        long uniqueIds = groups.stream().map(PlayerGroup::id).distinct().count();

        assertEquals(groups.size(), uniqueIds);
    }

    @Test
    @DisplayName("範囲外人数と重複UUIDを開始前に拒否する")
    void rejectsInvalidParticipants() {
        assertThrows(IllegalArgumentException.class,
                () -> allocator.allocate(participants(1), new Random(1L)));
        assertThrows(IllegalArgumentException.class,
                () -> allocator.allocate(participants(21), new Random(1L)));

        List<Participant> duplicated = new java.util.ArrayList<>(participants(2));
        duplicated.set(1, new Participant(duplicated.get(0).id(), "別名"));
        assertThrows(IllegalArgumentException.class,
                () -> allocator.allocate(duplicated, new Random(1L)));
    }

    private static List<Participant> participants(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new Participant(
                        ParticipantId.of(new UUID(0L, index + 1L)),
                        "参加者" + (index + 1)))
                .toList();
    }

    private static Set<ParticipantId> participantIds(List<Participant> participants) {
        return participants.stream()
                .map(Participant::id)
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));
    }
}
