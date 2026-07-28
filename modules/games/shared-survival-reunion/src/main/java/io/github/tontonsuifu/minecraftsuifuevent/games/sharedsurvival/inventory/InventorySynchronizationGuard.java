package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

/**
 * 正本snapshotをプレイヤーへ反映している最中のイベント再入を検出するガードです。
 *
 * <p>Fabric層は {@link #tryEnter()} が空なら、そのイベントを正本反映に伴う
 * フィードバックとして無視できます。状態はスレッド単位なので、サーバースレッド以外の
 * テストや将来の処理でも相互干渉しません。</p>
 */
public final class InventorySynchronizationGuard {
    private final ThreadLocal<Boolean> active = ThreadLocal.withInitial(() -> false);

    /**
     * 同期区間への進入を試みます。再入時は空の結果を返します。
     */
    public EnterResult tryEnter() {
        if (active.get()) {
            return EnterResult.rejected();
        }
        active.set(true);
        return EnterResult.entered(() -> {
            active.remove();
        });
    }

    /** 現在のスレッドが正本反映中か返します。 */
    public boolean isActive() {
        return active.get();
    }

    /** try-with-resourcesで確実に解除できる進入結果です。 */
    public static final class EnterResult implements AutoCloseable {
        private final boolean entered;
        private final Runnable closeAction;
        private boolean closed;

        private EnterResult(boolean entered, Runnable closeAction) {
            this.entered = entered;
            this.closeAction = closeAction;
        }

        private static EnterResult entered(Runnable closeAction) {
            return new EnterResult(true, closeAction);
        }

        private static EnterResult rejected() {
            return new EnterResult(false, () -> {
            });
        }

        public boolean entered() {
            return entered;
        }

        @Override
        public void close() {
            if (!closed) {
                closeAction.run();
                closed = true;
            }
        }
    }
}
