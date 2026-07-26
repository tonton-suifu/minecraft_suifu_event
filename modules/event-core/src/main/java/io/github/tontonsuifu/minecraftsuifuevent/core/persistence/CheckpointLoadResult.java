package io.github.tontonsuifu.minecraftsuifuevent.core.persistence;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * チェックポイントの読み込み結果です。
 *
 * <p>payloadは呼び出し元による変更が保存済み状態へ波及しないよう、防御的にコピーします。</p>
 */
public final class CheckpointLoadResult {
    private final CheckpointLoadStatus status;
    private final long generation;
    private final byte[] payload;
    private final CheckpointSource source;

    private CheckpointLoadResult(
            CheckpointLoadStatus status,
            long generation,
            byte[] payload,
            CheckpointSource source
    ) {
        this.status = Objects.requireNonNull(status, "status");
        this.generation = generation;
        this.payload = payload == null ? null : Arrays.copyOf(payload, payload.length);
        this.source = source;
    }

    static CheckpointLoadResult empty() {
        return new CheckpointLoadResult(CheckpointLoadStatus.EMPTY, -1L, null, null);
    }

    static CheckpointLoadResult corrupted() {
        return new CheckpointLoadResult(CheckpointLoadStatus.CORRUPTED, -1L, null, null);
    }

    static CheckpointLoadResult loaded(long generation, byte[] payload, CheckpointSource source) {
        return new CheckpointLoadResult(
                CheckpointLoadStatus.LOADED,
                generation,
                Objects.requireNonNull(payload, "payload"),
                Objects.requireNonNull(source, "source")
        );
    }

    public CheckpointLoadStatus status() {
        return status;
    }

    public OptionalLong generation() {
        return status == CheckpointLoadStatus.LOADED
                ? OptionalLong.of(generation)
                : OptionalLong.empty();
    }

    public byte[] payload() {
        if (status != CheckpointLoadStatus.LOADED) {
            throw new IllegalStateException("読み込み済み状態ではありません: " + status);
        }
        return Arrays.copyOf(payload, payload.length);
    }

    public Optional<CheckpointSource> source() {
        return Optional.ofNullable(source);
    }
}
