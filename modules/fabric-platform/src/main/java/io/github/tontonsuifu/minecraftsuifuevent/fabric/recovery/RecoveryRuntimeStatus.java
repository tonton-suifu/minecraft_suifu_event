package io.github.tontonsuifu.minecraftsuifuevent.fabric.recovery;

/**
 * Fabricサーバー上で保持するGAME-001の復旧状態です。
 */
public enum RecoveryRuntimeStatus {
    /** チェックポイントが存在せず、復旧対象がありません。 */
    EMPTY,
    /** 管理者の明示的な再開操作を待っています。 */
    RECOVERING,
    /** チェックポイントを信用できないため、安全側で停止しています。 */
    CORRUPTED,
    /** 復旧処理が完了し、試合が進行しています。 */
    RUNNING,
    /** 試合終了を永続化済みで、次ラウンド用のリセットを待っています。 */
    FINISHED
}
