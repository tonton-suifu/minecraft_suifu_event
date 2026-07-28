package io.github.tontonsuifu.minecraftsuifuevent.core.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.AtomicCheckpointStore;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointLoadResult;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointLoadStatus;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointSaveResult;

import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/**
 * ゲーム状態の変換と原子的なファイル保存を結び付ける復旧調整役です。
 *
 * <p>公開操作を同期化しているため、複数スレッドから保存要求が届いても順番に処理します。
 * {@link AtomicCheckpointStore} が保存完了時にファイルを同期するため、同期版である本クラスの
 * {@link #flush()} は未処理要求がないことを確認する境界として提供します。
 * {@code T}には{@link CheckpointCodec}の契約に従う不変スナップショットを使用します。</p>
 *
 * @param <T> チェックポイントとして保存するゲーム状態の型
 */
public final class CheckpointCoordinator<T> implements AutoCloseable {
    private final AtomicCheckpointStore store;
    private final CheckpointCodec<T> codec;
    private boolean closed;

    public CheckpointCoordinator(AtomicCheckpointStore store, CheckpointCodec<T> codec) {
        this.store = Objects.requireNonNull(store, "store");
        this.codec = Objects.requireNonNull(codec, "codec");
    }

    /**
     * 保存データを検証し、復旧待機へ移行できる状態を返します。
     *
     * <p>エンベロープ破損とデコード失敗はいずれもCORRUPTEDです。呼び出し側は
     * 新規試合を開始せず、管理者の対応を待つ必要があります。</p>
     */
    public synchronized RecoveryLoadResult<T> loadForRecovery() throws IOException {
        ensureOpen();
        CheckpointLoadResult loaded = store.load();
        if (loaded.status() == CheckpointLoadStatus.EMPTY) {
            return RecoveryLoadResult.empty();
        }
        if (loaded.status() == CheckpointLoadStatus.CORRUPTED) {
            return RecoveryLoadResult.corrupted("チェックポイントファイルが破損しています");
        }

        byte[] payload = loaded.payload();
        try {
            // Codecが配列を変更しても、読み込み結果やストア内部へ影響しないコピーを渡します。
            T checkpoint = Objects.requireNonNull(
                    codec.decode(Arrays.copyOf(payload, payload.length)),
                    "codec.decodeの戻り値"
            );
            return RecoveryLoadResult.recovering(
                    checkpoint,
                    loaded.generation().orElseThrow(),
                    loaded.source().orElseThrow()
            );
        } catch (IOException | RuntimeException exception) {
            return RecoveryLoadResult.corrupted(
                    "チェックポイントのデコードに失敗しました: " + safeMessage(exception)
            );
        }
    }

    /**
     * 状態を直ちにエンコードし、原子的ストアへ同期保存します。
     *
     * @return 保存世代と原子的moveの成否
     */
    public synchronized CheckpointSaveResult save(T checkpoint) throws IOException {
        ensureOpen();
        Objects.requireNonNull(checkpoint, "checkpoint");
        byte[] encoded = Objects.requireNonNull(codec.encode(checkpoint), "codec.encodeの戻り値");
        // Codecが返した配列を後から変更しても、進行中の保存へ影響しないように分離します。
        return store.save(Arrays.copyOf(encoded, encoded.length));
    }

    /**
     * 次ラウンド開始前に永続化済みチェックポイントを削除します。
     *
     * @throws IllegalStateException コーディネーターが既に閉じられている場合
     * @throws IOException 管理対象ファイルの一部でも削除できなかった場合
     */
    public synchronized void clear() throws IOException {
        ensureOpen();
        store.clear();
    }

    /**
     * 同期保存方式では未処理要求が存在しないため、呼び出し時点の完了境界だけを保証します。
     */
    public synchronized void flush() {
        ensureOpen();
    }

    /**
     * 未処理要求がないことを確認し、以後の読み書きを拒否します。
     */
    @Override
    public synchronized void close() {
        if (!closed) {
            flush();
            closed = true;
        }
    }

    public synchronized boolean isClosed() {
        return closed;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("CheckpointCoordinatorは既に閉じられています");
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
