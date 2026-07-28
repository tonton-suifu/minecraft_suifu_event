package io.github.tontonsuifu.minecraftsuifuevent.core.persistence;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * FabricやMinecraftの型に依存しない、原子的なチェックポイントファイルストアです。
 *
 * <p>呼び出し側がシリアライズしたbyte配列を、世代番号とSHA-256を付けて保存します。
 * 同じprimaryパスを使うストアはJVM内で書き込みロックを共有し、世代番号を単調増加させます。</p>
 */
public final class AtomicCheckpointStore {
    /** 不正な巨大確保を避けるためのpayload上限です。 */
    public static final int MAX_PAYLOAD_LENGTH = 16 * 1024 * 1024;

    private static final byte[] MAGIC = {
            'M', 'S', 'E', 'V', 'C', 'P', '0', '1'
    };
    private static final int ENVELOPE_VERSION = 1;
    private static final int CHECKSUM_LENGTH = 32;
    private static final int HEADER_LENGTH =
            MAGIC.length + Integer.BYTES + Long.BYTES + Integer.BYTES + CHECKSUM_LENGTH;
    private static final ConcurrentHashMap<Path, ReentrantLock> WRITER_LOCKS =
            new ConcurrentHashMap<>();

    private final Path primaryPath;
    private final Path backupPath;
    private final Path primaryTempPath;
    private final Path backupTempPath;
    private final ReentrantLock writerLock;
    private final DeleteOperation deleteOperation;

    public AtomicCheckpointStore(Path primaryPath) {
        this(primaryPath, Files::deleteIfExists);
    }

    AtomicCheckpointStore(Path primaryPath, DeleteOperation deleteOperation) {
        Objects.requireNonNull(primaryPath, "primaryPath");
        this.primaryPath = primaryPath.toAbsolutePath().normalize();
        Path fileName = this.primaryPath.getFileName();
        if (fileName == null) {
            throw new IllegalArgumentException("primaryPathにはファイル名が必要です");
        }
        this.backupPath = this.primaryPath.resolveSibling(fileName + ".bak");
        this.primaryTempPath = this.primaryPath.resolveSibling(fileName + ".tmp");
        this.backupTempPath = this.primaryPath.resolveSibling(fileName + ".bak.tmp");
        this.writerLock = WRITER_LOCKS.computeIfAbsent(this.primaryPath, ignored -> new ReentrantLock());
        this.deleteOperation = Objects.requireNonNull(deleteOperation, "deleteOperation");
    }

    /**
     * primaryとbackupを検証し、有効なうち最も新しい世代を読み込みます。
     */
    public CheckpointLoadResult load() throws IOException {
        // save途中の世代組み換えを観測しないよう、読み込みも同じロックへ参加させます。
        writerLock.lock();
        try {
            return loadUnlocked();
        } finally {
            writerLock.unlock();
        }
    }

    /**
     * payloadを次の世代として保存します。
     *
     * <p>既存ファイルがあるのに全て破損している場合、事故調査に必要な証拠を
     * 空状態として上書きしないためIOExceptionを送出します。</p>
     */
    public CheckpointSaveResult save(byte[] payload) throws IOException {
        Objects.requireNonNull(payload, "payload");
        if (payload.length > MAX_PAYLOAD_LENGTH) {
            throw new IllegalArgumentException(
                    "payloadが上限を超えています: " + payload.length + " > " + MAX_PAYLOAD_LENGTH
            );
        }
        byte[] payloadCopy = Arrays.copyOf(payload, payload.length);

        writerLock.lock();
        try {
            CheckpointLoadResult current = loadUnlocked();
            if (current.status() == CheckpointLoadStatus.CORRUPTED) {
                throw new IOException("既存チェックポイントが破損しているため上書きできません");
            }
            long generation = nextGeneration(current);
            return saveUnlocked(payloadCopy, generation);
        } finally {
            writerLock.unlock();
        }
    }

    /**
     * 次ラウンド開始のため、管理対象のチェックポイントファイルだけを削除します。
     *
     * <p>一時ファイル、古いbackup、最新primaryの順でfail-fastに削除します。
     * 途中で失敗しても最新primaryを可能な限り残し、古いACTIVE backupだけが
     * 復旧対象になる状態を作りません。</p>
     */
    public void clear() throws IOException {
        writerLock.lock();
        try {
            deleteOrThrow(primaryTempPath);
            deleteOrThrow(backupTempPath);
            deleteOrThrow(backupPath);
            deleteOrThrow(primaryPath);
        } finally {
            writerLock.unlock();
        }
    }

    private void deleteOrThrow(Path path) throws IOException {
        try {
            deleteOperation.deleteIfExists(path);
        } catch (IOException exception) {
            throw new IOException(
                    "チェックポイントの削除に失敗しました: " + path,
                    exception
            );
        }
    }

    private CheckpointSaveResult saveUnlocked(byte[] payload, long generation) throws IOException {
        Path directory = primaryPath.getParent();
        if (directory == null) {
            throw new IOException("保存先ディレクトリを解決できません: " + primaryPath);
        }
        Files.createDirectories(directory);

        Path primaryTemp = prepareTemp(primaryTempPath);
        Path backupTemp = null;
        boolean allMovesAtomic = true;
        try {
            writeAndForce(primaryTemp, generation, payload);

            Optional<ValidatedEnvelope> oldPrimary = readValidated(primaryPath);
            if (oldPrimary.isPresent()) {
                backupTemp = prepareTemp(backupTempPath);
                // 検証済み内容を再エンコードし、破損primaryをbackupへ昇格させないようにします。
                ValidatedEnvelope old = oldPrimary.get();
                writeAndForce(backupTemp, old.generation(), old.payload());
                allMovesAtomic &= moveReplacing(backupTemp, backupPath);
                backupTemp = null;
            }

            allMovesAtomic &= moveReplacing(primaryTemp, primaryPath);
            primaryTemp = null;
            return new CheckpointSaveResult(generation, allMovesAtomic);
        } finally {
            if (primaryTemp != null) {
                Files.deleteIfExists(primaryTemp);
            }
            if (backupTemp != null) {
                Files.deleteIfExists(backupTemp);
            }
        }
    }

    private static Path prepareTemp(Path path) throws IOException {
        Files.deleteIfExists(path);
        return Files.createFile(path);
    }

    private CheckpointLoadResult loadUnlocked() throws IOException {
        boolean primaryExists = Files.exists(primaryPath);
        boolean backupExists = Files.exists(backupPath);
        if (!primaryExists && !backupExists) {
            return CheckpointLoadResult.empty();
        }

        Optional<ValidatedEnvelope> primary = readValidated(primaryPath);
        Optional<ValidatedEnvelope> backup = readValidated(backupPath);
        if (primary.isEmpty() && backup.isEmpty()) {
            return CheckpointLoadResult.corrupted();
        }
        if (primary.isPresent() && backup.isPresent()) {
            ValidatedEnvelope primaryValue = primary.get();
            ValidatedEnvelope backupValue = backup.get();
            // 同世代なら正本であるprimaryを優先します。
            if (primaryValue.generation() >= backupValue.generation()) {
                return primaryValue.toLoadResult(CheckpointSource.PRIMARY);
            }
            return backupValue.toLoadResult(CheckpointSource.BACKUP);
        }
        return primary
                .map(value -> value.toLoadResult(CheckpointSource.PRIMARY))
                .orElseGet(() -> backup.orElseThrow().toLoadResult(CheckpointSource.BACKUP));
    }

    private Optional<ValidatedEnvelope> readValidated(Path path) throws IOException {
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            return Optional.empty();
        }

        long fileSize;
        try {
            fileSize = Files.size(path);
        } catch (IOException exception) {
            return Optional.empty();
        }
        if (fileSize < HEADER_LENGTH || fileSize > (long) HEADER_LENGTH + MAX_PAYLOAD_LENGTH) {
            return Optional.empty();
        }

        try (DataInputStream input = new DataInputStream(
                new BufferedInputStream(Files.newInputStream(path)))) {
            byte[] magic = input.readNBytes(MAGIC.length);
            if (!Arrays.equals(MAGIC, magic)) {
                return Optional.empty();
            }
            int version = input.readInt();
            long generation = input.readLong();
            int payloadLength = input.readInt();
            if (version != ENVELOPE_VERSION
                    || generation < 0L
                    || payloadLength < 0
                    || payloadLength > MAX_PAYLOAD_LENGTH
                    || fileSize != (long) HEADER_LENGTH + payloadLength) {
                return Optional.empty();
            }
            byte[] expectedChecksum = input.readNBytes(CHECKSUM_LENGTH);
            byte[] payload = input.readNBytes(payloadLength);
            if (expectedChecksum.length != CHECKSUM_LENGTH
                    || payload.length != payloadLength
                    || input.read() != -1
                    || !MessageDigest.isEqual(expectedChecksum, sha256(payload))) {
                return Optional.empty();
            }
            return Optional.of(new ValidatedEnvelope(generation, payload));
        } catch (EOFException exception) {
            return Optional.empty();
        } catch (IOException exception) {
            // 読めないファイルも「有効ではない」と判定し、もう一方の候補を試します。
            return Optional.empty();
        }
    }

    private static void writeAndForce(Path path, long generation, byte[] payload) throws IOException {
        // Windowsではmove前にストリームとチャネルを必ず閉じます。
        try (FileChannel channel = FileChannel.open(
                path,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING
        );
             DataOutputStream output = new DataOutputStream(
                     new BufferedOutputStream(java.nio.channels.Channels.newOutputStream(channel)))) {
            output.write(MAGIC);
            output.writeInt(ENVELOPE_VERSION);
            output.writeLong(generation);
            output.writeInt(payload.length);
            output.write(sha256(payload));
            output.write(payload);
            output.flush();
            channel.force(true);
        }
    }

    private static boolean moveReplacing(Path source, Path target) throws IOException {
        try {
            Files.move(
                    source,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );
            return true;
        } catch (AtomicMoveNotSupportedException exception) {
            // 明示的fallback。呼び出し側へfalseを返し、運用ログで警告可能にします。
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
            return false;
        }
    }

    private static long nextGeneration(CheckpointLoadResult current) throws IOException {
        if (current.status() == CheckpointLoadStatus.EMPTY) {
            return 0L;
        }
        long generation = current.generation().orElseThrow();
        if (generation == Long.MAX_VALUE) {
            throw new IOException("generationが上限に達しました");
        }
        return generation + 1L;
    }

    private static byte[] sha256(byte[] payload) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(payload);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Java 21必須のSHA-256が利用できません", exception);
        }
    }

    private record ValidatedEnvelope(long generation, byte[] payload) {
        private ValidatedEnvelope {
            payload = Arrays.copyOf(payload, payload.length);
        }

        @Override
        public byte[] payload() {
            return Arrays.copyOf(payload, payload.length);
        }

        CheckpointLoadResult toLoadResult(CheckpointSource source) {
            return CheckpointLoadResult.loaded(generation, payload, source);
        }
    }

    @FunctionalInterface
    interface DeleteOperation {
        boolean deleteIfExists(Path path) throws IOException;
    }
}
