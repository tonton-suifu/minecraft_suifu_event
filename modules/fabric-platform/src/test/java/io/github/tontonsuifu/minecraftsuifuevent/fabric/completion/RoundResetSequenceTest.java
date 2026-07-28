package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryCommandResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoundResetSequenceTest {

    @Test
    void clearsCheckpointBeforeVolatileRoundState() {
        List<String> order = new ArrayList<>();

        RecoveryCommandResult result = RoundResetSequence.execute(
                () -> {
                    order.add("checkpoint");
                    return new RecoveryCommandResult(true, "ok");
                },
                () -> order.add("runtime"),
                () -> order.add("completion"),
                () -> order.add("lobby")
        );

        assertTrue(result.success());
        assertEquals(
                List.of("checkpoint", "runtime", "completion", "lobby"),
                order
        );
    }

    @Test
    void keepsAllVolatileStateWhenCheckpointResetIsRejected() {
        List<String> order = new ArrayList<>();

        RecoveryCommandResult result = RoundResetSequence.execute(
                () -> {
                    order.add("checkpoint");
                    return new RecoveryCommandResult(false, "not finished");
                },
                () -> order.add("runtime"),
                () -> order.add("completion"),
                () -> order.add("lobby")
        );

        assertFalse(result.success());
        assertEquals(List.of("checkpoint"), order);
    }
}
