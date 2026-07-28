package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class FabricSharedSurvivalStartHandlerTest {

    @Test
    void offlinePlayersMessageListsEveryMissingParticipantInOrder() {
        assertEquals(
                "未接続の参加者がいるため開始できません: Alice, Bob, Carol",
                FabricSharedSurvivalStartHandler.offlinePlayersMessage(
                        List.of("Alice", "Bob", "Carol")
                )
        );
    }

    @Test
    void offlinePlayersMessageRejectsNullList() {
        assertThrows(
                NullPointerException.class,
                () -> FabricSharedSurvivalStartHandler.offlinePlayersMessage(null)
        );
    }

    @Test
    void groupSizeMessageContainsOnlyOwnGroupSize() {
        assertEquals(
                "あなたは2人グループです。",
                FabricSharedSurvivalStartHandler.groupSizeMessage(2)
        );
        assertEquals(
                "あなたは3人グループです。",
                FabricSharedSurvivalStartHandler.groupSizeMessage(3)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> FabricSharedSurvivalStartHandler.groupSizeMessage(1)
        );
    }

    @Test
    void postStartNotificationFailureDoesNotRollbackStartedGame() {
        assertDoesNotThrow(() ->
                FabricSharedSurvivalStartHandler.runPostStartNotification(
                        () -> {
                            throw new IllegalStateException("injected");
                        }
                ));
    }

    @Test
    void onlyNonOperatorsAreForcedToSurvivalAfterStart() {
        assertEquals(
                true,
                FabricSharedSurvivalStartHandler.shouldForceSurvival(false)
        );
        assertEquals(
                false,
                FabricSharedSurvivalStartHandler.shouldForceSurvival(true)
        );
    }
}
