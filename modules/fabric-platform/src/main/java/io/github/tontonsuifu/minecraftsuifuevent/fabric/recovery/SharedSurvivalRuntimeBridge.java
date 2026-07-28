package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSession;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimer;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.GroupDeathHandler;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthCoordinator;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthRuntime;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory.SharedInventoryCoordinator;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory.SharedInventoryRuntime;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Objects;
import java.util.Optional;

/**
 * 復元済みGAME-001正本のactivationと、その後のcheckpoint取得を対で提供します。
 *
 * <p>{@link FabricRecoveryRegistrar}へは自動登録しません。起動構成側が
 * このインスタンスを{@link RecoveryActivation}および
 * {@link CheckpointSnapshotSupplier}として明示的に渡します。</p>
 */
public final class SharedSurvivalRuntimeBridge
        implements RecoveryActivation<ItemStack>, CheckpointSnapshotSupplier<ItemStack> {

    private static SharedSurvivalRuntimeBridge activeOwner;

    private final MainThreadCheck mainThreadCheck;
    private final RuntimePlanFactory runtimePlanFactory;
    private final GroupDeathHandlerFactory deathHandlerFactory;
    private final PendingDeathQueueRestorer deathQueueRestorer;

    private SharedSurvivalRuntimeContext current;
    private GroupDeathHandler installedDeathHandler;
    private RuntimePlan installedRuntime;
    private PendingDeathQueueRestorer.Installation installedDeathQueue;

    /**
     * Fabric実行環境で使うブリッジを作成します。
     *
     * @param server 対象Minecraftサーバー
     * @param deathHandlerFactory 復元正本からグループ死亡処理を生成するFactory
     * @param deathQueueRestorer 復元済み死亡待ちをキューへ戻す実装
     */
    public SharedSurvivalRuntimeBridge(
            MinecraftServer server,
            GroupDeathHandlerFactory deathHandlerFactory,
            PendingDeathQueueRestorer deathQueueRestorer
    ) {
        this(
                Objects.requireNonNull(server, "server")::isOnThread,
                (context, deathHandler) ->
                        new FabricRuntimePlan(server, context, deathHandler),
                deathHandlerFactory,
                deathQueueRestorer
        );
    }

    /**
     * 純Javaテストからinstall境界を差し替えるためのコンストラクタです。
     */
    SharedSurvivalRuntimeBridge(
            MainThreadCheck mainThreadCheck,
            RuntimePlanFactory runtimePlanFactory,
            GroupDeathHandlerFactory deathHandlerFactory,
            PendingDeathQueueRestorer deathQueueRestorer
    ) {
        this.mainThreadCheck = Objects.requireNonNull(mainThreadCheck, "mainThreadCheck");
        this.runtimePlanFactory =
                Objects.requireNonNull(runtimePlanFactory, "runtimePlanFactory");
        this.deathHandlerFactory =
                Objects.requireNonNull(deathHandlerFactory, "deathHandlerFactory");
        this.deathQueueRestorer =
                Objects.requireNonNull(deathQueueRestorer, "deathQueueRestorer");
    }

    /**
     * 固定ハンドラーを使うテスト向け構築方法です。
     */
    SharedSurvivalRuntimeBridge(
            MainThreadCheck mainThreadCheck,
            RuntimePlanFactory runtimePlanFactory,
            GroupDeathHandler deathHandler,
            PendingDeathQueueRestorer deathQueueRestorer
    ) {
        this(
                mainThreadCheck,
                runtimePlanFactory,
                context -> Objects.requireNonNull(deathHandler, "deathHandler"),
                deathQueueRestorer
        );
    }

    /**
     * 復元正本を共有在庫・共有体力ランタイムへ原子的に接続します。
     *
     * <p>死亡キュー再構築、コーディネーター構築、両runtimeのinstallの
     * すべてが成功して初めてcurrentを公開します。途中失敗時は両runtimeと
     * 死亡キューを破棄し、同じブリッジで再試行できます。</p>
     */
    @Override
    public void activate(RestoredSharedSurvivalState<ItemStack> state) throws Exception {
        assertMainThread();
        Objects.requireNonNull(state, "state");
        if (current != null || activeOwner != null) {
            throw new IllegalStateException("GAME-001ランタイムはすでに有効です");
        }

        SharedSurvivalRuntimeContext candidate = SharedSurvivalRuntimeContext.from(state);
        GroupDeathHandler deathHandler = null;
        RuntimePlan runtimePlan = null;
        PendingDeathQueueRestorer.Installation deathQueue = null;
        try {
            // QueuedGroupDeathHandlerが必ず復元後のhealth正本を参照できるよう、
            // context確定後、死亡キューやruntimeより先に試合専用handlerを生成する。
            deathHandler = Objects.requireNonNull(
                    deathHandlerFactory.create(candidate),
                    "deathHandlerFactory result"
            );
            // 体力runtimeのinstallはオンライン参加者のpending死亡を直ちに参照するため、
            // 先に死亡キューを再構築し、欠けた状態を外部へ公開しない。
            deathQueue = Objects.requireNonNull(
                    deathQueueRestorer.rebuild(candidate, deathHandler),
                    "deathQueueRestorer result"
            );
            runtimePlan = Objects.requireNonNull(
                    runtimePlanFactory.create(candidate, deathHandler),
                    "runtimePlanFactory result"
            );
            runtimePlan.install();
            installedDeathQueue = deathQueue;
            installedRuntime = runtimePlan;
            installedDeathHandler = deathHandler;
            current = candidate;
            activeOwner = this;
        } catch (Exception | Error failure) {
            if (runtimePlan != null) {
                runtimePlan.uninstall();
            }
            if (deathQueue != null) {
                deathQueue.uninstall();
            }
            installedDeathQueue = null;
            installedRuntime = null;
            installedDeathHandler = null;
            current = null;
            if (activeOwner == this) {
                activeOwner = null;
            }
            throw failure;
        }
    }

    /**
     * 現在の正本群から保存用チェックポイントを取得します。
     */
    @Override
    public SharedSurvivalCheckpoint<ItemStack> capture(
            GameSession session,
            GameTimer pausedTimer
    ) {
        assertMainThread();
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(pausedTimer, "pausedTimer");
        SharedSurvivalRuntimeContext active = requireCurrent();
        if (!active.sessionId().equals(session.id())) {
            throw new IllegalArgumentException("現在の試合IDと保存対象の試合IDが一致しません");
        }

        return SharedSurvivalCheckpoint.capture(
                session.id(),
                pausedTimer.checkpoint(),
                active.participants(),
                active.groups(),
                active.inventories(),
                active.health(),
                active.escapeRanking(),
                ItemStack::copy
        );
    }

    /**
     * 現在有効な正本群を返します。
     *
     * <p>脱出処理など後続PGMはこの窓口から同じ正本を参照します。</p>
     */
    public Optional<SharedSurvivalRuntimeContext> current() {
        assertMainThread();
        return Optional.ofNullable(current);
    }

    /** サーバー停止時に両runtimeと復元死亡キューを破棄します。 */
    public void stop() {
        deactivate();
    }

    /** 試合リセット時に両runtimeと復元死亡キューを破棄します。 */
    public void reset() {
        deactivate();
    }

    private void deactivate() {
        assertMainThread();
        RuntimePlan runtime = installedRuntime;
        PendingDeathQueueRestorer.Installation deathQueue = installedDeathQueue;

        // コールバックの流入を止めてから死亡キューを破棄する。
        installedRuntime = null;
        installedDeathQueue = null;
        installedDeathHandler = null;
        current = null;
        if (activeOwner == this) {
            activeOwner = null;
        }
        RuntimeException cleanupFailure = null;
        if (runtime != null) {
            try {
                runtime.uninstall();
            } catch (RuntimeException failure) {
                cleanupFailure = failure;
            }
        }
        if (deathQueue != null) {
            try {
                deathQueue.uninstall();
            } catch (RuntimeException failure) {
                if (cleanupFailure == null) {
                    cleanupFailure = failure;
                } else {
                    cleanupFailure.addSuppressed(failure);
                }
            }
        }
        if (cleanupFailure != null) {
            throw cleanupFailure;
        }
    }

    private SharedSurvivalRuntimeContext requireCurrent() {
        if (current == null) {
            throw new IllegalStateException("GAME-001ランタイムは有効化されていません");
        }
        return current;
    }

    private void assertMainThread() {
        if (!mainThreadCheck.isMainThread()) {
            throw new IllegalStateException(
                    "GAME-001ランタイム操作はサーバーメインスレッド限定です"
            );
        }
    }

    @FunctionalInterface
    interface MainThreadCheck {
        boolean isMainThread();
    }

    @FunctionalInterface
    interface RuntimePlanFactory {
        RuntimePlan create(
                SharedSurvivalRuntimeContext context,
                GroupDeathHandler deathHandler
        );
    }

    interface RuntimePlan {
        void install();

        void uninstall();
    }

    /**
     * 本番用のFabric runtime取り付け計画です。
     */
    private static final class FabricRuntimePlan implements RuntimePlan {
        private final MinecraftServer server;
        private final SharedInventoryCoordinator inventoryCoordinator;
        private final SharedHealthCoordinator healthCoordinator;
        private FabricRuntimePlan(
                MinecraftServer server,
                SharedSurvivalRuntimeContext context,
                GroupDeathHandler deathHandler
        ) {
            this.server = Objects.requireNonNull(server, "server");
            this.inventoryCoordinator = new SharedInventoryCoordinator(
                    server,
                    context.groups(),
                    context.inventories()
            );
            this.healthCoordinator = new SharedHealthCoordinator(
                    server,
                    context.groups(),
                    context.health(),
                    deathHandler
            );
        }

        @Override
        public void install() {
            boolean inventoryInstalled = false;
            try {
                SharedInventoryRuntime.install(inventoryCoordinator);
                inventoryInstalled = true;
                SharedHealthRuntime.install(healthCoordinator);

                // 全員接続は要求せず、現在オンラインの参加者だけを正本へ合わせる。
                for (ServerPlayerEntity player :
                        server.getPlayerManager().getPlayerList()) {
                    inventoryCoordinator.restoreOnJoin(player);
                }
            } catch (RuntimeException | Error failure) {
                SharedHealthRuntime.uninstall();
                if (inventoryInstalled) {
                    SharedInventoryRuntime.uninstall();
                }
                throw failure;
            }
        }

        @Override
        public void uninstall() {
            // 部分install失敗後にも安全に呼べるよう、常に両方を解除する。
            SharedHealthRuntime.uninstall();
            SharedInventoryRuntime.uninstall();
        }
    }
}
