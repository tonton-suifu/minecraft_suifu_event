package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupDeathDirective;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.PendingDeathDirective;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * グループ死亡後のMinecraft固有処理を、共有体力の同期処理から分離する境界です。
 *
 * <p>他メンバーの強制死亡、全員のリスポーン、安全なランダム地点への再配置は
 * 後続実装でこの境界の実装として提供します。呼び出し側は、処理に成功するまで
 * 純Java正本の保留状態を完了扱いにしてはいけません。</p>
 */
public interface GroupDeathHandler {

    /**
     * オンラインメンバーを含む、新たなグループ死亡指示を処理します。
     *
     * <p>{@link GroupDeathDirective#sourcePlayerId()} は既に死亡が確定しているため、
     * 再度killしてはいけません。</p>
     */
    void handleConfirmedDeath(GroupDeathDirective directive);

    /**
     * 再接続者に残っている死亡・再配置指示を処理します。
     */
    void handlePendingDeath(
            ServerPlayerEntity player,
            PendingDeathDirective directive
    );

    /**
     * onDeath の呼び出しスタックを抜けた後に、保留中の死亡・リスポーン・再配置を進めます。
     *
     * <p>Fabric の {@code END_SERVER_TICK} からサーバーメインスレッド上で呼び出してください。
     * 実装がキューを持たない場合は何もしません。</p>
     */
    default void processEndServerTick() {
        // キューを持たない実装との後方互換用no-op。
    }

    /**
     * kill・リスポーン・再配置機構をまだ接続しない技術検証用no-opです。
     */
    static GroupDeathHandler noOp() {
        return new GroupDeathHandler() {
            @Override
            public void handleConfirmedDeath(GroupDeathDirective directive) {
                // 後続の死亡実行アダプターが接続されるまで意図的に何もしない。
            }

            @Override
            public void handlePendingDeath(
                    ServerPlayerEntity player,
                    PendingDeathDirective directive
            ) {
                // 保留状態は純Java正本に残るため、失われることはない。
            }
        };
    }
}
