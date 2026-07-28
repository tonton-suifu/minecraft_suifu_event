package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathConfirmation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.SlotValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalCheckpointTest {
    private static final UnaryOperator<MutableItem> COPIER = MutableItem::copy;

    private Participant first;
    private Participant second;
    private Participant third;
    private Participant fourth;
    private GroupId firstGroupId;
    private GroupId secondGroupId;
    private PlayerGroup firstGroup;
    private PlayerGroup secondGroup;
    private List<Participant> participants;
    private GroupRegistry groups;
    private GroupInventoryRegistry<MutableItem> inventories;
    private GroupHealthRegistry health;

    @BeforeEach
    void prepare() {
        first = participant("first");
        second = participant("second");
        third = participant("third");
        fourth = participant("fourth");
        firstGroupId = new GroupId(UUID.randomUUID());
        secondGroupId = new GroupId(UUID.randomUUID());
        firstGroup = new PlayerGroup(firstGroupId, List.of(first, second));
        secondGroup = new PlayerGroup(secondGroupId, List.of(third, fourth));
        participants = List.of(first, second, third, fourth);
        groups = new GroupRegistry(List.of(firstGroup, secondGroup));
        inventories = new GroupInventoryRegistry<>(COPIER);
        health = new GroupHealthRegistry();
        inventories.inventoryOf(firstGroupId);
        inventories.inventoryOf(secondGroupId);
        health.healthOf(firstGroupId);
        health.healthOf(secondGroupId);
    }

    @Test
    void 全正本をcaptureして独立したregistryへrestoreする() {
        inventories.inventoryOf(firstGroupId)
                .initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));
        SharedSurvivalCheckpoint<MutableItem> checkpoint = capture(List.of(
                new EscapeRankingEntry(firstGroupId, 1, 100)
        ));

        RestoredSharedSurvivalState<MutableItem> restored = checkpoint.restore();

        assertEquals(checkpoint.sessionId(), restored.sessionId());
        assertEquals(Duration.ofMinutes(80), restored.timer().remaining());
        assertEquals(participants, restored.participants());
        assertEquals(2, restored.groups().groups().size());
        assertEquals(64, itemAt(restored.inventories()
                .inventoryOf(firstGroupId).checkpoint(), 0).count);
        assertEquals(2, restored.health().size());
        assertEquals(checkpoint.escapeRanking(), restored.escapeRanking());
        assertNotSame(inventories, restored.inventories());
        assertNotSame(health, restored.health());
    }

    @Test
    void 可変アイテムをcheckpointの入出力境界で防御コピーする() {
        MutableItem starter = new MutableItem("minecraft:cooked_beef", 64);
        inventories.inventoryOf(firstGroupId).initializeStarterItem(starter);
        SharedSurvivalCheckpoint<MutableItem> checkpoint = capture(List.of());

        MutableItem exposed = itemAt(checkpoint.inventoryCheckpoints().get(firstGroupId), 0);
        exposed.count = 1;

        assertEquals(64, itemAt(checkpoint.inventoryCheckpoints().get(firstGroupId), 0).count);
        assertEquals(64, itemAt(checkpoint.restore().inventories()
                .inventoryOf(firstGroupId).checkpoint(), 0).count);
    }

    @Test
    void 未接続者の死亡待ちをHealthCheckpoint内で復元する() {
        UUID source = first.id().value();
        UUID offline = second.id().value();
        health.healthOf(firstGroupId).confirmDeath(
                new DeathConfirmation(UUID.randomUUID(), 0, source),
                Set.of(source, offline),
                Set.of(source)
        );

        SharedSurvivalCheckpoint<MutableItem> checkpoint = capture(List.of());
        RestoredSharedSurvivalState<MutableItem> restored = checkpoint.restore();

        assertTrue(restored.health().healthOf(firstGroupId)
                .pendingDeathFor(offline).isPresent());
        assertFalse(restored.health().healthOf(firstGroupId)
                .pendingDeathFor(source).isPresent());
    }

    @Test
    void 同一tickを同順位とし次順位を脱出済み組数の次にする() {
        List<EscapeRankingEntry> valid = List.of(
                new EscapeRankingEntry(firstGroupId, 1, 100),
                new EscapeRankingEntry(secondGroupId, 1, 100)
        );

        assertEquals(valid, capture(valid).escapeRanking());
        assertThrows(IllegalArgumentException.class, () -> capture(List.of(
                new EscapeRankingEntry(firstGroupId, 1, 100),
                new EscapeRankingEntry(secondGroupId, 2, 100)
        )));
    }

    @Test
    void participantは重複なく全員が一つのgroupへ所属する必要がある() {
        List<Participant> missing = List.of(first, second, third);
        assertThrows(IllegalArgumentException.class, () -> checkpoint(
                missing,
                List.of(firstGroup, secondGroup),
                inventories.checkpoints(),
                health.checkpoints(),
                List.of()
        ));

        List<Participant> duplicate = List.of(first, second, third, fourth, first);
        assertThrows(IllegalArgumentException.class, () -> checkpoint(
                duplicate,
                List.of(firstGroup, secondGroup),
                inventories.checkpoints(),
                health.checkpoints(),
                List.of()
        ));

        Participant renamed = new Participant(first.id(), "renamed");
        assertThrows(IllegalArgumentException.class, () -> checkpoint(
                List.of(renamed, second, third, fourth),
                List.of(firstGroup, secondGroup),
                inventories.checkpoints(),
                health.checkpoints(),
                List.of()
        ));
    }

    @Test
    void inventoryとhealthのキーはgroup集合と完全一致する必要がある() {
        Map<GroupId, InventoryCheckpoint<MutableItem>> missingInventory =
                new HashMap<>(inventories.checkpoints());
        missingInventory.remove(secondGroupId);
        assertThrows(IllegalArgumentException.class, () -> checkpoint(
                participants,
                groups.groups(),
                missingInventory,
                health.checkpoints(),
                List.of()
        ));

        Map<GroupId, HealthCheckpoint> extraHealth = new HashMap<>(health.checkpoints());
        extraHealth.put(new GroupId(UUID.randomUUID()),
                new HealthCheckpoint(20.0, 0, Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> checkpoint(
                participants,
                groups.groups(),
                inventories.checkpoints(),
                extraHealth,
                List.of()
        ));
    }

    @Test
    void 順位は既知groupのみ一度だけtick順で登録する() {
        GroupId unknown = new GroupId(UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> capture(List.of(
                new EscapeRankingEntry(unknown, 1, 1)
        )));
        assertThrows(IllegalArgumentException.class, () -> capture(List.of(
                new EscapeRankingEntry(firstGroupId, 1, 1),
                new EscapeRankingEntry(firstGroupId, 2, 2)
        )));
        assertThrows(IllegalArgumentException.class, () -> capture(List.of(
                new EscapeRankingEntry(firstGroupId, 1, 20),
                new EscapeRankingEntry(secondGroupId, 2, 10)
        )));
        assertThrows(IllegalArgumentException.class, () -> capture(List.of(
                new EscapeRankingEntry(firstGroupId, 2, 20)
        )));
    }

    @Test
    void 公開collectionは変更不能である() {
        SharedSurvivalCheckpoint<MutableItem> checkpoint = capture(List.of());

        assertThrows(UnsupportedOperationException.class, () ->
                checkpoint.participants().add(participant("extra")));
        assertThrows(UnsupportedOperationException.class, () ->
                checkpoint.groups().add(firstGroup));
        assertThrows(UnsupportedOperationException.class, () ->
                checkpoint.inventoryCheckpoints().clear());
        assertThrows(UnsupportedOperationException.class, () ->
                checkpoint.healthCheckpoints().clear());
        assertThrows(UnsupportedOperationException.class, () ->
                checkpoint.escapeRanking().add(
                        new EscapeRankingEntry(firstGroupId, 1, 1)
                ));
    }

    @Test
    void EscapeRankingEntryはrankとtickを検証する() {
        assertThrows(IllegalArgumentException.class, () ->
                new EscapeRankingEntry(firstGroupId, 0, 1));
        assertThrows(IllegalArgumentException.class, () ->
                new EscapeRankingEntry(firstGroupId, 1, -1));
    }

    @Test
    void 既存生成はACTIVEでfinishedCopyは内容を保ったFINISHEDになる() {
        SharedSurvivalCheckpoint<MutableItem> active = capture(List.of());

        SharedSurvivalCheckpoint<MutableItem> finished = active.finishedCopy();

        assertEquals(SharedSurvivalCheckpointPhase.ACTIVE, active.phase());
        assertEquals(SharedSurvivalCheckpointPhase.FINISHED, finished.phase());
        assertEquals(active.sessionId(), finished.sessionId());
        assertEquals(active.timer(), finished.timer());
        assertEquals(active.participants(), finished.participants());
        assertEquals(active.groups(), finished.groups());
    }

    private SharedSurvivalCheckpoint<MutableItem> capture(
            List<EscapeRankingEntry> ranking
    ) {
        return SharedSurvivalCheckpoint.capture(
                GameSessionId.create(),
                timer(),
                participants,
                groups,
                inventories,
                health,
                ranking,
                COPIER
        );
    }

    private SharedSurvivalCheckpoint<MutableItem> checkpoint(
            List<Participant> checkpointParticipants,
            List<PlayerGroup> checkpointGroups,
            Map<GroupId, InventoryCheckpoint<MutableItem>> inventoryCheckpoints,
            Map<GroupId, HealthCheckpoint> healthCheckpoints,
            List<EscapeRankingEntry> ranking
    ) {
        return new SharedSurvivalCheckpoint<>(
                GameSessionId.create(),
                timer(),
                checkpointParticipants,
                checkpointGroups,
                inventoryCheckpoints,
                healthCheckpoints,
                ranking,
                COPIER
        );
    }

    private static GameTimerCheckpoint timer() {
        return new GameTimerCheckpoint(
                Duration.ofMinutes(90),
                Duration.ofMinutes(80),
                false
        );
    }

    private static Participant participant(String name) {
        return new Participant(new ParticipantId(UUID.randomUUID()), name);
    }

    private static MutableItem itemAt(InventoryCheckpoint<MutableItem> checkpoint, int slot) {
        return checkpoint.slots().get(slot).value(COPIER).orElseThrow();
    }

    private static final class MutableItem {
        private final String id;
        private int count;

        private MutableItem(String id, int count) {
            this.id = id;
            this.count = count;
        }

        private MutableItem copy() {
            return new MutableItem(id, count);
        }
    }
}
