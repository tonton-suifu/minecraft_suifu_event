package io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.EscapeRankingEntry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery.SharedSurvivalCheckpointPhase;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.registry.DynamicRegistryManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedSurvivalCheckpointNbtCodecTest {
    /*
     * 空在庫であればMinecraft Bootstrapを必要とせず完全往復を検証できる。
     * Data Componentsを持つ実ItemStackはrunServer統合テストの対象とする。
     */
    private static final SharedSurvivalCheckpointNbtCodec CODEC =
            new SharedSurvivalCheckpointNbtCodec(DynamicRegistryManager.EMPTY);

    private UUID sessionUuid;
    private Participant first;
    private Participant second;
    private Participant third;
    private Participant fourth;
    private GroupId firstGroupId;
    private GroupId secondGroupId;
    private UUID deathTransactionId;
    private SharedSurvivalCheckpoint<ItemStack> checkpoint;

    @BeforeEach
    void prepare() {
        sessionUuid = UUID.fromString("00000000-0000-0000-0000-000000000101");
        first = participant("00000000-0000-0000-0000-000000000001", "first");
        second = participant("00000000-0000-0000-0000-000000000002", "second");
        third = participant("00000000-0000-0000-0000-000000000003", "third");
        fourth = participant("00000000-0000-0000-0000-000000000004", "fourth");
        firstGroupId = new GroupId(
                UUID.fromString("00000000-0000-0000-0000-000000000011")
        );
        secondGroupId = new GroupId(
                UUID.fromString("00000000-0000-0000-0000-000000000012")
        );
        deathTransactionId =
                UUID.fromString("00000000-0000-0000-0000-000000000099");

        PlayerGroup firstGroup = new PlayerGroup(firstGroupId, List.of(first, second));
        PlayerGroup secondGroup = new PlayerGroup(secondGroupId, List.of(third, fourth));
        GroupInventoryRegistry<ItemStack> inventories =
                new GroupInventoryRegistry<>(ItemStack::copy);
        inventories.inventoryOf(firstGroupId);
        inventories.inventoryOf(secondGroupId);

        Map<GroupId, HealthCheckpoint> health = new LinkedHashMap<>();
        health.put(firstGroupId, new HealthCheckpoint(
                0.0,
                7,
                Optional.of(new DeathSnapshot(
                        deathTransactionId,
                        first.id().value(),
                        Set.of(first.id().value(), second.id().value()),
                        Set.of(first.id().value(), second.id().value()),
                        Set.of(second.id().value())
                ))
        ));
        health.put(secondGroupId, new HealthCheckpoint(17.5, 3, Optional.empty()));

        checkpoint = new SharedSurvivalCheckpoint<>(
                new GameSessionId(sessionUuid),
                new GameTimerCheckpoint(
                        Duration.ofSeconds(5_400, 123_456_789),
                        Duration.ofSeconds(4_321, 987_654_321),
                        false
                ),
                List.of(fourth, second, first, third),
                List.of(secondGroup, firstGroup),
                inventories.checkpoints(),
                health,
                List.of(
                        new EscapeRankingEntry(firstGroupId, 1, 100),
                        new EscapeRankingEntry(secondGroupId, 1, 100)
                ),
                ItemStack::copy
        );
    }

    @Test
    void 試合全体を空在庫と死亡待ちを含めて完全往復する() {
        byte[] encoded = CODEC.encode(checkpoint);
        SharedSurvivalCheckpoint<ItemStack> restored = CODEC.decode(encoded);

        assertEquals(sessionUuid, restored.sessionId().value());
        assertEquals(checkpoint.timer(), restored.timer());
        assertEquals(4, restored.participants().size());
        assertEquals(Set.of(first, second, third, fourth), Set.copyOf(restored.participants()));
        assertEquals(2, restored.groups().size());
        assertEquals(2, restored.inventoryCheckpoints().size());
        restored.inventoryCheckpoints().values().forEach(inventory ->
                assertTrue(inventory.slots().stream().allMatch(slot -> slot.isEmpty())));
        assertEquals(17.5, restored.healthCheckpoints().get(secondGroupId).health());

        DeathSnapshot restoredDeath = restored.healthCheckpoints()
                .get(firstGroupId)
                .death()
                .orElseThrow();
        assertEquals(deathTransactionId, restoredDeath.transactionId());
        assertEquals(first.id().value(), restoredDeath.sourcePlayerId());
        assertEquals(
                Set.of(first.id().value(), second.id().value()),
                restoredDeath.groupMembers()
        );
        assertEquals(Set.of(second.id().value()), restoredDeath.offlineMembersAwaitingDeath());
        assertEquals(checkpoint.escapeRanking(), restored.escapeRanking());
    }

    @Test
    void 同じ状態は入力collection順に依存せず同一payloadになる() {
        byte[] firstEncoding = CODEC.encode(checkpoint);
        SharedSurvivalCheckpoint<ItemStack> restored = CODEC.decode(firstEncoding);

        assertArrayEquals(firstEncoding, CODEC.encode(restored));
    }

    @Test
    void 末尾余剰と途中切れと上限超過を拒否する() {
        byte[] complete = CODEC.encode(checkpoint);

        assertThrows(
                CheckpointFormatException.class,
                () -> CODEC.decode(Arrays.copyOf(complete, complete.length + 1))
        );
        assertThrows(
                CheckpointFormatException.class,
                () -> CODEC.decode(Arrays.copyOf(complete, complete.length - 1))
        );
        assertThrows(
                CheckpointFormatException.class,
                () -> CODEC.decode(
                        new byte[SharedSurvivalCheckpointNbtCodec.MAX_PAYLOAD_BYTES + 1]
                )
        );
    }

    @Test
    void formatVersionとNBT型とDurationのnanoを厳格検証する() {
        NbtCompound wrongVersion = readRoot(CODEC.encode(checkpoint));
        wrongVersion.putInt("formatVersion", 999);
        assertRejected(wrongVersion);

        NbtCompound wrongType = readRoot(CODEC.encode(checkpoint));
        wrongType.putString("sessionId", sessionUuid.toString());
        assertRejected(wrongType);

        NbtCompound wrongNano = readRoot(CODEC.encode(checkpoint));
        wrongNano.getCompound("timer").putInt("remainingNanos", 1_000_000_000);
        assertRejected(wrongNano);
    }

    @Test
    void UUID重複と参照切れを拒否する() {
        NbtCompound duplicateParticipant = readRoot(CODEC.encode(checkpoint));
        NbtList participants = duplicateParticipant.getList(
                "participants",
                NbtElement.COMPOUND_TYPE
        );
        NbtCompound duplicate = new NbtCompound();
        duplicate.putUuid("participantId", first.id().value());
        duplicate.putString("displayName", "duplicate");
        participants.add(duplicate);
        assertRejected(duplicateParticipant);

        NbtCompound unknownMember = readRoot(CODEC.encode(checkpoint));
        NbtList groups = unknownMember.getList("groups", NbtElement.COMPOUND_TYPE);
        NbtList members = groups.getCompound(0).getList(
                "members",
                NbtElement.COMPOUND_TYPE
        );
        members.getCompound(0).putUuid("memberId", UUID.randomUUID());
        assertRejected(unknownMember);
    }

    @Test
    void inventoryBlob破損とhealth横断不一致を拒否する() {
        NbtCompound brokenInventory = readRoot(CODEC.encode(checkpoint));
        brokenInventory.putByteArray("inventoryBlob", new byte[]{1, 2, 3});
        assertRejected(brokenInventory);

        NbtCompound missingHealth = readRoot(CODEC.encode(checkpoint));
        NbtList health = missingHealth.getList("health", NbtElement.COMPOUND_TYPE);
        health.remove(0);
        assertRejected(missingHealth);
    }

    @Test
    void 終了段階を保存して復元する() {
        SharedSurvivalCheckpoint<ItemStack> finished = checkpoint.finishedCopy();

        SharedSurvivalCheckpoint<ItemStack> restored =
                CODEC.decode(CODEC.encode(finished));

        assertEquals(SharedSurvivalCheckpointPhase.FINISHED, restored.phase());
    }

    @Test
    void 旧形式version1はACTIVEとして読み込む() {
        NbtCompound legacy = readRoot(CODEC.encode(checkpoint));
        legacy.putInt("formatVersion", SharedSurvivalCheckpointNbtCodec.LEGACY_FORMAT_VERSION);
        legacy.remove("phase");

        SharedSurvivalCheckpoint<ItemStack> restored = CODEC.decode(writeRoot(legacy));

        assertEquals(SharedSurvivalCheckpointPhase.ACTIVE, restored.phase());
    }

    private static Participant participant(String uuid, String name) {
        return new Participant(
                new ParticipantId(UUID.fromString(uuid)),
                name
        );
    }

    private static void assertRejected(NbtCompound root) {
        assertThrows(
                CheckpointFormatException.class,
                () -> CODEC.decode(writeRoot(root))
        );
    }

    private static NbtCompound readRoot(byte[] payload) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            return NbtIo.readCompound(
                    input,
                    NbtSizeTracker.of(SharedSurvivalCheckpointNbtCodec.MAX_PAYLOAD_BYTES)
            );
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }

    private static byte[] writeRoot(NbtCompound root) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                NbtIo.writeCompound(root, output);
            }
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }
}
