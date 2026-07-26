package io.github.tontonsuifu.minecraftsuifuevent.core.persistence;

/**
 * チェックポイント読み込み結果の状態です。
 */
public enum CheckpointLoadStatus {
    /** primaryとbackupのどちらも存在しません。 */
    EMPTY,
    /** 検証済みのチェックポイントを読み込みました。 */
    LOADED,
    /** ファイルは存在しますが、有効なチェックポイントがありません。 */
    CORRUPTED
}
