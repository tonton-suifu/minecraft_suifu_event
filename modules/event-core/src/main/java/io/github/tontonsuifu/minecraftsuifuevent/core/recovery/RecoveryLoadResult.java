package io.github.tontonsuifu.minecraftsuifuevent.core.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointSource;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * 起動時の復旧結果です。
 *
 * <p>{@link RecoveryLoadStatus#RECOVERING} の場合だけ、復元した状態、世代番号、
 * 読み込み元を保持します。破損時は新規試合へ暗黙に切り替えず、理由を管理者向けログへ
 * 出力できるようにします。{@code T}は{@link CheckpointCodec}の契約どおり、不変な
 * スナップショットでなければなりません。</p>
 */
public final class RecoveryLoadResult<T> {
    private final RecoveryLoadStatus status;
    private final T checkpoint;
    private final long generation;
    private final CheckpointSource source;
    private final String failureReason;

    private RecoveryLoadResult(
            RecoveryLoadStatus status,
            T checkpoint,
            long generation,
            CheckpointSource source,
            String failureReason
    ) {
        this.status = Objects.requireNonNull(status, "status");
        this.checkpoint = checkpoint;
        this.generation = generation;
        this.source = source;
        this.failureReason = failureReason;
    }

    static <T> RecoveryLoadResult<T> empty() {
        return new RecoveryLoadResult<>(RecoveryLoadStatus.EMPTY, null, -1L, null, null);
    }

    static <T> RecoveryLoadResult<T> recovering(
            T checkpoint,
            long generation,
            CheckpointSource source
    ) {
        if (generation < 0L) {
            throw new IllegalArgumentException("generationは0以上である必要があります");
        }
        return new RecoveryLoadResult<>(
                RecoveryLoadStatus.RECOVERING,
                Objects.requireNonNull(checkpoint, "checkpoint"),
                generation,
                Objects.requireNonNull(source, "source"),
                null
        );
    }

    static <T> RecoveryLoadResult<T> corrupted(String failureReason) {
        Objects.requireNonNull(failureReason, "failureReason");
        if (failureReason.isBlank()) {
            throw new IllegalArgumentException("failureReasonは空にできません");
        }
        return new RecoveryLoadResult<>(
                RecoveryLoadStatus.CORRUPTED,
                null,
                -1L,
                null,
                failureReason
        );
    }

    public RecoveryLoadStatus status() {
        return status;
    }

    public Optional<T> checkpoint() {
        return Optional.ofNullable(checkpoint);
    }

    public OptionalLong generation() {
        return status == RecoveryLoadStatus.RECOVERING
                ? OptionalLong.of(generation)
                : OptionalLong.empty();
    }

    public Optional<CheckpointSource> source() {
        return Optional.ofNullable(source);
    }

    public Optional<String> failureReason() {
        return Optional.ofNullable(failureReason);
    }
}
