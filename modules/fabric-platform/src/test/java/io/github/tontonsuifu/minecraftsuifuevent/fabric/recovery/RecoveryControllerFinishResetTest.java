package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameState;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.AtomicCheckpointStore;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.CheckpointCodec;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.CheckpointCoordinator;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameClock;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpointPhase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecoveryControllerFinishResetTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void 終了を保存し再起動後もFINISHEDとして復元する() {
        MemoryCodec codec = new MemoryCodec();
        RecoveryController<String> running = startRunning(codec);

        RecoveryCommandResult result = running.finishCurrentGame();

        assertTrue(result.success());
        assertEquals(RecoveryRuntimeStatus.FINISHED, running.status());
        assertEquals(GameState.FINISHED, running.session().orElseThrow().state());
        assertTrue(running.timer().orElseThrow().isPaused());
        assertEquals(SharedSurvivalCheckpointPhase.FINISHED, codec.latest.phase());

        AtomicInteger activations = new AtomicInteger();
        RecoveryController<String> restarted = controller(codec);
        restarted.installActivation(state -> activations.incrementAndGet());
        restarted.initialize();

        assertEquals(RecoveryRuntimeStatus.FINISHED, restarted.status());
        assertEquals(GameState.FINISHED, restarted.session().orElseThrow().state());
        assertFalse(restarted.resume().success());
        assertEquals(0, activations.get());
    }

    @Test
    void 終了保存失敗時はRUNNINGとタイマー進行を維持する() {
        MemoryCodec codec = new MemoryCodec();
        RecoveryController<String> controller = startRunning(codec);
        codec.failEncode = true;

        RecoveryCommandResult result = controller.finishCurrentGame();

        assertFalse(result.success());
        assertEquals(RecoveryRuntimeStatus.RUNNING, controller.status());
        assertEquals(GameState.RUNNING, controller.session().orElseThrow().state());
        assertFalse(controller.timer().orElseThrow().isPaused());
    }

    @Test
    void 終了済み試合をresetすると保存と実行時状態を消去する() {
        MemoryCodec codec = new MemoryCodec();
        RecoveryController<String> controller = startRunning(codec);
        assertTrue(controller.finishCurrentGame().success());

        RecoveryCommandResult result = controller.resetFinishedGame();

        assertTrue(result.success());
        assertEquals(RecoveryRuntimeStatus.EMPTY, controller.status());
        assertTrue(controller.session().isEmpty());
        assertTrue(controller.timer().isEmpty());
        assertFalse(Files.exists(checkpointPath()));
        assertFalse(Files.exists(backupPath()));
    }

    @Test
    void resetの一部削除失敗時はFINISHEDを維持する() throws Exception {
        MemoryCodec codec = new MemoryCodec();
        RecoveryController<String> controller = startRunning(codec);
        assertTrue(controller.finishCurrentGame().success());
        Files.delete(backupPath());
        Files.createDirectory(backupPath());
        Files.write(backupPath().resolve("blocker"), new byte[]{1});

        RecoveryCommandResult result = controller.resetFinishedGame();

        assertFalse(result.success());
        assertEquals(RecoveryRuntimeStatus.FINISHED, controller.status());
        assertEquals(GameState.FINISHED, controller.session().orElseThrow().state());
    }

    private RecoveryController<String> startRunning(MemoryCodec codec) {
        RecoveryController<String> controller = controller(codec);
        SharedSurvivalCheckpoint<String> initial = checkpoint(
                new GameTimerCheckpoint(
                        Duration.ofMinutes(90),
                        Duration.ofMinutes(90),
                        false
                )
        );
        controller.initialize();
        controller.installActivation(state -> {
        });
        controller.installSnapshotSupplier((session, timer) -> checkpoint(timer.checkpoint()));
        assertTrue(controller.startNewGame(initial).success());
        return controller;
    }

    private RecoveryController<String> controller(MemoryCodec codec) {
        return new RecoveryController<>(
                new CheckpointCoordinator<>(
                        new AtomicCheckpointStore(checkpointPath()),
                        codec
                ),
                new FixedClock(),
                () -> {
                }
        );
    }

    private Path checkpointPath() {
        return temporaryDirectory.resolve("checkpoint.dat");
    }

    private Path backupPath() {
        return temporaryDirectory.resolve("checkpoint.dat.bak");
    }

    private static SharedSurvivalCheckpoint<String> checkpoint(
            GameTimerCheckpoint timer
    ) {
        Participant first = new Participant(
                new ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000001")),
                "first"
        );
        Participant second = new Participant(
                new ParticipantId(UUID.fromString("00000000-0000-0000-0000-000000000002")),
                "second"
        );
        GroupId groupId = new GroupId(
                UUID.fromString("00000000-0000-0000-0000-000000000011")
        );
        GroupInventoryRegistry<String> inventories =
                new GroupInventoryRegistry<>(value -> value);
        inventories.inventoryOf(groupId);
        return new SharedSurvivalCheckpoint<>(
                new GameSessionId(UUID.fromString("00000000-0000-0000-0000-000000000100")),
                timer,
                List.of(first, second),
                List.of(new PlayerGroup(groupId, List.of(first, second))),
                inventories.checkpoints(),
                Map.of(groupId, new HealthCheckpoint(20.0, 0, Optional.empty())),
                List.of(),
                value -> value
        );
    }

    private static final class FixedClock implements GameClock {
        @Override
        public Instant now() {
            return Instant.parse("2026-07-26T00:00:00Z");
        }
    }

    private static final class MemoryCodec
            implements CheckpointCodec<SharedSurvivalCheckpoint<String>> {
        private SharedSurvivalCheckpoint<String> latest;
        private boolean failEncode;

        @Override
        public byte[] encode(SharedSurvivalCheckpoint<String> checkpoint) {
            if (failEncode) {
                throw new IllegalStateException("encode失敗");
            }
            latest = checkpoint;
            return new byte[]{1};
        }

        @Override
        public SharedSurvivalCheckpoint<String> decode(byte[] payload) {
            if (latest == null) {
                throw new IllegalStateException("checkpointなし");
            }
            return latest;
        }
    }
}
