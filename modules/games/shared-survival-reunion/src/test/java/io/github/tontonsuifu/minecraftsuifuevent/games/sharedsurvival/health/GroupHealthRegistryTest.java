package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GroupHealthRegistryTest {
    @Test
    void グループごとに独立した体力正本を保持する() {
        GroupHealthRegistry registry = new GroupHealthRegistry();
        GroupId first = new GroupId(UUID.randomUUID());
        GroupId second = new GroupId(UUID.randomUUID());

        registry.healthOf(first).apply(new HealthChangeOperation(
                UUID.randomUUID(), 0, UUID.randomUUID(),
                HealthChangeOperation.Type.DAMAGE, 3.0
        ));
        registry.healthOf(second);

        assertEquals(2, registry.size());
        assertEquals(17.0, registry.healthOf(first).snapshot().health());
        assertEquals(20.0, registry.healthOf(second).snapshot().health());
    }

    @Test
    void 全グループのチェックポイントを保存して復元する() {
        GroupHealthRegistry registry = new GroupHealthRegistry();
        GroupId first = new GroupId(UUID.randomUUID());
        GroupId second = new GroupId(UUID.randomUUID());
        registry.healthOf(first).apply(new HealthChangeOperation(
                UUID.randomUUID(), 0, UUID.randomUUID(),
                HealthChangeOperation.Type.DAMAGE, 3.0
        ));
        registry.healthOf(second);

        Map<GroupId, HealthCheckpoint> saved = registry.checkpoints();
        GroupHealthRegistry restored = GroupHealthRegistry.restore(saved);

        assertEquals(2, restored.size());
        assertEquals(17.0, restored.healthOf(first).snapshot().health());
        assertEquals(20.0, restored.healthOf(second).snapshot().health());
        assertThrows(UnsupportedOperationException.class, () ->
                saved.put(new GroupId(UUID.randomUUID()),
                        new HealthCheckpoint(20.0, 0, Optional.empty())));
    }

    @Test
    void 重複グループと破損entryを拒否する() {
        GroupId duplicate = new GroupId(UUID.randomUUID());
        HealthCheckpoint checkpoint = new HealthCheckpoint(20.0, 0, Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                GroupHealthRegistry.restoreEntries(List.of(
                        Map.entry(duplicate, checkpoint),
                        Map.entry(duplicate, checkpoint)
                )));
        assertThrows(NullPointerException.class, () ->
                GroupHealthRegistry.restoreEntries(List.of(
                        new java.util.AbstractMap.SimpleEntry<>(duplicate, null)
                )));
    }
}
