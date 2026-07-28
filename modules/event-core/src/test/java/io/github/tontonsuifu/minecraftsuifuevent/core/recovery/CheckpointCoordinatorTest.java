package io.github.tontonsuifu.minecraftsuifuevent.core.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.AtomicCheckpointStore;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointSaveResult;
import io.github.tontonsuifu.minecraftsuifuevent.core.persistence.CheckpointSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckpointCoordinatorTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void 保存データがなければEMPTYを返す() throws IOException {
        try (CheckpointCoordinator<String> coordinator = coordinator(new StringCodec())) {
            RecoveryLoadResult<String> result = coordinator.loadForRecovery();

            assertEquals(RecoveryLoadStatus.EMPTY, result.status());
            assertTrue(result.checkpoint().isEmpty());
            assertTrue(result.generation().isEmpty());
            assertTrue(result.source().isEmpty());
            assertTrue(result.failureReason().isEmpty());
        }
    }

    @Test
    void 保存後はRECOVERINGとして復元する() throws IOException {
        try (CheckpointCoordinator<String> coordinator = coordinator(new StringCodec())) {
            CheckpointSaveResult saved = coordinator.save("残り時間89分");

            RecoveryLoadResult<String> result = coordinator.loadForRecovery();

            assertEquals(0L, saved.generation());
            assertEquals(RecoveryLoadStatus.RECOVERING, result.status());
            assertEquals("残り時間89分", result.checkpoint().orElseThrow());
            assertEquals(0L, result.generation().orElseThrow());
            assertEquals(CheckpointSource.PRIMARY, result.source().orElseThrow());
            assertTrue(result.failureReason().isEmpty());
        }
    }

    @Test
    void ファイル破損時はCORRUPTEDで復旧を停止する() throws IOException {
        try (CheckpointCoordinator<String> coordinator = coordinator(new StringCodec())) {
            coordinator.save("valid");
            Files.write(primaryPath(), new byte[]{1, 2, 3});

            RecoveryLoadResult<String> result = coordinator.loadForRecovery();

            assertEquals(RecoveryLoadStatus.CORRUPTED, result.status());
            assertTrue(result.checkpoint().isEmpty());
            assertTrue(result.failureReason().orElseThrow().contains("破損"));
        }
    }

    @Test
    void デコード失敗時はCORRUPTEDで復旧を停止する() throws IOException {
        try (CheckpointCoordinator<String> writer = coordinator(new StringCodec())) {
            writer.save("valid");
        }

        CheckpointCodec<String> brokenCodec = new CheckpointCodec<>() {
            @Override
            public byte[] encode(String checkpoint) {
                return new byte[]{0};
            }

            @Override
            public String decode(byte[] payload) throws IOException {
                throw new IOException("形式が不正です");
            }
        };
        try (CheckpointCoordinator<String> reader = coordinator(brokenCodec)) {
            RecoveryLoadResult<String> result = reader.loadForRecovery();

            assertEquals(RecoveryLoadStatus.CORRUPTED, result.status());
            assertTrue(result.checkpoint().isEmpty());
            assertTrue(result.failureReason().orElseThrow().contains("形式が不正です"));
        }
    }

    @Test
    void Codecとの境界でバイト配列を防御コピーする() throws IOException {
        byte[] encodedBuffer = {10, 20};
        byte[][] decodeInput = new byte[1][];
        CheckpointCodec<byte[]> codec = new CheckpointCodec<>() {
            @Override
            public byte[] encode(byte[] checkpoint) {
                return encodedBuffer;
            }

            @Override
            public byte[] decode(byte[] payload) {
                decodeInput[0] = payload;
                payload[0] = 99;
                return payload.clone();
            }
        };

        try (CheckpointCoordinator<byte[]> coordinator = coordinator(codec)) {
            coordinator.save(new byte[]{0});
            encodedBuffer[0] = 88;

            RecoveryLoadResult<byte[]> first = coordinator.loadForRecovery();
            assertArrayEquals(new byte[]{99, 20}, first.checkpoint().orElseThrow());
            decodeInput[0][1] = 77;

            RecoveryLoadResult<byte[]> second = coordinator.loadForRecovery();
            assertArrayEquals(new byte[]{99, 20}, second.checkpoint().orElseThrow());
        }
    }

    @Test
    void 破損理由の空文字を拒否する() {
        assertThrows(IllegalArgumentException.class, () -> RecoveryLoadResult.corrupted(" "));
    }

    @Test
    void 同時保存要求を直列化して世代を重複させない() throws Exception {
        try (CheckpointCoordinator<String> coordinator = coordinator(new StringCodec())) {
            ExecutorService executor = Executors.newFixedThreadPool(6);
            try {
                List<Callable<CheckpointSaveResult>> tasks = java.util.stream.IntStream.range(0, 12)
                        .mapToObj(index -> (Callable<CheckpointSaveResult>)
                                () -> coordinator.save("checkpoint-" + index))
                        .toList();
                List<Future<CheckpointSaveResult>> futures = executor.invokeAll(tasks);

                Set<Long> generations = new HashSet<>();
                for (Future<CheckpointSaveResult> future : futures) {
                    generations.add(future.get().generation());
                }
                assertEquals(12, generations.size());
                assertEquals(Set.of(0L, 1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L),
                        generations);
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test
    void close後は読み書きとflushを拒否する() throws IOException {
        CheckpointCoordinator<String> coordinator = coordinator(new StringCodec());
        coordinator.flush();
        assertFalse(coordinator.isClosed());

        coordinator.close();
        coordinator.close();

        assertTrue(coordinator.isClosed());
        assertThrows(IllegalStateException.class, coordinator::loadForRecovery);
        assertThrows(IllegalStateException.class, () -> coordinator.save("late"));
        assertThrows(IllegalStateException.class, coordinator::clear);
        assertThrows(IllegalStateException.class, coordinator::flush);
    }

    @Test
    void エンコード失敗は保存失敗として呼び出し元へ返す() {
        CheckpointCodec<String> brokenCodec = new CheckpointCodec<>() {
            @Override
            public byte[] encode(String checkpoint) throws IOException {
                throw new IOException("encode error");
            }

            @Override
            public String decode(byte[] payload) {
                return "";
            }
        };

        try (CheckpointCoordinator<String> coordinator = coordinator(brokenCodec)) {
            IOException exception = assertThrows(IOException.class, () -> coordinator.save("value"));
            assertEquals("encode error", exception.getMessage());
            assertFalse(Files.exists(primaryPath()));
        }
    }

    private <T> CheckpointCoordinator<T> coordinator(CheckpointCodec<T> codec) {
        return new CheckpointCoordinator<>(new AtomicCheckpointStore(primaryPath()), codec);
    }

    private Path primaryPath() {
        return temporaryDirectory.resolve("event.checkpoint");
    }

    private static final class StringCodec implements CheckpointCodec<String> {
        @Override
        public byte[] encode(String checkpoint) {
            return checkpoint.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public String decode(byte[] payload) {
            return new String(payload, StandardCharsets.UTF_8);
        }
    }
}
