package io.github.tontonsuifu.minecraftsuifuevent.core.participant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ParticipantRegistryTest {

    @Test
    @DisplayName("同じUUIDは表示名が異なっても重複登録できない")
    void rejectsDuplicateUuid() {
        UUID uuid = UUID.randomUUID();
        ParticipantRegistry registry = new ParticipantRegistry();
        registry.register(new Participant(ParticipantId.of(uuid), "登録時の名前"));

        assertThrows(
                IllegalStateException.class,
                () -> registry.register(new Participant(ParticipantId.of(uuid), "変更後の名前"))
        );
        assertEquals(1, registry.size());
        assertEquals("登録時の名前", registry.find(ParticipantId.of(uuid)).orElseThrow().displayName());
    }

    @Test
    @DisplayName("参加者一覧は登録順を保つ変更不能スナップショットである")
    void returnsImmutableStableSnapshot() {
        ParticipantRegistry registry = new ParticipantRegistry();
        Participant first = new Participant(ParticipantId.of(UUID.randomUUID()), "first");
        Participant second = new Participant(ParticipantId.of(UUID.randomUUID()), "second");
        registry.register(first);

        List<Participant> snapshot = registry.participants();
        registry.register(second);

        assertEquals(List.of(first), snapshot);
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add(second));
        assertEquals(List.of(first, second), registry.participants());
    }

    @Test
    @DisplayName("解除はUUIDを使い登録された参加者を返す")
    void unregistersByUuid() {
        Participant participant = new Participant(ParticipantId.of(UUID.randomUUID()), "player");
        ParticipantRegistry registry = new ParticipantRegistry();
        registry.register(participant);

        assertEquals(participant, registry.unregister(participant.id()).orElseThrow());
        assertEquals(0, registry.size());
    }
}
