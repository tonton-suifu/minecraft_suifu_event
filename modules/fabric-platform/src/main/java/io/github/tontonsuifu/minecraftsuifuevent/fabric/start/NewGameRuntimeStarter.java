package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.start.InitializedSharedSurvivalGame;
import net.minecraft.item.ItemStack;

/**
 * 新規試合の正本を、90分タイマー・チェックポイント・実行時同期へ引き渡す境界です。
 *
 * <p>開始トランザクションはMinecraft上の初期配置までを担当し、このポートより後の
 * ランタイム所有権は呼び出し先へ移します。</p>
 */
@FunctionalInterface
public interface NewGameRuntimeStarter {

    /**
     * 初期化と整合性検証が完了した新規試合を開始します。
     *
     * @param game グループ、共有在庫、共有体力を同じ正本として保持する試合
     * @throws Exception ランタイム開始または初回保存に失敗した場合
     */
    NewGameRuntimeStartResult start(InitializedSharedSurvivalGame<ItemStack> game);
}
