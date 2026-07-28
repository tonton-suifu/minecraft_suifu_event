package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.admin.AdminView;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalEventConfig;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.EventWorldBorderSettings;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.QueuedGroupDeathHandler;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.RandomSafeSpawnLocator;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.SpawnSearchConfig;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupAdminViewProvider;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.Random;

/**
 * GAME-001の復旧正本をFabric上の共有在庫・共有体力・死亡処理へ接続します。
 *
 * <p>既存のPaper環境には依存せず、Fabricサーバーのライフサイクル内だけで
 * ランタイムを生成・破棄します。復旧時の死亡後再配置先は明示的に
 * オーバーワールドを選び、設定範囲1000×1000とWorldBorderの共通部分から
 * 安全地点を探索します。</p>
 */
public final class SharedSurvivalRecoveryBootstrap {
    private static final Logger LOGGER =
            LoggerFactory.getLogger("minecraft_suifu_event/game-001-bootstrap");

    private static boolean registered;
    private static MinecraftServer boundServer;
    private static SharedSurvivalRuntimeBridge bridge;

    private SharedSurvivalRecoveryBootstrap() {
    }

    /** Fabricイベントを一度だけ登録します。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerLifecycleEvents.SERVER_STARTED.register(
                SharedSurvivalRecoveryBootstrap::onServerStarted
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(
                SharedSurvivalRecoveryBootstrap::onServerStopping
        );
    }

    /**
     * 稼働中の正本から、管理者本人へ返す全グループ表示を生成します。
     *
     * <p>権限判定と配送はコマンド層で行います。復旧待機中や未開始時は
     * ランタイム正本がまだ公開されていないため空を返します。</p>
     */
    static synchronized Optional<AdminView> currentAdminView() {
        if (bridge == null) {
            return Optional.empty();
        }
        return bridge.current()
                .map(context -> new GroupAdminViewProvider(context.groups()).inspect());
    }

    /** 実行中だけ公開される共有サバイバル正本を返します。 */
    public static synchronized Optional<SharedSurvivalRuntimeContext> currentContext() {
        if (bridge == null) {
            return Optional.empty();
        }
        return bridge.current();
    }

    /** 終了保存成功後にゲーム用runtimeだけを解除します。 */
    public static synchronized void deactivateFinishedRuntime(MinecraftServer server) {
        if (boundServer == server && bridge != null) {
            bridge.reset();
        }
    }

    /** 次試合へのリセット時に古いruntime参照を確実に解除します。 */
    public static synchronized void resetRuntime(MinecraftServer server) {
        deactivateFinishedRuntime(server);
    }

    private static synchronized void onServerStarted(MinecraftServer server) {
        if (bridge != null || boundServer != null) {
            throw new IllegalStateException(
                    "GAME-001復旧ブリッジが残っているため二重初期化できません"
            );
        }

        SharedSurvivalRuntimeBridge created = new SharedSurvivalRuntimeBridge(
                server,
                context -> new QueuedGroupDeathHandler(
                        server,
                        playerId -> context.groups().findGroupId(
                                ParticipantId.of(playerId)
                        ),
                        context.health(),
                        new RandomSafeSpawnLocator(
                                // ネザー・エンドで死亡した場合も、現行ルールでは
                                // オーバーワールドのイベント範囲へ再配置します。
                                (player, groupId, transactionId) ->
                                        Optional.ofNullable(server.getOverworld()),
                                () -> EventWorldBorderSettings.forServer(server)
                                        .currentConfig()
                                        .spawnSearchConfig(),
                                new Random()
                        )
                ),
                PendingDeathQueueRestorer.queuedHandler()
        );

        boundServer = server;
        bridge = created;
        FabricRecoveryRegistrar.installActivation(created);
        FabricRecoveryRegistrar.installSnapshotSupplier(created);
        LOGGER.info("GAME-001復旧ブリッジをFabricランタイムへ接続しました。");
    }

    private static synchronized void onServerStopping(MinecraftServer server) {
        if (boundServer != server || bridge == null) {
            return;
        }
        SharedSurvivalRuntimeBridge stopping = bridge;
        FabricRecoveryRegistrar.clearRuntimeBindings(stopping, stopping);
        stopping.stop();
        bridge = null;
        boundServer = null;
        LOGGER.info("GAME-001復旧ブリッジを破棄しました。");
    }
}
