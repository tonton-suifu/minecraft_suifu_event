package io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory;

import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Objects;
import java.util.UUID;

/**
 * MixinとFabricイベントから、現在の共有在庫コーディネーターへ接続する安全な窓口です。
 *
 * <p>試合準備前や復旧待機中など未インストールの期間は、すべてno-opになります。</p>
 */
public final class SharedInventoryRuntime {
    private static SharedInventoryCoordinator coordinator;

    private SharedInventoryRuntime() {
    }

    /** 試合の共有在庫処理を有効化します。 */
    public static void install(SharedInventoryCoordinator installedCoordinator) {
        coordinator = Objects.requireNonNull(installedCoordinator, "installedCoordinator");
    }

    /** 試合終了時などに共有在庫処理を無効化します。 */
    public static void uninstall() {
        coordinator = null;
    }

    /** スロット操作完了後の状態を正本へ確定します。 */
    public static void commitFromPlayer(ServerPlayerEntity player) {
        SharedInventoryCoordinator active = coordinator;
        if (active != null) {
            active.commitFromPlayer(player);
        }
    }

    /** テストやネットワーク再送で同一操作IDを渡すための接続点です。 */
    public static void commitFromPlayer(ServerPlayerEntity player, UUID operationId) {
        SharedInventoryCoordinator active = coordinator;
        if (active != null) {
            active.commitFromPlayer(player, operationId);
        }
    }

    /** 再接続した参加者へ共有正本を適用します。 */
    public static void restoreOnJoin(ServerPlayerEntity player) {
        SharedInventoryCoordinator active = coordinator;
        if (active != null) {
            active.restoreOnJoin(player);
        }
    }

    /** tick終端の保険同期を実行します。 */
    public static void detectFallbackChanges() {
        SharedInventoryCoordinator active = coordinator;
        if (active != null) {
            active.detectFallbackChanges();
        }
    }
}
