package io.github.tontonsuifu.minecraftsuifuevent.fabric;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory.SharedInventoryEventRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.completion.SharedSurvivalCompletionBootstrap;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.lobby.FabricLobbyCommandRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.FabricRecoveryRegistrar;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery.SharedSurvivalRecoveryBootstrap;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.start.SharedSurvivalStartLifecycleBootstrap;
import net.fabricmc.api.ModInitializer;

/**
 * Minecraft Suifu Event MODの起動地点。
 *
 * <p>常設して安全なイベントフックと復旧基盤だけを登録します。
 * 試合固有の共有正本はactivation成功時に接続し、開始前や復旧待機中の
 * プレイヤー操作を誤って共有しない構成です。</p>
 */
public final class MinecraftEventMod implements ModInitializer {

    @Override
    public void onInitialize() {
        // 試合ランタイムが未設定の間はno-opなので、MOD起動時に常時登録して安全に待機できる。
        SharedInventoryEventRegistrar.register();
        FabricLobbyCommandRegistrar.register();
        FabricRecoveryRegistrar.register();
        // 復旧制御の後に登録し、チェックポイント読込後の同じ起動イベントで
        // GAME-001固有ランタイムを接続します。
        SharedSurvivalRecoveryBootstrap.register();
        // 復旧ランタイムを先に接続してから、新規開始ハンドラーを接続します。
        SharedSurvivalStartLifecycleBootstrap.register();
        // 脱出・時間切れ・終了保存・次試合リセットを最後に結線します。
        SharedSurvivalCompletionBootstrap.register();
    }
}
