package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group;

import io.github.tontonsuifu.minecraftsuifuevent.core.admin.AdminView;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupAdminViewProviderTest {

    @Test
    @DisplayName("管理者用表示に全グループのID・人数・全メンバー名を含める")
    void rendersEveryGroupAndMemberForAdmin() {
        List<Participant> participants = participants(10);
        GroupRegistry registry = new GroupRegistry(
                new GroupAllocator().allocate(participants, new Random(30L)));

        AdminView view = new GroupAdminViewProvider(registry).inspect();
        String rendered = String.join("\n", view.lines());

        assertEquals(registry.groups().size(), view.lines().size());
        for (PlayerGroup group : registry.groups()) {
            assertTrue(rendered.contains(group.id().value().toString()));
            assertTrue(rendered.contains("(" + group.members().size() + "人)"));
        }
        for (Participant participant : participants) {
            assertTrue(rendered.contains(participant.displayName()));
        }
        assertThrows(UnsupportedOperationException.class, () -> view.lines().clear());
    }

    private static List<Participant> participants(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new Participant(
                        ParticipantId.of(new UUID(2L, index + 1L)),
                        "参加者" + (index + 1)))
                .toList();
    }
}
