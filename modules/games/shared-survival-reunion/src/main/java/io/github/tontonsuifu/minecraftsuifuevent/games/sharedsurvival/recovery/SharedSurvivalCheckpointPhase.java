package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery;

/**
 * 永続化されたGAME-001の試合段階です。
 */
public enum SharedSurvivalCheckpointPhase {
    /** 開始済みで、再起動後に管理者の再開操作を待つ試合です。 */
    ACTIVE,
    /** 終了済みで、次ラウンド用のリセット操作を待つ試合です。 */
    FINISHED
}
