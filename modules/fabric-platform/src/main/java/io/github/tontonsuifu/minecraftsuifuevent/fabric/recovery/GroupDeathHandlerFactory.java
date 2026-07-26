package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;
import io.github.tontonsuifu.minecraftsuifuevent.fabric.health.GroupDeathHandler;

/**
 * 復元した正本群を使って、その試合専用の死亡処理を生成するFactoryです。
 *
 * <p>{@code QueuedGroupDeathHandler}は復元後のGroupHealthRegistryを必要とするため、
 * ブリッジ構築時ではなくactivation中に生成します。実装は生成時にグローバルな
 * イベント登録を行わず、例外を投げる場合は自身の途中処理を破棄してください。</p>
 */
@FunctionalInterface
public interface GroupDeathHandlerFactory {

    /**
     * 指定コンテキストと同じ共有体力正本を使う死亡処理を生成します。
     *
     * @param context 復元したGAME-001正本
     * @return この試合専用の死亡処理
     * @throws Exception 生成できない場合
     */
    GroupDeathHandler create(SharedSurvivalRuntimeContext context) throws Exception;
}
