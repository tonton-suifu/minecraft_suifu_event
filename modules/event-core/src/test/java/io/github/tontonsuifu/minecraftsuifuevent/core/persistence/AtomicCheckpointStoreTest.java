package io.github.tontonsuifu.minecraftsuifuevent.core.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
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

class AtomicCheckpointStoreTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void roundTripできる() throws IOException {
        AtomicCheckpointStore store = store();

        CheckpointSaveResult saved = store.save(new byte[]{1, 2, 3});
        CheckpointLoadResult loaded = store.load();

        assertEquals(0L, saved.generation());
        assertEquals(CheckpointLoadStatus.LOADED, loaded.status());
        assertEquals(0L, loaded.generation().orElseThrow());
        assertEquals(CheckpointSource.PRIMARY, loaded.source().orElseThrow());
        assertArrayEquals(new byte[]{1, 2, 3}, loaded.payload());
    }

    @Test
    void primary破損時はbackupから復元する() throws IOException {
        AtomicCheckpointStore store = store();
        store.save(new byte[]{10});
        store.save(new byte[]{20});
        Files.write(primary(), new byte[]{99, 98, 97});

        CheckpointLoadResult loaded = store.load();

        assertEquals(CheckpointLoadStatus.LOADED, loaded.status());
        assertEquals(CheckpointSource.BACKUP, loaded.source().orElseThrow());
        assertEquals(0L, loaded.generation().orElseThrow());
        assertArrayEquals(new byte[]{10}, loaded.payload());
    }

    @Test
    void checksum不一致を破損として扱う() throws IOException {
        AtomicCheckpointStore store = store();
        store.save(new byte[]{1, 2, 3});
        byte[] bytes = Files.readAllBytes(primary());
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(primary(), bytes);

        assertEquals(CheckpointLoadStatus.CORRUPTED, store.load().status());
    }

    @Test
    void truncatedファイルを破損として扱う() throws IOException {
        AtomicCheckpointStore store = store();
        store.save(new byte[]{1, 2, 3});
        byte[] bytes = Files.readAllBytes(primary());
        Files.write(primary(), Arrays.copyOf(bytes, bytes.length - 1));

        assertEquals(CheckpointLoadStatus.CORRUPTED, store.load().status());
    }

    @Test
    void payload上限超過を保存前に拒否する() {
        AtomicCheckpointStore store = store();
        byte[] oversized = new byte[AtomicCheckpointStore.MAX_PAYLOAD_LENGTH + 1];

        assertThrows(IllegalArgumentException.class, () -> store.save(oversized));
        assertFalse(Files.exists(primary()));
    }

    @Test
    void primaryとbackupのうち新しいgenerationを選ぶ() throws IOException {
        AtomicCheckpointStore store = store();
        store.save(new byte[]{1});
        store.save(new byte[]{2});
        byte[] newerPrimary = Files.readAllBytes(primary());
        byte[] olderBackup = Files.readAllBytes(backup());
        Files.write(primary(), olderBackup);
        Files.write(backup(), newerPrimary);

        CheckpointLoadResult loaded = store.load();

        assertEquals(1L, loaded.generation().orElseThrow());
        assertEquals(CheckpointSource.BACKUP, loaded.source().orElseThrow());
        assertArrayEquals(new byte[]{2}, loaded.payload());
    }

    @Test
    void payloadの入出力を防御コピーする() throws IOException {
        AtomicCheckpointStore store = store();
        byte[] source = {1, 2};
        store.save(source);
        source[0] = 9;

        CheckpointLoadResult loaded = store.load();
        byte[] firstRead = loaded.payload();
        firstRead[1] = 9;

        assertArrayEquals(new byte[]{1, 2}, loaded.payload());
        assertArrayEquals(new byte[]{1, 2}, store.load().payload());
    }

    @Test
    void ファイルがない状態と破損状態を区別する() throws IOException {
        AtomicCheckpointStore store = store();
        assertEquals(CheckpointLoadStatus.EMPTY, store.load().status());

        Files.write(primary(), new byte[]{1});
        assertEquals(CheckpointLoadStatus.CORRUPTED, store.load().status());
        assertThrows(IOException.class, () -> store.save(new byte[]{2}));
    }

    @Test
    void 複数インスタンスからの同時saveを直列化する() throws Exception {
        int saveCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<CheckpointSaveResult>> tasks = new ArrayList<>();
            for (int index = 0; index < saveCount; index++) {
                int payloadValue = index;
                tasks.add(() -> new AtomicCheckpointStore(primary())
                        .save(new byte[]{(byte) payloadValue}));
            }

            List<Future<CheckpointSaveResult>> futures = executor.invokeAll(tasks);
            Set<Long> generations = new HashSet<>();
            for (Future<CheckpointSaveResult> future : futures) {
                generations.add(future.get().generation());
            }

            assertEquals(saveCount, generations.size());
            for (long generation = 0; generation < saveCount; generation++) {
                assertTrue(generations.contains(generation));
            }
            assertEquals(saveCount - 1L, store().load().generation().orElseThrow());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clearはprimaryとbackupと一時ファイルだけを削除する() throws IOException {
        AtomicCheckpointStore store = store();
        store.save(new byte[]{1});
        store.save(new byte[]{2});
        Path primaryTemp = temporaryDirectory.resolve("game.checkpoint.tmp");
        Path backupTemp = temporaryDirectory.resolve("game.checkpoint.bak.tmp");
        Path unrelated = temporaryDirectory.resolve("keep.txt");
        Files.write(primaryTemp, new byte[]{3});
        Files.write(backupTemp, new byte[]{4});
        Files.write(unrelated, new byte[]{5});

        store.clear();

        assertFalse(Files.exists(primary()));
        assertFalse(Files.exists(backup()));
        assertFalse(Files.exists(primaryTemp));
        assertFalse(Files.exists(backupTemp));
        assertTrue(Files.exists(unrelated));
        assertEquals(CheckpointLoadStatus.EMPTY, store.load().status());
    }

    @Test
    void clearStopsBeforeCanonicalFilesWhenTempDeletionFails() throws IOException {
        AtomicCheckpointStore normal = store();
        normal.save(new byte[]{1});
        normal.save(new byte[]{2});
        Path primaryTemp = temporaryDirectory.resolve("game.checkpoint.tmp")
                .toAbsolutePath()
                .normalize();
        Files.write(primaryTemp, new byte[]{9});
        List<Path> attempted = new ArrayList<>();
        AtomicCheckpointStore failing = new AtomicCheckpointStore(
                primary(),
                path -> {
                    attempted.add(path);
                    if (path.equals(primaryTemp)) {
                        throw new IOException("injected temp failure");
                    }
                    return Files.deleteIfExists(path);
                }
        );

        assertThrows(IOException.class, failing::clear);

        assertEquals(List.of(primaryTemp), attempted);
        CheckpointLoadResult loaded = normal.load();
        assertEquals(CheckpointSource.PRIMARY, loaded.source().orElseThrow());
        assertArrayEquals(new byte[]{2}, loaded.payload());
    }

    @Test
    void clearKeepsNewestPrimaryWhenBackupDeletionFails() throws IOException {
        AtomicCheckpointStore normal = store();
        normal.save(new byte[]{1});
        normal.save(new byte[]{2});
        Path normalizedBackup = backup().toAbsolutePath().normalize();
        AtomicCheckpointStore failing = new AtomicCheckpointStore(
                primary(),
                path -> {
                    if (path.equals(normalizedBackup)) {
                        throw new IOException("injected backup failure");
                    }
                    return Files.deleteIfExists(path);
                }
        );

        assertThrows(IOException.class, failing::clear);

        assertTrue(Files.exists(primary()));
        assertTrue(Files.exists(backup()));
        CheckpointLoadResult loaded = normal.load();
        assertEquals(CheckpointSource.PRIMARY, loaded.source().orElseThrow());
        assertArrayEquals(new byte[]{2}, loaded.payload());
    }

    private AtomicCheckpointStore store() {
        return new AtomicCheckpointStore(primary());
    }

    private Path primary() {
        return temporaryDirectory.resolve("game.checkpoint");
    }

    private Path backup() {
        return temporaryDirectory.resolve("game.checkpoint.bak");
    }
}
