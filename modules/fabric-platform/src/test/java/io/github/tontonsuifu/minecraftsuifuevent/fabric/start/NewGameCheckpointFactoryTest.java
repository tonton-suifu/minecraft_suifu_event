package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.InitializedSharedSurvivalGame;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class NewGameCheckpointFactoryTest {

    @Test
    void createsFreshSessionWithFullyRemainingUnnotifiedTimerAndCopiedItems() {
        Duration duration = Duration.ofMinutes(90);
        GameSessionId expectedSession = new GameSessionId(UUID.fromString(
                "123e4567-e89b-12d3-a456-426614174000"
        ));
        MutableItem starter = new MutableItem("steak");
        NewGameCheckpointFactory<MutableItem> factory = new NewGameCheckpointFactory<>(
                duration,
                () -> expectedSession,
                MutableItem::copy
        );

        var checkpoint = factory.create(game(starter));

        assertEquals(expectedSession, checkpoint.sessionId());
        assertEquals(duration, checkpoint.timer().duration());
        assertEquals(duration, checkpoint.timer().remaining());
        assertFalse(checkpoint.timer().expirationNotified());
        MutableItem copiedStarter = checkpoint.inventoryCheckpoints().values().iterator()
                .next().slots().getFirst().value(MutableItem::copy).orElseThrow();
        assertEquals(starter.name, copiedStarter.name);
        assertNotSame(starter, copiedStarter);
    }

    private static InitializedSharedSurvivalGame<MutableItem> game(MutableItem starter) {
        Participant alice = new Participant(
                new ParticipantId(UUID.fromString("123e4567-e89b-12d3-a456-426614174001")),
                "Alice"
        );
        Participant bob = new Participant(
                new ParticipantId(UUID.fromString("123e4567-e89b-12d3-a456-426614174002")),
                "Bob"
        );
        GroupId groupId = new GroupId(UUID.fromString(
                "123e4567-e89b-12d3-a456-426614174003"
        ));
        GroupRegistry groups = new GroupRegistry(List.of(
                new PlayerGroup(groupId, List.of(alice, bob))
        ));
        GroupInventoryRegistry<MutableItem> inventories =
                new GroupInventoryRegistry<>(MutableItem::copy);
        inventories.inventoryOf(groupId).initializeStarterItem(starter);
        GroupHealthRegistry health = new GroupHealthRegistry();
        health.healthOf(groupId);
        return new InitializedSharedSurvivalGame<>(
                List.of(alice, bob),
                groups,
                inventories,
                health,
                List.of()
        );
    }

    private record MutableItem(String name) {
        MutableItem copy() {
            return new MutableItem(name);
        }
    }
}
