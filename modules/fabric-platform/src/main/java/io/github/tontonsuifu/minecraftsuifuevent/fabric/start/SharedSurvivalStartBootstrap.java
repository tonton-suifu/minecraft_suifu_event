package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby.FabricLobbyCommandRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.RandomSafeSpawnLocator;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn.SpawnSearchConfig;
import net.minecraft.server.MinecraftServer;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalEventConfig;

import java.util.Objects;
import java.util.Optional;
import java.util.Random;

/**
 * 新規試合開始ハンドラーを既存の/event startコマンドへ接続する入口です。
 */
public final class SharedSurvivalStartBootstrap {
    private SharedSurvivalStartBootstrap() {
    }

    /**
     * サーバー起動後、90分タイマー側のstarterと開始処理を接続します。
     *
     * @return 登録したハンドラー。統合テストや運用監視でも同一個体を参照できます
     */
    public static FabricSharedSurvivalStartHandler install(
            MinecraftServer server,
            NewGameRuntimeStarter runtimeStarter
    ) {
        Objects.requireNonNull(server, "server");
        SharedSurvivalEventConfig eventConfig =
                SharedSurvivalEventConfig.defaults();
        FabricSharedSurvivalStartHandler handler =
                new FabricSharedSurvivalStartHandler(
                        server,
                        new RandomSafeSpawnLocator(
                                (player, groupId, transactionId) ->
                                        Optional.ofNullable(server.getOverworld()),
                                eventConfig.spawnSearchConfig(),
                                new Random()
                        ),
                        Objects.requireNonNull(runtimeStarter, "runtimeStarter"),
                        new Random(),
                        eventConfig
                );
        FabricLobbyCommandRegistrar.installStartRequestHandler(handler);
        return handler;
    }
}
