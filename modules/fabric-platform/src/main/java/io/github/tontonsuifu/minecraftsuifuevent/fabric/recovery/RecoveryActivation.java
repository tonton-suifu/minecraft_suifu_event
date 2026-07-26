package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.RestoredSharedSurvivalState;

/**
 * 復元済み正本を実際のインベントリ・体力ランタイムへ接続するポートです。
 *
 * <p>実装は、途中で失敗した場合に外部状態を残さないか、再試行可能な状態へ戻してください。
 * この処理が正常終了するまで、セッションとタイマーは再開されません。</p>
 *
 * @param <T> 共有在庫のスロット値
 */
@FunctionalInterface
public interface RecoveryActivation<T> {
    void activate(RestoredSharedSurvivalState<T> state) throws Exception;
}
