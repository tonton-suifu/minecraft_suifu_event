package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.FabricRecoveryRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.InitializedSharedSurvivalGame;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;

import java.time.Duration;
import java.util.Objects;

/**
 * 新規試合の初期状態を復旧コントローラーへ接続するFabric実装です。
 *
 * <p>開始要求は必ずMinecraftサーバーのメインスレッドで処理し、
 * 初回チェックポイントの永続化と実行時ランタイムの起動を同じ復旧経路へ委譲します。</p>
 */
public final class FabricNewGameRuntimeStarter implements NewGameRuntimeStarter {
    /** GAME-001で使用する制限時間です。 */
    public static final Duration DEFAULT_DURATION = Duration.ofMinutes(90);

    private final MinecraftServer server;
    private final NewGameCheckpointFactory<ItemStack> checkpointFactory;

    /**
     * Minecraftサーバーに接続した開始器を生成します。
     *
     * @param server 開始対象のMinecraftサーバー
     */
    public FabricNewGameRuntimeStarter(MinecraftServer server) {
        this(
                server,
                new NewGameCheckpointFactory<>(
                        DEFAULT_DURATION,
                        GameSessionId::create,
                        ItemStack::copy
                )
        );
    }

    FabricNewGameRuntimeStarter(
            MinecraftServer server,
            NewGameCheckpointFactory<ItemStack> checkpointFactory
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.checkpointFactory = Objects.requireNonNull(
                checkpointFactory,
                "checkpointFactory"
        );
    }

    @Override
    public NewGameRuntimeStartResult start(InitializedSharedSurvivalGame<ItemStack> game) {
        requireMainThread();
        SharedSurvivalCheckpoint<ItemStack> checkpoint = checkpointFactory.create(game);
        return FabricRecoveryRegistrar.startNewGame(server, checkpoint);
    }

    private void requireMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "新規試合の開始はサーバーのメインスレッドで実行してください"
            );
        }
    }
}
