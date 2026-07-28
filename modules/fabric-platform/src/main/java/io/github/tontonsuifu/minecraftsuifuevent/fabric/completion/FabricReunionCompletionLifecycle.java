package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import java.util.Objects;

/**
 * 再接続した脱出済み参加者をスペクテイターへ戻すFabricイベント接続です。
 */
public final class FabricReunionCompletionLifecycle {
    private FabricReunionCompletionLifecycle() {
    }

    /** MOD初期化中に一度だけ呼び出します。 */
    public static void register(ReunionCompletionCoordinator coordinator) {
        Objects.requireNonNull(coordinator, "coordinator");
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                coordinator.restorePlayerOnJoin(server, handler.player));
    }
}
