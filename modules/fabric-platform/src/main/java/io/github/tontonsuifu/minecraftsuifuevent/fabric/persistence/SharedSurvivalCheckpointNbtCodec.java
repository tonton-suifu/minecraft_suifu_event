package io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.recovery.CheckpointCodec;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpointPhase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.RegistryWrapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * GAME-001の試合全体チェックポイントを非圧縮NBTへ変換します。
 *
 * <p>ItemStackのData Componentsを正しく扱うため、サーバー起動時に取得した
 * {@link RegistryWrapper.WrapperLookup} を明示的に注入します。読み込み時は各NBT型、
 * UUID重複、Durationの秒・nano、および末尾余剰を検証し、最後に
 * {@link SharedSurvivalCheckpoint} の横断整合性検証へ通します。</p>
 */
public final class SharedSurvivalCheckpointNbtCodec
        implements CheckpointCodec<SharedSurvivalCheckpoint<ItemStack>> {
    static final int FORMAT_VERSION = 2;
    static final int LEGACY_FORMAT_VERSION = 1;
    static final int MAX_PAYLOAD_BYTES = 16 * 1024 * 1024;

    private static final String FORMAT_VERSION_KEY = "formatVersion";
    private static final String PHASE_KEY = "phase";
    private static final String SESSION_ID_KEY = "sessionId";
    private static final String TIMER_KEY = "timer";
    private static final String DURATION_SECONDS_KEY = "durationSeconds";
    private static final String DURATION_NANOS_KEY = "durationNanos";
    private static final String REMAINING_SECONDS_KEY = "remainingSeconds";
    private static final String REMAINING_NANOS_KEY = "remainingNanos";
    private static final String EXPIRATION_NOTIFIED_KEY = "expirationNotified";
    private static final String PARTICIPANTS_KEY = "participants";
    private static final String PARTICIPANT_ID_KEY = "participantId";
    private static final String DISPLAY_NAME_KEY = "displayName";
    private static final String GROUPS_KEY = "groups";
    private static final String GROUP_ID_KEY = "groupId";
    private static final String MEMBERS_KEY = "members";
    private static final String MEMBER_ID_KEY = "memberId";
    private static final String INVENTORY_BLOB_KEY = "inventoryBlob";
    private static final String HEALTH_KEY = "health";
    private static final String HEALTH_VALUE_KEY = "value";
    private static final String REVISION_KEY = "revision";
    private static final String DEATH_PRESENT_KEY = "deathPresent";
    private static final String DEATH_KEY = "death";
    private static final String TRANSACTION_ID_KEY = "transactionId";
    private static final String SOURCE_PLAYER_ID_KEY = "sourcePlayerId";
    private static final String GROUP_MEMBERS_KEY = "groupMembers";
    private static final String RELOCATION_PENDING_KEY = "relocationPending";
    private static final String OFFLINE_PENDING_KEY = "offlinePending";
    private static final String UUID_KEY = "uuid";
    private static final String ESCAPE_RANKING_KEY = "escapeRanking";
    private static final String RANK_KEY = "rank";
    private static final String ESCAPED_AT_TICK_KEY = "escapedAtTick";

    private static final Comparator<UUID> UUID_COMPARATOR =
            Comparator.comparing(UUID::toString);

    private final GroupInventoryNbtCodec inventoryCodec;

    public SharedSurvivalCheckpointNbtCodec(RegistryWrapper.WrapperLookup registryLookup) {
        this.inventoryCodec = new GroupInventoryNbtCodec(
                Objects.requireNonNull(registryLookup, "registryLookup")
        );
    }

    @Override
    public byte[] encode(SharedSurvivalCheckpoint<ItemStack> checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        NbtCompound root = new NbtCompound();
        root.putInt(FORMAT_VERSION_KEY, FORMAT_VERSION);
        root.putString(PHASE_KEY, checkpoint.phase().name());
        root.putUuid(SESSION_ID_KEY, checkpoint.sessionId().value());
        root.put(TIMER_KEY, encodeTimer(checkpoint.timer()));
        root.put(PARTICIPANTS_KEY, encodeParticipants(checkpoint.participants()));
        root.put(GROUPS_KEY, encodeGroups(checkpoint.groups()));

        GroupInventoryRegistry<ItemStack> inventories = GroupInventoryRegistry.restore(
                checkpoint.inventoryCheckpoints(),
                ItemStack::copy
        );
        root.putByteArray(INVENTORY_BLOB_KEY, inventoryCodec.encode(inventories));
        root.put(HEALTH_KEY, encodeHealth(checkpoint.healthCheckpoints()));
        root.put(ESCAPE_RANKING_KEY, encodeRanking(checkpoint.escapeRanking()));

        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                NbtIo.writeCompound(root, output);
            }
            byte[] payload = bytes.toByteArray();
            if (payload.length > MAX_PAYLOAD_BYTES) {
                throw new CheckpointFormatException("試合チェックポイントが16MiBを超えています");
            }
            return payload;
        } catch (IOException exception) {
            throw new CheckpointFormatException("試合チェックポイントを書き込めません", exception);
        }
    }

    @Override
    public SharedSurvivalCheckpoint<ItemStack> decode(byte[] payload) {
        Objects.requireNonNull(payload, "payload");
        if (payload.length == 0) {
            throw new CheckpointFormatException("試合チェックポイントが空です");
        }
        if (payload.length > MAX_PAYLOAD_BYTES) {
            throw new CheckpointFormatException("試合チェックポイントが16MiBを超えています");
        }

        NbtCompound root = readRoot(payload);
        requireType(root, FORMAT_VERSION_KEY, NbtElement.INT_TYPE);
        int formatVersion = root.getInt(FORMAT_VERSION_KEY);
        if (formatVersion != LEGACY_FORMAT_VERSION && formatVersion != FORMAT_VERSION) {
            throw new CheckpointFormatException("未対応のformatVersionです: " + formatVersion);
        }

        SharedSurvivalCheckpointPhase phase = decodePhase(root, formatVersion);
        GameSessionId sessionId = new GameSessionId(requireUuid(root, SESSION_ID_KEY));
        requireType(root, TIMER_KEY, NbtElement.COMPOUND_TYPE);
        GameTimerCheckpoint timer = decodeTimer(root.getCompound(TIMER_KEY));
        List<Participant> participants = decodeParticipants(root);
        List<PlayerGroup> groups = decodeGroups(root, participants);

        requireType(root, INVENTORY_BLOB_KEY, NbtElement.BYTE_ARRAY_TYPE);
        byte[] inventoryBlob = root.getByteArray(INVENTORY_BLOB_KEY);
        GroupInventoryRegistry<ItemStack> inventories = inventoryCodec.decode(inventoryBlob);
        Map<GroupId, HealthCheckpoint> health = decodeHealth(root);
        List<EscapeRankingEntry> ranking = decodeRanking(root);

        try {
            // ここで参加者・所属・各グループ正本・順位の横断整合性を最終確認する。
            return new SharedSurvivalCheckpoint<>(
                    phase,
                    sessionId,
                    timer,
                    participants,
                    groups,
                    inventories.checkpoints(),
                    health,
                    ranking,
                    ItemStack::copy
            );
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException(
                    "試合チェックポイントの横断整合性が壊れています",
                    exception
            );
        }
    }

    /**
     * 旧形式には段階が存在しないため、進行中として扱って再開互換を維持します。
     */
    private static SharedSurvivalCheckpointPhase decodePhase(
            NbtCompound root,
            int formatVersion
    ) {
        if (formatVersion == LEGACY_FORMAT_VERSION) {
            return SharedSurvivalCheckpointPhase.ACTIVE;
        }
        requireType(root, PHASE_KEY, NbtElement.STRING_TYPE);
        try {
            return SharedSurvivalCheckpointPhase.valueOf(root.getString(PHASE_KEY));
        } catch (IllegalArgumentException exception) {
            throw new CheckpointFormatException(
                    "未対応のチェックポイントphaseです: " + root.getString(PHASE_KEY),
                    exception
            );
        }
    }

    private static NbtCompound encodeTimer(GameTimerCheckpoint timer) {
        NbtCompound result = new NbtCompound();
        putDuration(result, DURATION_SECONDS_KEY, DURATION_NANOS_KEY, timer.duration());
        putDuration(result, REMAINING_SECONDS_KEY, REMAINING_NANOS_KEY, timer.remaining());
        result.putBoolean(EXPIRATION_NOTIFIED_KEY, timer.expirationNotified());
        return result;
    }

    private static GameTimerCheckpoint decodeTimer(NbtCompound timer) {
        Duration duration = readDuration(
                timer,
                DURATION_SECONDS_KEY,
                DURATION_NANOS_KEY
        );
        Duration remaining = readDuration(
                timer,
                REMAINING_SECONDS_KEY,
                REMAINING_NANOS_KEY
        );
        boolean expirationNotified = requireBoolean(timer, EXPIRATION_NOTIFIED_KEY);
        try {
            return new GameTimerCheckpoint(duration, remaining, expirationNotified);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException("timerの値が不正です", exception);
        }
    }

    private static void putDuration(
            NbtCompound target,
            String secondsKey,
            String nanosKey,
            Duration duration
    ) {
        target.putLong(secondsKey, duration.getSeconds());
        target.putInt(nanosKey, duration.getNano());
    }

    private static Duration readDuration(
            NbtCompound source,
            String secondsKey,
            String nanosKey
    ) {
        requireType(source, secondsKey, NbtElement.LONG_TYPE);
        requireType(source, nanosKey, NbtElement.INT_TYPE);
        int nanos = source.getInt(nanosKey);
        if (nanos < 0 || nanos > 999_999_999) {
            throw new CheckpointFormatException(nanosKey + "は0から999999999の範囲である必要があります");
        }
        try {
            return Duration.ofSeconds(source.getLong(secondsKey), nanos);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException("Durationを復元できません", exception);
        }
    }

    private static NbtList encodeParticipants(List<Participant> participants) {
        NbtList result = new NbtList();
        participants.stream()
                .sorted(Comparator.comparing(participant -> participant.id().value(), UUID_COMPARATOR))
                .forEach(participant -> {
                    NbtCompound encoded = new NbtCompound();
                    encoded.putUuid(PARTICIPANT_ID_KEY, participant.id().value());
                    encoded.putString(DISPLAY_NAME_KEY, participant.displayName());
                    result.add(encoded);
                });
        return result;
    }

    private static List<Participant> decodeParticipants(NbtCompound root) {
        NbtList encoded = requireCompoundList(root, PARTICIPANTS_KEY);
        List<Participant> participants = new ArrayList<>(encoded.size());
        Set<UUID> seen = new HashSet<>();
        for (int index = 0; index < encoded.size(); index++) {
            NbtCompound entry = encoded.getCompound(index);
            UUID id = requireUuid(entry, PARTICIPANT_ID_KEY);
            if (!seen.add(id)) {
                throw new CheckpointFormatException("participantIdが重複しています: " + id);
            }
            requireType(entry, DISPLAY_NAME_KEY, NbtElement.STRING_TYPE);
            try {
                participants.add(new Participant(
                        new ParticipantId(id),
                        entry.getString(DISPLAY_NAME_KEY)
                ));
            } catch (RuntimeException exception) {
                throw new CheckpointFormatException(
                        "participants[" + index + "]が不正です",
                        exception
                );
            }
        }
        return List.copyOf(participants);
    }

    private static NbtList encodeGroups(List<PlayerGroup> groups) {
        NbtList result = new NbtList();
        groups.stream()
                .sorted(Comparator.comparing(group -> group.id().value(), UUID_COMPARATOR))
                .forEach(group -> {
                    NbtCompound encoded = new NbtCompound();
                    encoded.putUuid(GROUP_ID_KEY, group.id().value());
                    NbtList members = new NbtList();
                    group.members().stream()
                            .map(member -> member.id().value())
                            .sorted(UUID_COMPARATOR)
                            .forEach(memberId -> {
                                NbtCompound member = new NbtCompound();
                                member.putUuid(MEMBER_ID_KEY, memberId);
                                members.add(member);
                            });
                    encoded.put(MEMBERS_KEY, members);
                    result.add(encoded);
                });
        return result;
    }

    private static List<PlayerGroup> decodeGroups(
            NbtCompound root,
            List<Participant> participants
    ) {
        Map<UUID, Participant> participantById = new HashMap<>();
        participants.forEach(participant ->
                participantById.put(participant.id().value(), participant));
        NbtList encoded = requireCompoundList(root, GROUPS_KEY);
        List<PlayerGroup> groups = new ArrayList<>(encoded.size());
        Set<UUID> groupIds = new HashSet<>();
        Set<UUID> allMembers = new HashSet<>();
        for (int index = 0; index < encoded.size(); index++) {
            NbtCompound entry = encoded.getCompound(index);
            UUID groupUuid = requireUuid(entry, GROUP_ID_KEY);
            if (!groupIds.add(groupUuid)) {
                throw new CheckpointFormatException("groupIdが重複しています: " + groupUuid);
            }
            NbtList membersNbt = requireCompoundList(entry, MEMBERS_KEY);
            List<Participant> members = new ArrayList<>(membersNbt.size());
            Set<UUID> groupMembers = new HashSet<>();
            for (int memberIndex = 0; memberIndex < membersNbt.size(); memberIndex++) {
                UUID memberId = requireUuid(membersNbt.getCompound(memberIndex), MEMBER_ID_KEY);
                if (!groupMembers.add(memberId)) {
                    throw new CheckpointFormatException(
                            "同一グループ内でmemberIdが重複しています: " + memberId
                    );
                }
                if (!allMembers.add(memberId)) {
                    throw new CheckpointFormatException(
                            "複数グループでmemberIdが重複しています: " + memberId
                    );
                }
                Participant member = participantById.get(memberId);
                if (member == null) {
                    throw new CheckpointFormatException(
                            "未登録participantをgroupが参照しています: " + memberId
                    );
                }
                members.add(member);
            }
            try {
                groups.add(new PlayerGroup(new GroupId(groupUuid), members));
            } catch (RuntimeException exception) {
                throw new CheckpointFormatException(
                        "groups[" + index + "]が不正です",
                        exception
                );
            }
        }
        return List.copyOf(groups);
    }

    private static NbtList encodeHealth(Map<GroupId, HealthCheckpoint> checkpoints) {
        NbtList result = new NbtList();
        checkpoints.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparing(
                        GroupId::value,
                        UUID_COMPARATOR
                )))
                .forEach(entry -> {
                    NbtCompound encoded = new NbtCompound();
                    encoded.putUuid(GROUP_ID_KEY, entry.getKey().value());
                    HealthCheckpoint checkpoint = entry.getValue();
                    encoded.putDouble(HEALTH_VALUE_KEY, checkpoint.health());
                    encoded.putLong(REVISION_KEY, checkpoint.revision());
                    encoded.putBoolean(DEATH_PRESENT_KEY, checkpoint.death().isPresent());
                    checkpoint.death().ifPresent(death ->
                            encoded.put(DEATH_KEY, encodeDeath(death)));
                    result.add(encoded);
                });
        return result;
    }

    private static NbtCompound encodeDeath(DeathSnapshot death) {
        NbtCompound result = new NbtCompound();
        result.putUuid(TRANSACTION_ID_KEY, death.transactionId());
        result.putUuid(SOURCE_PLAYER_ID_KEY, death.sourcePlayerId());
        result.put(GROUP_MEMBERS_KEY, encodeUuidSet(death.groupMembers()));
        result.put(RELOCATION_PENDING_KEY, encodeUuidSet(death.membersAwaitingRelocation()));
        result.put(OFFLINE_PENDING_KEY, encodeUuidSet(death.offlineMembersAwaitingDeath()));
        return result;
    }

    private static Map<GroupId, HealthCheckpoint> decodeHealth(NbtCompound root) {
        NbtList encoded = requireCompoundList(root, HEALTH_KEY);
        Map<GroupId, HealthCheckpoint> result = new LinkedHashMap<>();
        Set<UUID> seen = new HashSet<>();
        for (int index = 0; index < encoded.size(); index++) {
            NbtCompound entry = encoded.getCompound(index);
            UUID groupUuid = requireUuid(entry, GROUP_ID_KEY);
            if (!seen.add(groupUuid)) {
                throw new CheckpointFormatException(
                        "healthのgroupIdが重複しています: " + groupUuid
                );
            }
            requireType(entry, HEALTH_VALUE_KEY, NbtElement.DOUBLE_TYPE);
            requireType(entry, REVISION_KEY, NbtElement.LONG_TYPE);
            boolean deathPresent = requireBoolean(entry, DEATH_PRESENT_KEY);
            Optional<DeathSnapshot> death;
            if (deathPresent) {
                requireType(entry, DEATH_KEY, NbtElement.COMPOUND_TYPE);
                death = Optional.of(decodeDeath(entry.getCompound(DEATH_KEY)));
            } else {
                if (entry.contains(DEATH_KEY)) {
                    throw new CheckpointFormatException(
                            "deathPresent=falseですがdeathが含まれています"
                    );
                }
                death = Optional.empty();
            }
            try {
                result.put(
                        new GroupId(groupUuid),
                        new HealthCheckpoint(
                                entry.getDouble(HEALTH_VALUE_KEY),
                                entry.getLong(REVISION_KEY),
                                death
                        )
                );
            } catch (RuntimeException exception) {
                throw new CheckpointFormatException(
                        "health[" + index + "]が不正です",
                        exception
                );
            }
        }
        return Map.copyOf(result);
    }

    private static DeathSnapshot decodeDeath(NbtCompound death) {
        try {
            return new DeathSnapshot(
                    requireUuid(death, TRANSACTION_ID_KEY),
                    requireUuid(death, SOURCE_PLAYER_ID_KEY),
                    decodeUuidSet(death, GROUP_MEMBERS_KEY),
                    decodeUuidSet(death, RELOCATION_PENDING_KEY),
                    decodeUuidSet(death, OFFLINE_PENDING_KEY)
            );
        } catch (CheckpointFormatException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException("deathが不正です", exception);
        }
    }

    private static NbtList encodeUuidSet(Set<UUID> uuids) {
        NbtList result = new NbtList();
        uuids.stream().sorted(UUID_COMPARATOR).forEach(uuid -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid(UUID_KEY, uuid);
            result.add(entry);
        });
        return result;
    }

    private static Set<UUID> decodeUuidSet(NbtCompound parent, String key) {
        NbtList encoded = requireCompoundList(parent, key);
        Set<UUID> result = new HashSet<>();
        for (int index = 0; index < encoded.size(); index++) {
            UUID value = requireUuid(encoded.getCompound(index), UUID_KEY);
            if (!result.add(value)) {
                throw new CheckpointFormatException(key + "にUUID重複があります: " + value);
            }
        }
        return Set.copyOf(result);
    }

    private static NbtList encodeRanking(List<EscapeRankingEntry> ranking) {
        NbtList result = new NbtList();
        ranking.stream()
                .sorted(Comparator.comparingLong(EscapeRankingEntry::escapedAtTick)
                        .thenComparingInt(EscapeRankingEntry::rank)
                        .thenComparing(entry -> entry.groupId().value(), UUID_COMPARATOR))
                .forEach(entry -> {
                    NbtCompound encoded = new NbtCompound();
                    encoded.putUuid(GROUP_ID_KEY, entry.groupId().value());
                    encoded.putInt(RANK_KEY, entry.rank());
                    encoded.putLong(ESCAPED_AT_TICK_KEY, entry.escapedAtTick());
                    result.add(encoded);
                });
        return result;
    }

    private static List<EscapeRankingEntry> decodeRanking(NbtCompound root) {
        NbtList encoded = requireCompoundList(root, ESCAPE_RANKING_KEY);
        List<EscapeRankingEntry> result = new ArrayList<>(encoded.size());
        Set<UUID> seen = new HashSet<>();
        for (int index = 0; index < encoded.size(); index++) {
            NbtCompound entry = encoded.getCompound(index);
            UUID groupUuid = requireUuid(entry, GROUP_ID_KEY);
            if (!seen.add(groupUuid)) {
                throw new CheckpointFormatException(
                        "escapeRankingのgroupIdが重複しています: " + groupUuid
                );
            }
            requireType(entry, RANK_KEY, NbtElement.INT_TYPE);
            requireType(entry, ESCAPED_AT_TICK_KEY, NbtElement.LONG_TYPE);
            try {
                result.add(new EscapeRankingEntry(
                        new GroupId(groupUuid),
                        entry.getInt(RANK_KEY),
                        entry.getLong(ESCAPED_AT_TICK_KEY)
                ));
            } catch (RuntimeException exception) {
                throw new CheckpointFormatException(
                        "escapeRanking[" + index + "]が不正です",
                        exception
                );
            }
        }
        return List.copyOf(result);
    }

    private static NbtList requireCompoundList(NbtCompound parent, String key) {
        requireType(parent, key, NbtElement.LIST_TYPE);
        NbtList list = (NbtList) parent.get(key);
        if (!list.isEmpty() && list.getHeldType() != NbtElement.COMPOUND_TYPE) {
            throw new CheckpointFormatException(key + "はCompoundのリストである必要があります");
        }
        return list;
    }

    private static UUID requireUuid(NbtCompound compound, String key) {
        requireType(compound, key, NbtElement.INT_ARRAY_TYPE);
        if (!compound.containsUuid(key)) {
            throw new CheckpointFormatException(key + "はUUIDである必要があります");
        }
        try {
            return compound.getUuid(key);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException(key + "のUUIDが不正です", exception);
        }
    }

    private static boolean requireBoolean(NbtCompound compound, String key) {
        requireType(compound, key, NbtElement.BYTE_TYPE);
        byte value = compound.getByte(key);
        if (value != 0 && value != 1) {
            throw new CheckpointFormatException(key + "は0または1である必要があります");
        }
        return value == 1;
    }

    private static void requireType(NbtCompound compound, String key, int expectedType) {
        if (!compound.contains(key, expectedType)) {
            throw new CheckpointFormatException(key + "のNBT型が不正、または値がありません");
        }
    }

    private static NbtCompound readRoot(byte[] payload) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            NbtCompound root = NbtIo.readCompound(input, NbtSizeTracker.of(MAX_PAYLOAD_BYTES));
            if (input.read() != -1) {
                throw new CheckpointFormatException(
                        "試合チェックポイントの末尾に余分なデータがあります"
                );
            }
            return root;
        } catch (EOFException exception) {
            throw new CheckpointFormatException(
                    "試合チェックポイントが途中で切れています",
                    exception
            );
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof CheckpointFormatException formatException) {
                throw formatException;
            }
            throw new CheckpointFormatException(
                    "試合チェックポイントをNBTとして読めません",
                    exception
            );
        }
    }
}
