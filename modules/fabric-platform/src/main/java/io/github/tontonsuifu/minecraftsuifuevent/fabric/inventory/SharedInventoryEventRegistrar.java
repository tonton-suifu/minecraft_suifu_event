package io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.SharedHealthRuntime;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

/**
 * Mixinだけでは捕捉できない在庫変化と、再接続時の復元をFabricイベントへ登録します。
 */
public final class SharedInventoryEventRegistrar {
    private SharedInventoryEventRegistrar() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            SharedInventoryRuntime.detectFallbackChanges();
            SharedHealthRuntime.processEndServerTick();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                SharedInventoryRuntime.restoreOnJoin(handler.player));
    }
}
