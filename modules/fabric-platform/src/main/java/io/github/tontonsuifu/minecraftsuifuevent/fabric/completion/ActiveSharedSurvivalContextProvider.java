package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

import io.github.tontonsuifu.minecraftsuifuevent.fabric.game.SharedSurvivalRuntimeContext;

import java.util.Optional;

/**
 * 現在稼働中のGAME-001正本を完了処理へ提供します。
 *
 * <p>復旧ブリッジそのものへ完了処理を依存させないための境界です。</p>
 */
@FunctionalInterface
public interface ActiveSharedSurvivalContextProvider {

    Optional<SharedSurvivalRuntimeContext> current();
}
