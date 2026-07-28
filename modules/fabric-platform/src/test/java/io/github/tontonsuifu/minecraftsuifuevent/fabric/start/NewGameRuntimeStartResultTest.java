package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewGameRuntimeStartResultTest {

    @Test
    void emptyFailureExplicitlyMeansLobbyCanBeRetried() {
        RuntimeException cause = new RuntimeException("save failed");

        NewGameRuntimeStartResult result =
                NewGameRuntimeStartResult.emptyFailure("保存前失敗", cause);

        assertEquals(
                NewGameRuntimeStartResult.Status.EMPTY_FAILURE,
                result.status()
        );
        assertSame(cause, result.cause().orElseThrow());
    }

    @Test
    void recoveringFailurePreservesSavedGameForResume() {
        NewGameRuntimeStartResult result =
                NewGameRuntimeStartResult.recoveringFailure("有効化失敗", null);

        assertEquals(
                NewGameRuntimeStartResult.Status.RECOVERING_FAILURE,
                result.status()
        );
        assertFalse(result.cause().isPresent());
    }

    @Test
    void startedHasNoFailureCause() {
        NewGameRuntimeStartResult result = NewGameRuntimeStartResult.started();

        assertEquals(NewGameRuntimeStartResult.Status.STARTED, result.status());
        assertTrue(result.cause().isEmpty());
    }
}
