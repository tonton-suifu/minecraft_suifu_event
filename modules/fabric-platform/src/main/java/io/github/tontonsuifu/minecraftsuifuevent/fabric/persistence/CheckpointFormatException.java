package io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence;

/**
 * チェックポイントのNBT形式が不正、または対応していない場合に送出します。
 *
 * <p>破損データを空の試合として扱わないため、復旧処理はこの例外を管理者へ通知して停止します。</p>
 */
public final class CheckpointFormatException extends IllegalArgumentException {

    public CheckpointFormatException(String message) {
        super(message);
    }

    public CheckpointFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
