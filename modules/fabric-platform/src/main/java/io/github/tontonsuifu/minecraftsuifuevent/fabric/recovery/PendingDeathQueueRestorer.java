package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.death.QueuedGroupDeathHandler;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.GroupDeathHandler;

/**
 * 復元した共有体力の死亡待ちを、Fabric側の死亡処理キューへ再構築するポートです。
 *
 * <p>ランタイムのinstallより前に呼び出されます。実装は再試行可能でなければならず、
 * 例外を投げる場合は途中まで作ったキューを自ら破棄してください。成功時に返す
 * {@link Installation}は、activation失敗・試合停止・リセット時の破棄に使います。</p>
 */
@FunctionalInterface
public interface PendingDeathQueueRestorer {

    /**
     * {@link QueuedGroupDeathHandler}用の標準復旧処理を返します。
     *
     * <p>別実装のhandlerが渡された場合は、死亡待ちを黙って捨てずactivationを拒否します。</p>
     */
    static PendingDeathQueueRestorer queuedHandler() {
        return (context, deathHandler) -> {
            if (!(deathHandler instanceof QueuedGroupDeathHandler queued)) {
                throw new IllegalArgumentException(
                        "QueuedGroupDeathHandlerが必要です"
                );
            }
            queued.restorePendingDeaths(context);
            return queued::clearPendingDeaths;
        };
    }

    /**
     * 復元正本から死亡処理キューを再構築します。
     *
     * <p>全メンバーの接続は前提にしません。切断中メンバーは共有体力正本の
     * pendingを維持し、再接続時に処理できる状態へしてください。</p>
     *
     * @param context 復元したGAME-001正本
     * @param deathHandler activationへ注入された死亡処理
     * @return 後から必ず破棄できるインストール結果
     * @throws Exception 再構築できない場合
     */
    Installation rebuild(
            SharedSurvivalRuntimeContext context,
            GroupDeathHandler deathHandler
    ) throws Exception;

    /**
     * 再構築した死亡キューを破棄するハンドルです。
     */
    @FunctionalInterface
    interface Installation {
        /**
         * キューを破棄します。複数回呼ばれても安全でなければなりません。
         */
        void uninstall();

        static Installation noOp() {
            return () -> {
                // 復元対象の死亡待ちがない場合の明示的なno-op。
            };
        }
    }
}
