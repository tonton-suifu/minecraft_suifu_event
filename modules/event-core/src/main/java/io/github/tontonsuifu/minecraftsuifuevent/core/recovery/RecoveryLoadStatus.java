package io.github.tontonsuifu.minecraftsuifuevent.core.recovery;

/**
 * 起動時の復旧判定です。
 */
public enum RecoveryLoadStatus {
    /** 保存データがなく、通常の待機状態から開始できます。 */
    EMPTY,
    /** 復元に成功し、管理者による再開操作を待つ状態です。 */
    RECOVERING,
    /** 保存データを信用できないため、復旧を停止する状態です。 */
    CORRUPTED
}
