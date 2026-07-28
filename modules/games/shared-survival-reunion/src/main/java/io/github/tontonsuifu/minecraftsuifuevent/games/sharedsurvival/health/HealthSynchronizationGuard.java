package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

/**
 * 共有体力をプレイヤーへ反映したことで発生する体力イベントの再入を防ぎます。
 */
public final class HealthSynchronizationGuard {
    private final ThreadLocal<Boolean> active = ThreadLocal.withInitial(() -> false);

    /** 未進入ならガードへ入り、try-with-resourcesで確実に解除できる結果を返します。 */
    public EnterResult tryEnter() {
        if (active.get()) {
            return EnterResult.rejected();
        }
        active.set(true);
        return EnterResult.entered(active::remove);
    }

    public boolean isActive() {
        return active.get();
    }

    /** ガードへの進入結果です。closeは複数回呼んでも安全です。 */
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
            return new EnterResult(false, () -> { });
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
