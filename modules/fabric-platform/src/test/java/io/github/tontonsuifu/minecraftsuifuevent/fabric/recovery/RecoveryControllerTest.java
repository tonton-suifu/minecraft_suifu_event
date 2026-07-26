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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecoveryControllerTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void チェックポイントなしはEMPTYになりresumeを拒否する() {
        MemoryCodec codec = new MemoryCodec();
        RecoveryController<String> controller = controller(codec, new MutableClock());

        controller.initialize();

        assertEquals(RecoveryRuntimeStatus.EMPTY, controller.status());
        assertFalse(controller.resume().success());
    }

    @Test
    void decode不能なcheckpointはCORRUPTEDとしてresumeを拒否する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        codec.failDecode = true;
        RecoveryController<String> controller = controller(codec, new MutableClock());

        controller.initialize();
        controller.installActivation(state -> {
            throw new AssertionError("破損時にactivationを呼んではいけません");
        });

        assertEquals(RecoveryRuntimeStatus.CORRUPTED, controller.status());
        assertFalse(controller.resume().success());
        assertTrue(controller.session().isEmpty());
        assertTrue(controller.errorMessage().isPresent());
    }

    @Test
    void 復旧直後は時間を進めずactivation未設定なら拒否する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        MutableClock clock = new MutableClock();
        RecoveryController<String> controller = controller(codec, clock);

        controller.initialize();
        clock.advance(Duration.ofMinutes(10));

        assertEquals(RecoveryRuntimeStatus.RECOVERING, controller.status());
        assertEquals(Duration.ofMinutes(80), controller.timer().orElseThrow().remaining());
        RecoveryCommandResult result = controller.resume();
        assertFalse(result.success());
        assertTrue(result.message().contains("未設定"));
        assertEquals(GameState.RECOVERING, controller.session().orElseThrow().state());
    }

    @Test
    void activation成功後だけRUNNINGへ遷移し全員接続は要求しない() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        MutableClock clock = new MutableClock();
        RecoveryController<String> controller = controller(codec, clock);
        AtomicInteger activated = new AtomicInteger();
        controller.initialize();
        controller.installActivation(state -> activated.incrementAndGet());

        RecoveryCommandResult result = controller.resume();

        assertTrue(result.success());
        assertEquals(1, activated.get());
        assertEquals(RecoveryRuntimeStatus.RUNNING, controller.status());
        assertEquals(GameState.RUNNING, controller.session().orElseThrow().state());
        clock.advance(Duration.ofMinutes(1));
        assertEquals(Duration.ofMinutes(79), controller.timer().orElseThrow().remaining());
        assertFalse(controller.resume().success());
    }

    @Test
    void activation失敗時はRECOVERINGと停止時間を維持する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        MutableClock clock = new MutableClock();
        RecoveryController<String> controller = controller(codec, clock);
        controller.initialize();
        controller.installActivation(state -> {
            throw new IOException("接続失敗");
        });

        assertFalse(controller.resume().success());
        assertEquals(RecoveryRuntimeStatus.RECOVERING, controller.status());
        assertEquals(GameState.RECOVERING, controller.session().orElseThrow().state());
        assertTrue(controller.timer().orElseThrow().isPaused());
    }

    @Test
    void RUNNING中は20tickごとに残り時間を保存する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        MutableClock clock = new MutableClock();
        RecoveryController<String> controller = controller(codec, clock);
        controller.initialize();
        controller.installActivation(state -> {
        });
        controller.installSnapshotSupplier((session, pausedTimer) ->
                checkpoint(session.id(), pausedTimer.checkpoint()));
        assertTrue(controller.resume().success());
        clock.advance(Duration.ofSeconds(15));

        for (int tick = 0; tick < 19; tick++) {
            controller.endServerTick();
        }
        assertEquals(Duration.ofMinutes(80), codec.latest.timer().remaining());
        controller.endServerTick();

        assertEquals(
                Duration.ofMinutes(79).plusSeconds(45),
                codec.latest.timer().remaining()
        );
        assertEquals(RecoveryRuntimeStatus.RUNNING, controller.status());
        assertFalse(controller.timer().orElseThrow().isPaused());
    }

    @Test
    void 停止時はタイマーを止め最終checkpointを保存する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        MutableClock clock = new MutableClock();
        RecoveryController<String> controller = controller(codec, clock);
        controller.initialize();
        controller.installActivation(state -> {
        });
        controller.installSnapshotSupplier((session, pausedTimer) ->
                checkpoint(session.id(), pausedTimer.checkpoint()));
        controller.resume();
        clock.advance(Duration.ofSeconds(30));

        controller.stopAndSave();

        assertTrue(controller.timer().orElseThrow().isPaused());
        assertEquals(
                Duration.ofMinutes(79).plusSeconds(30),
                codec.latest.timer().remaining()
        );
    }

    @Test
    void 保存取得処理がなければ初期化せず日本語エラーを保持する() throws Exception {
        MemoryCodec codec = savedCheckpointCodec();
        RecoveryController<String> controller = controller(codec, new MutableClock());
        controller.initialize();
        controller.installActivation(state -> {
        });
        controller.resume();

        for (int tick = 0; tick < 20; tick++) {
            controller.endServerTick();
        }

        assertTrue(controller.errorMessage().orElseThrow().contains("未設定"));
        assertEquals(RecoveryRuntimeStatus.RUNNING, controller.status());
    }

    @Test
    void 異なるスレッドからの操作を拒否する() throws InterruptedException {
        RecoveryController<String> controller =
                controller(new MemoryCodec(), new MutableClock());
        AtomicInteger rejected = new AtomicInteger();
        Thread thread = new Thread(() -> {
            try {
                controller.initialize();
            } catch (IllegalStateException exception) {
                rejected.incrementAndGet();
            }
        });

        thread.start();
        thread.join();

        assertEquals(1, rejected.get());
        controller.initialize();
        assertEquals(RecoveryRuntimeStatus.EMPTY, controller.status());
    }

    private RecoveryController<String> controller(
            MemoryCodec codec,
            MutableClock clock
    ) {
        return new RecoveryController<>(
                new CheckpointCoordinator<>(
                        new AtomicCheckpointStore(temporaryDirectory.resolve("checkpoint.dat")),
                        codec
                ),
                clock,
                () -> {
                }
        );
    }

    private MemoryCodec savedCheckpointCodec() throws Exception {
        MemoryCodec codec = new MemoryCodec();
        try (CheckpointCoordinator<SharedSurvivalCheckpoint<String>> writer =
                     new CheckpointCoordinator<>(
                             new AtomicCheckpointStore(
                                     temporaryDirectory.resolve("checkpoint.dat")
                             ),
                             codec
                     )) {
            writer.save(checkpoint(
                    new GameSessionId(UUID.fromString(
                            "00000000-0000-0000-0000-000000000100"
                    )),
                    new GameTimerCheckpoint(
                            Duration.ofMinutes(90),
                            Duration.ofMinutes(80),
                            false
                    )
            ));
        }
        return codec;
    }

    private static SharedSurvivalCheckpoint<String> checkpoint(
            GameSessionId sessionId,
            GameTimerCheckpoint timer
    ) {
        Participant participant = new Participant(
                new ParticipantId(UUID.fromString(
                        "00000000-0000-0000-0000-000000000001"
                )),
                "player"
        );
        Participant secondParticipant = new Participant(
                new ParticipantId(UUID.fromString(
                        "00000000-0000-0000-0000-000000000002"
                )),
                "second-player"
        );
        GroupId groupId = new GroupId(UUID.fromString(
                "00000000-0000-0000-0000-000000000011"
        ));
        PlayerGroup group = new PlayerGroup(
                groupId,
                List.of(participant, secondParticipant)
        );
        GroupInventoryRegistry<String> inventories =
                new GroupInventoryRegistry<>(value -> value);
        inventories.inventoryOf(groupId);
        return new SharedSurvivalCheckpoint<>(
                sessionId,
                timer,
                List.of(participant, secondParticipant),
                List.of(group),
                inventories.checkpoints(),
                Map.of(groupId, new HealthCheckpoint(20.0, 0, Optional.empty())),
                List.of(),
                value -> value
        );
    }

    private static final class MutableClock implements GameClock {
        private Instant current = Instant.parse("2026-07-26T00:00:00Z");

        @Override
        public Instant now() {
            return current;
        }

        void advance(Duration duration) {
            current = current.plus(duration);
        }
    }

    /**
     * 制御ロジックの単体試験用Codecです。実運用ではNBT Codecが不変payloadを生成します。
     */
    private static final class MemoryCodec
            implements CheckpointCodec<SharedSurvivalCheckpoint<String>> {
        private SharedSurvivalCheckpoint<String> latest;
        private boolean failDecode;

        @Override
        public byte[] encode(SharedSurvivalCheckpoint<String> checkpoint) {
            latest = checkpoint;
            return new byte[]{1};
        }

        @Override
        public SharedSurvivalCheckpoint<String> decode(byte[] payload) {
            if (failDecode) {
                throw new IllegalArgumentException("decode失敗");
            }
            if (latest == null) {
                throw new IllegalStateException("checkpointなし");
            }
            return latest;
        }
    }
}
