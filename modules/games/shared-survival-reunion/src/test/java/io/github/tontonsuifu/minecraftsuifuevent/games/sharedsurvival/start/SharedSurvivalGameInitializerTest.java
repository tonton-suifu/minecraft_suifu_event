package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.SharedGroupHealth;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventorySnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.lobby.SharedSurvivalLobby;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalGameInitializerTest {

    @ParameterizedTest
    @ValueSource(ints = {2, 20})
    @DisplayName("2人と20人の確定済みロビーから全グループの開始正本を生成する")
    void initializesEveryCanonicalGroup(int participantCount) {
        SharedSurvivalLobby lobby = confirmedLobby(participantCount);
        GroupRegistry confirmedGroups = lobby.confirmedGroupRegistry();

        InitializedSharedSurvivalGame<TestItem> initialized =
                new SharedSurvivalGameInitializer().initialize(
                        lobby,
                        new TestItem("steak", 64),
                        TestItem::copy
                );

        assertSame(confirmedGroups, initialized.groups());
        assertEquals(lobby.participants(), initialized.participants());
        assertEquals(confirmedGroups.groups().size(), initialized.inventories().size());
        assertEquals(confirmedGroups.groups().size(), initialized.health().size());
        assertTrue(initialized.escapeRanking().isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> initialized.participants().add(participant(99)));
        assertThrows(UnsupportedOperationException.class,
                () -> initialized.escapeRanking().add(null));

        confirmedGroups.groups().forEach(group -> {
            InventorySnapshot<TestItem> inventory =
                    initialized.inventories().inventoryOf(group.id()).snapshot();
            assertEquals(InventorySnapshot.SLOT_COUNT, inventory.slots().size());
            assertEquals(new TestItem("steak", 64),
                    inventory.slot(0).value(TestItem::copy).orElseThrow());
            for (int slot = 1; slot < InventorySnapshot.SLOT_COUNT; slot++) {
                assertTrue(inventory.slot(slot).isEmpty(), "slot " + slot + " must be empty");
            }

            HealthSnapshot health = initialized.health().healthOf(group.id()).snapshot();
            assertEquals(SharedGroupHealth.MAX_HEALTH, health.health());
            assertEquals(0L, health.revision());
            assertFalse(health.death().isPresent());
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 21})
    @DisplayName("開始人数外のロビーは確定できず初期化結果を公開しない")
    void cannotInitializeUnconfirmedInvalidLobby(int participantCount) {
        SharedSurvivalLobby lobby = lobbyWithParticipants(participantCount);
        assertThrows(
                IllegalArgumentException.class,
                () -> lobby.confirmStart(new Random(1L))
        );
        assertThrows(
                IllegalStateException.class,
                () -> new SharedSurvivalGameInitializer().initialize(
                        lobby,
                        new TestItem("steak", 64),
                        TestItem::copy
                )
        );
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 20})
    @DisplayName("アイテム複製が途中で失敗した場合は完成結果を返さない")
    void doesNotPublishPartiallyInitializedRegistries(int participantCount) {
        SharedSurvivalLobby lobby = confirmedLobby(participantCount);
        AtomicInteger copyCount = new AtomicInteger();

        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> new SharedSurvivalGameInitializer().initialize(
                        lobby,
                        new TestItem("steak", 64),
                        item -> {
                            if (copyCount.incrementAndGet() == 2) {
                                throw new IllegalStateException("テスト用の複製失敗");
                            }
                            return item.copy();
                        }
                )
        );

        assertEquals("テスト用の複製失敗", failure.getMessage());
        // ロビーの確定正本は初期化失敗の影響を受けず、そのまま再利用できる。
        assertEquals(participantCount, lobby.confirmedGroupRegistry().participantCount());
    }

    private static SharedSurvivalLobby confirmedLobby(int participantCount) {
        SharedSurvivalLobby lobby = lobbyWithParticipants(participantCount);
        lobby.confirmStart(new Random(100L + participantCount));
        return lobby;
    }

    private static SharedSurvivalLobby lobbyWithParticipants(int participantCount) {
        SharedSurvivalLobby lobby = new SharedSurvivalLobby();
        for (int number = 1; number <= participantCount; number++) {
            lobby.join(participant(number));
        }
        return lobby;
    }

    private static Participant participant(int number) {
        return new Participant(
                ParticipantId.of(new UUID(0L, number)),
                "参加者" + number
        );
    }

    private record TestItem(String itemId, int count) {
        private TestItem {
            if (count <= 0) {
                throw new IllegalArgumentException("count must be positive");
            }
        }

        private TestItem copy() {
            return new TestItem(itemId, count);
        }
    }
}
