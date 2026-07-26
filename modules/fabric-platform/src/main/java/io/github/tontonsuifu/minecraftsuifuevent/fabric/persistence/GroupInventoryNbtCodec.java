package io.github.tontonsuifu.minecraftsuifuevent.fabric.persistence;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventorySnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.SlotValue;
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
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * グループ共有在庫の純JavaチェックポイントとMinecraft NBTを相互変換します。
 *
 * <p>{@link RegistryWrapper.WrapperLookup} はサーバー起動時のレジストリを呼び出し側から明示的に
 * 注入します。これにより {@link ItemStack#toNbt(RegistryWrapper.WrapperLookup)} がData Componentsを
 * 含む完全なアイテム表現を保存できます。</p>
 *
 * <p>このクラスは共有在庫だけを扱います。試合状態、残り時間、共有体力などを含むゲーム全体の
 * チェックポイントとの接続は上位の永続化アダプターの責務です。</p>
 */
public final class GroupInventoryNbtCodec {
    static final int FORMAT_VERSION = 1;
    static final int MAX_PAYLOAD_BYTES = 16 * 1024 * 1024;

    private static final String KEY_FORMAT_VERSION = "formatVersion";
    private static final String KEY_GROUPS = "groups";
    private static final String KEY_GROUP_ID = "groupId";
    private static final String KEY_REVISION = "revision";
    private static final String KEY_STARTER_INITIALIZED = "starterInitialized";
    private static final String KEY_SLOTS = "slots";
    private static final String KEY_SLOT_INDEX = "slot";
    private static final String KEY_PRESENT = "present";
    private static final String KEY_ITEM = "item";

    private final RegistryWrapper.WrapperLookup registryLookup;

    public GroupInventoryNbtCodec(RegistryWrapper.WrapperLookup registryLookup) {
        this.registryLookup = Objects.requireNonNull(registryLookup, "registryLookup");
    }

    /**
     * 全グループの共有在庫を非圧縮NBTのbyte配列へ変換します。
     */
    public byte[] encode(GroupInventoryRegistry<ItemStack> registry) {
        Objects.requireNonNull(registry, "registry");
        NbtCompound root = new NbtCompound();
        root.putInt(KEY_FORMAT_VERSION, FORMAT_VERSION);

        NbtList groups = new NbtList();
        registry.checkpoints().entrySet().stream()
                .sorted(Map.Entry.comparingByKey((left, right) ->
                        left.value().compareTo(right.value())))
                .map(this::encodeGroup)
                .forEach(groups::add);
        root.put(KEY_GROUPS, groups);

        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (DataOutputStream output = new DataOutputStream(bytes)) {
                NbtIo.writeCompound(root, output);
            }
            byte[] payload = bytes.toByteArray();
            if (payload.length > MAX_PAYLOAD_BYTES) {
                throw new CheckpointFormatException("共有在庫payloadが16MiBを超えています");
            }
            return payload;
        } catch (IOException exception) {
            // メモリ上の出力では通常発生しませんが、失敗を破損データとして明示します。
            throw new CheckpointFormatException("共有在庫payloadの書き込みに失敗しました", exception);
        }
    }

    /**
     * NBTのbyte配列を検証し、共有在庫レジストリへ復元します。
     *
     * @throws CheckpointFormatException 形式、値、ItemStackのいずれかが不正な場合
     */
    public GroupInventoryRegistry<ItemStack> decode(byte[] payload) {
        Objects.requireNonNull(payload, "payload");
        if (payload.length == 0) {
            throw new CheckpointFormatException("共有在庫payloadが空です");
        }
        if (payload.length > MAX_PAYLOAD_BYTES) {
            throw new CheckpointFormatException("共有在庫payloadが16MiBを超えています");
        }

        NbtCompound root = readRoot(payload);
        requireType(root, KEY_FORMAT_VERSION, NbtElement.INT_TYPE);
        int version = root.getInt(KEY_FORMAT_VERSION);
        if (version != FORMAT_VERSION) {
            throw new CheckpointFormatException("未対応の共有在庫formatVersionです: " + version);
        }
        requireType(root, KEY_GROUPS, NbtElement.LIST_TYPE);
        NbtList groups = (NbtList) root.get(KEY_GROUPS);
        if (!groups.isEmpty() && groups.getHeldType() != NbtElement.COMPOUND_TYPE) {
            throw new CheckpointFormatException("groupsはCompoundのリストである必要があります");
        }

        List<Map.Entry<GroupId, InventoryCheckpoint<ItemStack>>> checkpoints =
                new ArrayList<>(groups.size());
        Set<UUID> groupIds = new HashSet<>();
        for (int index = 0; index < groups.size(); index++) {
            NbtElement element = groups.get(index);
            if (element.getType() != NbtElement.COMPOUND_TYPE) {
                throw new CheckpointFormatException("groups[" + index + "]がCompoundではありません");
            }
            Map.Entry<GroupId, InventoryCheckpoint<ItemStack>> entry =
                    decodeGroup(groups.getCompound(index), index);
            if (!groupIds.add(entry.getKey().value())) {
                throw new CheckpointFormatException("groupIdが重複しています: " + entry.getKey().value());
            }
            checkpoints.add(entry);
        }

        try {
            return GroupInventoryRegistry.restoreEntries(checkpoints, ItemStack::copy);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException("共有在庫チェックポイントを復元できません", exception);
        }
    }

    private NbtCompound encodeGroup(
            Map.Entry<GroupId, InventoryCheckpoint<ItemStack>> entry
    ) {
        GroupId groupId = Objects.requireNonNull(entry.getKey(), "groupId");
        InventoryCheckpoint<ItemStack> checkpoint =
                Objects.requireNonNull(entry.getValue(), "inventory checkpoint");

        NbtCompound group = new NbtCompound();
        group.putUuid(KEY_GROUP_ID, groupId.value());
        group.putLong(KEY_REVISION, checkpoint.revision());
        group.putBoolean(KEY_STARTER_INITIALIZED, checkpoint.starterItemInitialized());

        NbtList slots = new NbtList();
        List<SlotValue<ItemStack>> values = checkpoint.slots();
        for (int slotIndex = 0; slotIndex < InventorySnapshot.SLOT_COUNT; slotIndex++) {
            NbtCompound slot = new NbtCompound();
            slot.putInt(KEY_SLOT_INDEX, slotIndex);
            Optional<ItemStack> value = values.get(slotIndex).value(ItemStack::copy);
            slot.putBoolean(KEY_PRESENT, value.isPresent());
            if (value.isPresent()) {
                ItemStack stack = value.orElseThrow();
                if (stack.isEmpty()) {
                    throw new CheckpointFormatException(
                            "ItemStack.EMPTYは空スロットとして保存する必要があります: slot=" + slotIndex);
                }
                NbtElement itemNbt = stack.toNbt(registryLookup);
                if (itemNbt.getType() != NbtElement.COMPOUND_TYPE) {
                    throw new CheckpointFormatException(
                            "ItemStackのNBTがCompoundではありません: slot=" + slotIndex);
                }
                slot.put(KEY_ITEM, itemNbt);
            }
            slots.add(slot);
        }
        group.put(KEY_SLOTS, slots);
        return group;
    }

    private Map.Entry<GroupId, InventoryCheckpoint<ItemStack>> decodeGroup(
            NbtCompound group,
            int groupIndex
    ) {
        if (!group.containsUuid(KEY_GROUP_ID)) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "].groupIdがUUIDではありません");
        }
        UUID uuid;
        try {
            uuid = group.getUuid(KEY_GROUP_ID);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "].groupIdが不正です", exception);
        }

        requireType(group, KEY_REVISION, NbtElement.LONG_TYPE);
        long revision = group.getLong(KEY_REVISION);
        if (revision < 0) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "].revisionが負です");
        }

        requireBoolean(group, KEY_STARTER_INITIALIZED);
        boolean starterInitialized = group.getBoolean(KEY_STARTER_INITIALIZED);
        requireType(group, KEY_SLOTS, NbtElement.LIST_TYPE);
        NbtList slotsNbt = group.getList(KEY_SLOTS, NbtElement.COMPOUND_TYPE);
        if (slotsNbt.size() != InventorySnapshot.SLOT_COUNT) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "].slotsは36件必要です");
        }
        if (slotsNbt.getHeldType() != NbtElement.COMPOUND_TYPE) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "].slotsはCompoundのリストである必要があります");
        }

        List<SlotValue<ItemStack>> slots = new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        boolean[] seen = new boolean[InventorySnapshot.SLOT_COUNT];
        for (int index = 0; index < slotsNbt.size(); index++) {
            NbtCompound slot = slotsNbt.getCompound(index);
            requireType(slot, KEY_SLOT_INDEX, NbtElement.INT_TYPE);
            int slotIndex = slot.getInt(KEY_SLOT_INDEX);
            if (slotIndex < 0 || slotIndex >= InventorySnapshot.SLOT_COUNT) {
                throw new CheckpointFormatException("スロット番号が範囲外です: " + slotIndex);
            }
            if (seen[slotIndex]) {
                throw new CheckpointFormatException("スロット番号が重複しています: " + slotIndex);
            }
            seen[slotIndex] = true;
            requireBoolean(slot, KEY_PRESENT);
            slots.add(null);
        }

        // NBT内の並び順に依存せず、明示されたslot番号へ格納します。
        for (int index = 0; index < slotsNbt.size(); index++) {
            NbtCompound slot = slotsNbt.getCompound(index);
            int slotIndex = slot.getInt(KEY_SLOT_INDEX);
            boolean present = slot.getBoolean(KEY_PRESENT);
            if (!present) {
                if (slot.contains(KEY_ITEM)) {
                    throw new CheckpointFormatException(
                            "空スロットにitemが含まれています: slot=" + slotIndex);
                }
                slots.set(slotIndex, SlotValue.empty());
                continue;
            }
            requireType(slot, KEY_ITEM, NbtElement.COMPOUND_TYPE);
            NbtElement itemNbt = slot.get(KEY_ITEM);
            ItemStack stack;
            try {
                stack = ItemStack.fromNbt(registryLookup, itemNbt)
                        .orElseThrow(() -> new CheckpointFormatException(
                                "ItemStackを復元できません: slot=" + slotIndex));
            } catch (CheckpointFormatException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new CheckpointFormatException(
                        "ItemStackの復元中にエラーが発生しました: slot=" + slotIndex, exception);
            }
            if (stack.isEmpty()) {
                throw new CheckpointFormatException(
                        "present=trueのスロットが空ItemStackです: slot=" + slotIndex);
            }
            slots.set(slotIndex, SlotValue.of(stack, ItemStack::copy));
        }

        try {
            InventoryCheckpoint<ItemStack> checkpoint = new InventoryCheckpoint<>(
                    revision,
                    slots,
                    starterInitialized,
                    ItemStack::copy
            );
            return new AbstractMap.SimpleImmutableEntry<>(new GroupId(uuid), checkpoint);
        } catch (RuntimeException exception) {
            throw new CheckpointFormatException(
                    "groups[" + groupIndex + "]の共有在庫が不正です", exception);
        }
    }

    private static NbtCompound readRoot(byte[] payload) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            NbtCompound root = NbtIo.readCompound(input, NbtSizeTracker.of(MAX_PAYLOAD_BYTES));
            if (input.read() != -1) {
                throw new CheckpointFormatException("共有在庫payloadの末尾に余分なデータがあります");
            }
            return root;
        } catch (EOFException exception) {
            throw new CheckpointFormatException("共有在庫payloadが途中で切れています", exception);
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof CheckpointFormatException formatException) {
                throw formatException;
            }
            throw new CheckpointFormatException("共有在庫payloadをNBTとして読めません", exception);
        }
    }

    private static void requireType(NbtCompound compound, String key, int expectedType) {
        if (!compound.contains(key, expectedType)) {
            throw new CheckpointFormatException(
                    key + "のNBT型が不正、または値がありません");
        }
    }

    private static void requireBoolean(NbtCompound compound, String key) {
        requireType(compound, key, NbtElement.BYTE_TYPE);
        byte value = compound.getByte(key);
        if (value != 0 && value != 1) {
            throw new CheckpointFormatException(key + "は0または1である必要があります");
        }
    }
}
