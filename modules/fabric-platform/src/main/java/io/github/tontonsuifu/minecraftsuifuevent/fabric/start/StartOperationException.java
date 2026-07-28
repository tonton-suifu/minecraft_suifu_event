package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

/**
 * 新規試合開始中の失敗と、可能な範囲でのロールバック結果を管理者へ伝える例外です。
 */
public class StartOperationException extends Exception {

    public StartOperationException(String message) {
        super(message);
    }

    public StartOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
