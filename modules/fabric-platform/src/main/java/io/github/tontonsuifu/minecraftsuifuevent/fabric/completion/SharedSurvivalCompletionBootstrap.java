package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import com.mojang.brigadier.Command;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby.FabricLobbyCommandRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.FabricRecoveryRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryCommandResult;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.RecoveryRuntimeStatus;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.SharedSurvivalRecoveryBootstrap;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * GAME-001の脱出、制限時間、終了保存、次試合リセットをFabricへ結線します。
 */
public final class SharedSurvivalCompletionBootstrap {
    private static final Logger LOGGER =
            LoggerFactory.getLogger("minecraft_suifu_event/completion");
    private static boolean registered;
    private static MinecraftServer boundServer;
    private static ReunionCompletionCoordinator coordinator;

    private SharedSurvivalCompletionBootstrap() {
    }

    /** MOD初期化中に一度だけコマンドとライフサイクルを登録します。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        coordinator = new ReunionCompletionCoordinator(
                SharedSurvivalRecoveryBootstrap::currentContext,
                new RecoveryRoundFinishHandler()
        );
        FabricReunionCompletionCommandRegistrar.register(coordinator);
        ServerLifecycleEvents.SERVER_STARTED.register(
                SharedSurvivalCompletionBootstrap::onServerStarted
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(
                SharedSurvivalCompletionBootstrap::onServerStopping
        );
        ServerTickEvents.END_SERVER_TICK.register(
                SharedSurvivalCompletionBootstrap::onEndServerTick
        );
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                onPlayerJoin(server, handler.player));
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) ->
                        dispatcher.register(CommandManager.literal("event")
                                .then(CommandManager.literal("reset")
                                        .requires(source ->
                                                source.hasPermissionLevel(2))
                                        .executes(context ->
                                                reset(context.getSource()))))
        );
    }

    private static synchronized void onServerStarted(MinecraftServer server) {
        if (boundServer != null) {
            throw new IllegalStateException(
                    "GAME-001完了ライフサイクルは既に別サーバーへ接続されています。"
            );
        }
        boundServer = server;
    }

    private static synchronized void onServerStopping(MinecraftServer server) {
        if (boundServer == server) {
            boundServer = null;
        }
    }

    private static synchronized void onEndServerTick(MinecraftServer server) {
        if (boundServer != server
                || FabricRecoveryRegistrar.currentStatus(server)
                .orElse(RecoveryRuntimeStatus.EMPTY)
                != RecoveryRuntimeStatus.RUNNING) {
            return;
        }
        FabricRecoveryRegistrar.tryFinishExpired(
                server,
                () -> coordinator.finishByTimeLimit(server).success()
        );
    }

    private static synchronized void onPlayerJoin(
            MinecraftServer server,
            net.minecraft.server.network.ServerPlayerEntity player
    ) {
        if (boundServer != server) {
            return;
        }
        Optional<SharedSurvivalRuntimeContext> active =
                SharedSurvivalRecoveryBootstrap.currentContext();
        if (active.isPresent()) {
            coordinator.restorePlayerOnJoin(server, player);
            return;
        }
        if (FabricRecoveryRegistrar.currentStatus(server)
                .filter(status -> status == RecoveryRuntimeStatus.FINISHED)
                .isEmpty()) {
            return;
        }
        FabricRecoveryRegistrar.currentRestoredState(server)
                .map(SharedSurvivalRuntimeContext::from)
                .ifPresent(context ->
                        coordinator.restoreFinishedPlayerOnJoin(
                                server,
                                player,
                                context
                        ));
    }

    private static synchronized int reset(ServerCommandSource source) {
        MinecraftServer server = source.getServer();
        if (boundServer != server) {
            source.sendError(Text.literal(
                    "GAME-001完了ライフサイクルが利用できません。"
            ));
            return 0;
        }
        RecoveryCommandResult result = RoundResetSequence.execute(
                () -> FabricRecoveryRegistrar.resetFinishedGame(server),
                () -> SharedSurvivalRecoveryBootstrap.resetRuntime(server),
                () -> coordinator.clearForReset(server),
                () -> FabricLobbyCommandRegistrar.resetLobby(server)
        );
        if (!result.success()) {
            source.sendError(Text.literal(result.message()));
            return 0;
        }
        source.sendFeedback(
                () -> Text.literal(
                        "終了済み試合をリセットしました。/event join から次試合を準備できます。"
                ),
                true
        );
        return Command.SINGLE_SUCCESS;
    }

    /** 終了正本の保存成功後だけruntimeを解除するアダプターです。 */
    private static final class RecoveryRoundFinishHandler
            implements RoundFinishHandler {
        @Override
        public boolean finishAllEscaped(long tick) {
            return finish();
        }

        @Override
        public boolean finishByTimeLimit(long tick) {
            return finish();
        }

        private boolean finish() {
            MinecraftServer server = boundServer;
            if (server == null) {
                return false;
            }
            RecoveryCommandResult result =
                    FabricRecoveryRegistrar.finishCurrentGame(server);
            if (!result.success()) {
                return false;
            }
            try {
                SharedSurvivalRecoveryBootstrap.deactivateFinishedRuntime(server);
            } catch (RuntimeException cleanupFailure) {
                // 終了チェックポイントは既に確定済みなので、解除失敗を終了保存失敗へ
                // 巻き戻さない。ブリッジは先に正本参照を外し、残る後始末も全て試行する。
                LOGGER.error(
                        "試合終了は保存済みですが、ランタイム解除の一部に失敗しました。",
                        cleanupFailure
                );
            }
            return true;
        }
    }
}
