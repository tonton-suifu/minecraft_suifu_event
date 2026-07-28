package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSession;
import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimer;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.GroupDeathHandler;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;
import net.minecraft.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalRuntimeBridgeTest {
    private SharedSurvivalRuntimeBridge bridge;

    @AfterEach
    void cleanup() {
        if (bridge != null) {
            bridge.stop();
        }
    }

    @Test
    @DisplayName("死亡キュー復元後に両ランタイムを取り付けて同じ正本を公開する")
    void activatesRestoredCanonicalState() throws Exception {
        RestoredSharedSurvivalState<ItemStack> restored = restoredState();
        AtomicBoolean queueReady = new AtomicBoolean();
        AtomicBoolean runtimeInstalled = new AtomicBoolean();
        GroupDeathHandler createdHandler = GroupDeathHandler.noOp();
        bridge = bridge(
                (context, handler) -> {
                    assertSame(createdHandler, handler);
                    return new TestRuntimePlan(
                        () -> {
                            assertTrue(queueReady.get());
                            runtimeInstalled.set(true);
                        },
                        () -> runtimeInstalled.set(false)
                    );
                },
                context -> createdHandler,
                (context, handler) -> {
                    assertSame(createdHandler, handler);
                    queueReady.set(true);
                    return () -> queueReady.set(false);
                }
        );

        bridge.activate(restored);

        SharedSurvivalRuntimeContext current = bridge.current().orElseThrow();
        assertSame(restored.groups(), current.groups());
        assertSame(restored.inventories(), current.inventories());
        assertSame(restored.health(), current.health());
        assertTrue(runtimeInstalled.get());
    }

    @Test
    @DisplayName("途中失敗時はランタイムと死亡キューを解除して再試行できる")
    void rollsBackAndAllowsRetry() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger runtimeUninstalls = new AtomicInteger();
        AtomicInteger queueUninstalls = new AtomicInteger();
        bridge = bridge(
                (context, handler) -> new TestRuntimePlan(
                        () -> {
                            if (attempts.incrementAndGet() == 1) {
                                throw new IllegalStateException("install failure");
                            }
                        },
                        runtimeUninstalls::incrementAndGet
                ),
                context -> GroupDeathHandler.noOp(),
                (context, handler) -> queueUninstalls::incrementAndGet
        );

        assertThrows(IllegalStateException.class,
                () -> bridge.activate(restoredState()));
        assertTrue(bridge.current().isEmpty());
        assertEquals(1, runtimeUninstalls.get());
        assertEquals(1, queueUninstalls.get());

        bridge.activate(restoredState());
        assertTrue(bridge.current().isPresent());
    }

    @Test
    @DisplayName("有効化済みブリッジの二重activationを拒否する")
    void rejectsDuplicateActivation() throws Exception {
        bridge = bridge(
                (context, handler) -> new TestRuntimePlan(() -> { }, () -> { }),
                context -> GroupDeathHandler.noOp(),
                (context, handler) -> PendingDeathQueueRestorer.Installation.noOp()
        );
        bridge.activate(restoredState());

        assertThrows(IllegalStateException.class,
                () -> bridge.activate(restoredState()));
    }

    @Test
    @DisplayName("stopはランタイムと死亡キューを解除してcurrentを空にする")
    void stopUninstallsEverything() throws Exception {
        AtomicBoolean runtimeInstalled = new AtomicBoolean();
        AtomicBoolean queueInstalled = new AtomicBoolean();
        bridge = bridge(
                (context, handler) -> new TestRuntimePlan(
                        () -> runtimeInstalled.set(true),
                        () -> runtimeInstalled.set(false)
                ),
                context -> GroupDeathHandler.noOp(),
                (context, handler) -> {
                    queueInstalled.set(true);
                    return () -> queueInstalled.set(false);
                }
        );
        bridge.activate(restoredState());

        bridge.stop();

        assertFalse(runtimeInstalled.get());
        assertFalse(queueInstalled.get());
        assertTrue(bridge.current().isEmpty());
    }

    @Test
    @DisplayName("一時停止中タイマーとcurrentの全正本からcheckpointを取得する")
    void capturesCheckpointFromCurrentContext() throws Exception {
        RestoredSharedSurvivalState<ItemStack> restored = restoredState();
        bridge = bridge(
                (context, handler) -> new TestRuntimePlan(() -> { }, () -> { }),
                context -> GroupDeathHandler.noOp(),
                (context, handler) -> PendingDeathQueueRestorer.Installation.noOp()
        );
        bridge.activate(restored);
        GameSession session = new GameSession(restored.sessionId());
        GameTimer timer = new GameTimer(
                () -> Instant.parse("2026-07-26T00:00:00Z"),
                restored.timer().duration(),
                () -> { }
        );
        timer.restorePaused(restored.timer());

        var checkpoint = bridge.capture(session, timer);

        assertEquals(restored.sessionId(), checkpoint.sessionId());
        assertEquals(restored.participants(), checkpoint.participants());
        assertEquals(restored.groups().groups(), checkpoint.groups());
        assertEquals(restored.escapeRanking(), checkpoint.escapeRanking());
    }

    @Test
    @DisplayName("死亡ハンドラーFactory失敗時は非有効のまま再試行できる")
    void factoryFailureLeavesBridgeRetryable() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger runtimeCreates = new AtomicInteger();
        bridge = bridge(
                (context, handler) -> {
                    runtimeCreates.incrementAndGet();
                    return new TestRuntimePlan(() -> { }, () -> { });
                },
                context -> {
                    if (attempts.incrementAndGet() == 1) {
                        throw new IllegalStateException("factory failure");
                    }
                    return GroupDeathHandler.noOp();
                },
                (context, handler) -> PendingDeathQueueRestorer.Installation.noOp()
        );

        assertThrows(IllegalStateException.class,
                () -> bridge.activate(restoredState()));
        assertTrue(bridge.current().isEmpty());
        assertEquals(0, runtimeCreates.get());

        bridge.activate(restoredState());
        assertTrue(bridge.current().isPresent());
        assertEquals(1, runtimeCreates.get());
    }

    @Test
    @DisplayName("サーバーメインスレッド外のactivationを拒否する")
    void rejectsActivationOffMainThread() {
        bridge = new SharedSurvivalRuntimeBridge(
                () -> false,
                (context, handler) -> new TestRuntimePlan(() -> { }, () -> { }),
                context -> GroupDeathHandler.noOp(),
                (context, handler) -> PendingDeathQueueRestorer.Installation.noOp()
        );

        assertThrows(IllegalStateException.class,
                () -> bridge.activate(restoredState()));
        bridge = null;
    }

    private SharedSurvivalRuntimeBridge bridge(
            SharedSurvivalRuntimeBridge.RuntimePlanFactory factory,
            GroupDeathHandlerFactory deathHandlerFactory,
            PendingDeathQueueRestorer queueRestorer
    ) {
        return new SharedSurvivalRuntimeBridge(
                () -> true,
                factory,
                deathHandlerFactory,
                queueRestorer
        );
    }

    private RestoredSharedSurvivalState<ItemStack> restoredState() {
        Participant first = new Participant(
                ParticipantId.of(UUID.randomUUID()),
                "参加者A"
        );
        Participant second = new Participant(
                ParticipantId.of(UUID.randomUUID()),
                "参加者B"
        );
        GroupId groupId = new GroupId(UUID.randomUUID());
        GroupRegistry groups = new GroupRegistry(List.of(
                new PlayerGroup(groupId, List.of(first, second))
        ));
        GroupInventoryRegistry<ItemStack> inventories =
                new GroupInventoryRegistry<>(ItemStack::copy);
        inventories.inventoryOf(groupId);
        GroupHealthRegistry health = new GroupHealthRegistry();
        health.healthOf(groupId);
        return new RestoredSharedSurvivalState<>(
                GameSessionId.create(),
                new GameTimerCheckpoint(
                        Duration.ofMinutes(90),
                        Duration.ofMinutes(30),
                        false
                ),
                List.of(first, second),
                groups,
                inventories,
                health,
                List.of()
        );
    }

    private record TestRuntimePlan(
            Runnable installer,
            Runnable uninstaller
    ) implements SharedSurvivalRuntimeBridge.RuntimePlan {
        @Override
        public void install() {
            installer.run();
        }

        @Override
        public void uninstall() {
            uninstaller.run();
        }
    }
}
