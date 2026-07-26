package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Objects;

/**
 * 常時ロードされるMixinから、試合中だけ存在する共有体力処理へ接続する窓口です。
 *
 * <p>試合開始前、終了後、復旧待機中などランタイム未設定時は安全なno-opです。</p>
 */
public final class SharedHealthRuntime {
    private static SharedHealthCoordinator coordinator;

    private SharedHealthRuntime() {
    }

    /** 試合ランタイムへ共有体力処理を接続し、オンライン参加者を同期します。 */
    public static void install(SharedHealthCoordinator installedCoordinator) {
        coordinator = Objects.requireNonNull(installedCoordinator, "installedCoordinator");
        installedCoordinator.synchronizeOnlinePlayers();
    }

    /** 試合終了・復旧待機入りなどで共有体力処理を無効化します。 */
    public static void uninstall() {
        coordinator = null;
    }

    /** バニラsetHealth完了後の確定値を通知します。 */
    public static void afterVanillaHealthChanged(ServerPlayerEntity player) {
        SharedHealthCoordinator active = coordinator;
        if (active != null) {
            active.afterVanillaHealthChanged(player);
        }
    }

    /** バニラonDeathへ到達した確定死亡を通知します。 */
    public static void afterDeathConfirmed(ServerPlayerEntity player) {
        SharedHealthCoordinator active = coordinator;
        if (active != null) {
            active.afterDeathConfirmed(player);
        }
    }

    /** 再接続参加者へ保留死亡または共有体力を復元します。 */
    public static void restoreOnJoin(ServerPlayerEntity player) {
        SharedHealthCoordinator active = coordinator;
        if (active != null) {
            active.restoreOnJoin(player);
        }
    }

    /** 有効な死亡handlerのtick終端キューを進めます。 */
    public static void processEndServerTick() {
        SharedHealthCoordinator active = coordinator;
        if (active != null) {
            active.processEndServerTick();
        }
    }
}
