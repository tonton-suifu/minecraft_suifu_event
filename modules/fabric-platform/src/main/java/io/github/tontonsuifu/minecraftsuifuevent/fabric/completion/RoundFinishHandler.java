package io.github.tontonsuifu.minecraftsuifuevent.fabric.completion;

/**
 * ラウンド終了後のタイマー停止・保存などを呼び出すポートです。
 *
 * <p>完了判定と試合全体の終了処理を分離し、別企画でも終了処理を交換できるようにします。</p>
 */
public interface RoundFinishHandler {

    /**
     * 全グループ脱出による終了を保存します。
     *
     * @return 終了状態を永続化できた場合はtrue
     */
    boolean finishAllEscaped(long tick);

    /**
     * 制限時間到達による終了を保存します。
     *
     * @return 終了状態を永続化できた場合はtrue
     */
    boolean finishByTimeLimit(long tick);
}
