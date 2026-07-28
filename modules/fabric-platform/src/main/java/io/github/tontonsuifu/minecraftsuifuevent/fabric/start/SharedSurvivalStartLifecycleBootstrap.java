package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby.FabricLobbyCommandRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.EventWorldBorderSettings;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

/**
 * GAME-001 の新規ゲーム開始機能を Fabric サーバーの寿命に合わせて接続します。
 *
 * <p>サーバー開始後にだけ {@code /event start} の実装を接続し、停止時には同じ
 * サーバーのハンドラーと参照だけを破棄します。これにより、再起動後に古い
 * {@link MinecraftServer} を保持したまま開始処理が実行されることを防ぎます。</p>
 */
public final class SharedSurvivalStartLifecycleBootstrap {
    private static boolean registered;
    private static MinecraftServer boundServer;
    private static FabricSharedSurvivalStartHandler installedHandler;

    private SharedSurvivalStartLifecycleBootstrap() {
    }

    /** Fabric のライフサイクルイベントを一度だけ登録します。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerLifecycleEvents.SERVER_STARTED.register(
                SharedSurvivalStartLifecycleBootstrap::onServerStarted
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(
                SharedSurvivalStartLifecycleBootstrap::onServerStopping
        );
    }

    /**
     * 新しいサーバー用の開始ハンドラーを生成してロビーコマンドへ接続します。
     *
     * <p>停止通知を受けずに別サーバーを初期化することは想定外のため、二重初期化を
     * 明示的に拒否します。</p>
     */
    private static synchronized void onServerStarted(MinecraftServer server) {
        if (boundServer != null || installedHandler != null) {
            throw new IllegalStateException(
                    "GAME-001開始ライフサイクルは既に別のサーバーへ接続されています"
            );
        }
        FabricSharedSurvivalStartHandler handler =
                SharedSurvivalStartBootstrap.install(
                        server,
                        new FabricNewGameRuntimeStarter(server)
                );
        boundServer = server;
        installedHandler = handler;
    }

    /**
     * 接続中の同一サーバーが停止するときだけ、開始ハンドラーとサーバー参照を破棄します。
     */
    private static synchronized void onServerStopping(MinecraftServer server) {
        if (boundServer != server || installedHandler == null) {
            return;
        }
        FabricLobbyCommandRegistrar.clearStartRequestHandler(installedHandler);
        EventWorldBorderSettings.clear(server);
        installedHandler = null;
        boundServer = null;
    }
}
