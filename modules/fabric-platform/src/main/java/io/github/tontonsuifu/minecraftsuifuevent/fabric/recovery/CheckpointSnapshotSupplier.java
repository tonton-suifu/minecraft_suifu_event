package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSession;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimer;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;

/**
 * 現在のゲーム正本から、不変な保存用スナップショットを組み立てるポートです。
 *
 * <p>呼び出し時のタイマーは一時停止済みです。実装は
 * {@link GameTimer#checkpoint()}を使い、参加者・所属・共有在庫・共有体力・
 * 脱出順位・死亡待ちを同じ時点の値として取り込んでください。</p>
 *
 * @param <T> 共有在庫のスロット値
 */
@FunctionalInterface
public interface CheckpointSnapshotSupplier<T> {
    SharedSurvivalCheckpoint<T> capture(GameSession session, GameTimer pausedTimer)
            throws Exception;
}
