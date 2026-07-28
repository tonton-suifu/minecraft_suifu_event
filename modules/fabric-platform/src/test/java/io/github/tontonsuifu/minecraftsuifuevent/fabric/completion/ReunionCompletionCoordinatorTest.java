package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.completion.RoundId;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReunionCompletionCoordinatorTest {

    @Test
    void セッションUUIDを安定したラウンドIDに変換する() {
        UUID uuid = UUID.randomUUID();
        GameSessionId sessionId = new GameSessionId(uuid);

        RoundId first = ReunionCompletionCoordinator.roundIdOf(sessionId);
        RoundId second = ReunionCompletionCoordinator.roundIdOf(sessionId);

        assertEquals(new RoundId(uuid), first);
        assertEquals(first, second);
    }
}
