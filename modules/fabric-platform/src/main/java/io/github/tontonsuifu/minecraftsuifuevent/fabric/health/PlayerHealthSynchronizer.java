package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSnapshot;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Minecraftプレイヤーの通常体力と共有体力正本を相互変換します。
 *
 * <p>操作するのは {@link ServerPlayerEntity#getHealth()} と
 * {@link ServerPlayerEntity#setHealth(float)} だけです。空腹度、吸収体力、
 * ポーション効果、酸素、炎上、凍結には触れません。</p>
 */
public final class PlayerHealthSynchronizer {

    /** バニラ処理後に確定した通常体力を読み取ります。 */
    public double readCurrentHealth(ServerPlayerEntity player) {
        return player.getHealth();
    }

    /**
     * 死亡処理中ではない共有体力をプレイヤーへ書き戻します。
     *
     * <p>最大体力を変更する効果は共有対象外です。バニラのsetHealthが各プレイヤーの
     * 現在の最大体力に従って丸める場合、その結果はそのプレイヤー固有の表示になります。</p>
     */
    public void applySnapshot(
            ServerPlayerEntity player,
            HealthSnapshot snapshot
    ) {
        if (snapshot.death().isPresent()) {
            throw new IllegalArgumentException("死亡処理中の体力は通常同期できません");
        }
        player.setHealth((float) snapshot.health());
    }
}
