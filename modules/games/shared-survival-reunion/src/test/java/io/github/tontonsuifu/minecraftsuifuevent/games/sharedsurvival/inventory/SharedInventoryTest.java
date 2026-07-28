package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedInventoryTest {
    private static final UnaryOperator<MutableItem> COPIER = MutableItem::copy;

    @Test
    void 通常インベントリ36枠だけを持つ() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);

        assertEquals(36, inventory.snapshot().slots().size());
        assertTrue(inventory.snapshot().slots().stream().allMatch(SlotValue::isEmpty));
        assertThrows(IndexOutOfBoundsException.class, () -> inventory.snapshot().slot(-1));
        assertThrows(IndexOutOfBoundsException.class, () -> inventory.snapshot().slot(36));
    }

    @Test
    void 開始ステーキ64個はグループごとに1回だけ配布する() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);

        InventorySnapshot<MutableItem> first =
                inventory.initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));
        InventorySnapshot<MutableItem> second =
                inventory.initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));

        assertEquals(1, first.revision());
        assertEquals(1, second.revision());
        assertEquals(64, itemAt(second, 0).count);
        assertTrue(second.slots().subList(1, 36).stream().allMatch(SlotValue::isEmpty));
    }

    @Test
    void 同一操作IDの再送は二重適用しない() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        UUID operationId = UUID.randomUUID();
        InventoryOperation<MutableItem> operation = operation(inventory,
                operationId, 0, 4, new MutableItem("minecraft:diamond", 1)
        );

        InventoryUpdateResult<MutableItem> first = inventory.apply(operation);
        InventoryUpdateResult<MutableItem> duplicate = inventory.apply(operation);

        assertEquals(InventoryUpdateResult.Status.APPLIED, first.status());
        assertEquals(InventoryUpdateResult.Status.DUPLICATE, duplicate.status());
        assertEquals(1, duplicate.snapshot().revision());
        assertEquals(1, itemAt(duplicate.snapshot(), 4).count);
    }

    @Test
    void 同じrevisionから届いた操作は受信順で最初だけ成立する() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);

        InventoryUpdateResult<MutableItem> first = inventory.apply(operation(inventory,
                UUID.randomUUID(), 0, 0, new MutableItem("minecraft:stone", 10)
        ));
        InventoryUpdateResult<MutableItem> later = inventory.apply(operation(inventory,
                UUID.randomUUID(), 0, 0, new MutableItem("minecraft:dirt", 20)
        ));

        assertEquals(InventoryUpdateResult.Status.APPLIED, first.status());
        assertEquals(InventoryUpdateResult.Status.REVISION_MISMATCH, later.status());
        assertEquals(1, later.snapshot().revision());
        assertEquals("minecraft:stone", itemAt(later.snapshot(), 0).id);
    }

    @Test
    void 最新revisionへ更新すれば後続操作を順次適用できる() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);

        inventory.apply(operation(inventory,
                UUID.randomUUID(), 0, 0, new MutableItem("minecraft:stone", 10)
        ));
        InventoryUpdateResult<MutableItem> next = inventory.apply(operation(inventory,
                UUID.randomUUID(), 1, 1, new MutableItem("minecraft:dirt", 20)
        ));

        assertEquals(InventoryUpdateResult.Status.APPLIED, next.status());
        assertEquals(2, next.snapshot().revision());
        assertEquals(10, itemAt(next.snapshot(), 0).count);
        assertEquals(20, itemAt(next.snapshot(), 1).count);
    }

    @Test
    void snapshotと入出力のアイテムは防御的にコピーする() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        MutableItem original = new MutableItem("minecraft:diamond", 2);
        SlotValue<MutableItem> replacement = SlotValue.of(original, COPIER);
        original.count = 99;

        InventorySnapshot<MutableItem> snapshot = inventory.apply(
                InventoryOperation.replaceOne(
                        UUID.randomUUID(), 0, inventory.snapshot(), 3, replacement
                )
        ).snapshot();
        MutableItem exposed = itemAt(snapshot, 3);
        exposed.count = 88;

        assertEquals(2, itemAt(inventory.snapshot(), 3).count);
        assertEquals(2, itemAt(snapshot, 3).count);
        assertNotSame(itemAt(snapshot, 3), itemAt(snapshot, 3));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.slots().set(0, SlotValue.empty()));
    }

    @Test
    void 切断を挟んでも正本は変わらず再接続時に取得できる() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        inventory.apply(operation(inventory,
                UUID.randomUUID(), 0, 8, new MutableItem("minecraft:map", 1)
        ));

        // 切断時にはドメイン操作を行わず、再接続時に最新snapshotを取得する。
        InventorySnapshot<MutableItem> reconnectSnapshot = inventory.snapshot();

        assertEquals(1, reconnectSnapshot.revision());
        assertEquals("minecraft:map", itemAt(reconnectSnapshot, 8).id);
    }

    @Test
    void 空枠を明示的な値として適用できる() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        inventory.apply(operation(inventory,
                UUID.randomUUID(), 0, 2, new MutableItem("minecraft:apple", 1)
        ));

        InventoryUpdateResult<MutableItem> result = inventory.apply(
                InventoryOperation.replaceOne(
                        UUID.randomUUID(), 1, inventory.snapshot(), 2, SlotValue.empty()
                )
        );

        assertFalse(result.snapshot().slot(2).value(COPIER).isPresent());
    }

    @Test
    void 二人組と三人組はそれぞれ一つの独立した正本を使える() {
        GroupInventoryRegistry<MutableItem> registry = new GroupInventoryRegistry<>(COPIER);
        GroupId twoMemberGroup = new GroupId(UUID.randomUUID());
        GroupId threeMemberGroup = new GroupId(UUID.randomUUID());

        registry.inventoryOf(twoMemberGroup)
                .initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));
        registry.inventoryOf(threeMemberGroup)
                .initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));
        SharedInventory<MutableItem> twoMemberInventory = registry.inventoryOf(twoMemberGroup);
        twoMemberInventory.apply(operation(twoMemberInventory,
                UUID.randomUUID(), 1, 5, new MutableItem("minecraft:iron_ingot", 3)
        ));

        assertEquals(2, registry.size());
        assertEquals(3, itemAt(registry.inventoryOf(twoMemberGroup).snapshot(), 5).count);
        assertTrue(registry.inventoryOf(threeMemberGroup).snapshot().slot(5).isEmpty());
        assertEquals(64, itemAt(registry.inventoryOf(twoMemberGroup).snapshot(), 0).count);
        assertEquals(64, itemAt(registry.inventoryOf(threeMemberGroup).snapshot(), 0).count);
    }

    @Test
    void 二枠の交換を一つのrevisionで原子的に適用する() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        inventory.apply(operation(
                inventory, UUID.randomUUID(), 0, 0, new MutableItem("minecraft:stone", 10)
        ));
        inventory.apply(operation(
                inventory, UUID.randomUUID(), 1, 1, new MutableItem("minecraft:dirt", 20)
        ));
        List<SlotValue<MutableItem>> swapped = new ArrayList<>(inventory.snapshot().slots());
        SlotValue<MutableItem> first = swapped.get(0);
        swapped.set(0, swapped.get(1));
        swapped.set(1, first);

        InventoryUpdateResult<MutableItem> result = inventory.apply(
                new InventoryOperation<>(UUID.randomUUID(), 2, swapped)
        );

        assertEquals(InventoryUpdateResult.Status.APPLIED, result.status());
        assertEquals(3, result.snapshot().revision());
        assertEquals("minecraft:dirt", itemAt(result.snapshot(), 0).id);
        assertEquals("minecraft:stone", itemAt(result.snapshot(), 1).id);
    }

    @Test
    void クラフト結果の複数枠変更を一括適用しstale操作は全枠拒否する() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        inventory.apply(operation(
                inventory, UUID.randomUUID(), 0, 0, new MutableItem("minecraft:oak_planks", 2)
        ));
        InventorySnapshot<MutableItem> revisionOne = inventory.snapshot();
        List<SlotValue<MutableItem>> crafted = new ArrayList<>(revisionOne.slots());
        crafted.set(0, SlotValue.empty());
        crafted.set(1, SlotValue.of(new MutableItem("minecraft:stick", 4), COPIER));
        InventoryUpdateResult<MutableItem> applied = inventory.apply(
                new InventoryOperation<>(UUID.randomUUID(), 1, crafted)
        );

        List<SlotValue<MutableItem>> staleReplacement = new ArrayList<>(revisionOne.slots());
        staleReplacement.set(0, SlotValue.of(new MutableItem("minecraft:diamond", 64), COPIER));
        staleReplacement.set(1, SlotValue.empty());
        InventoryUpdateResult<MutableItem> stale = inventory.apply(
                new InventoryOperation<>(UUID.randomUUID(), 1, staleReplacement)
        );

        assertEquals(InventoryUpdateResult.Status.APPLIED, applied.status());
        assertEquals(2, applied.snapshot().revision());
        assertTrue(applied.snapshot().slot(0).isEmpty());
        assertEquals(4, itemAt(applied.snapshot(), 1).count);
        assertEquals(InventoryUpdateResult.Status.REVISION_MISMATCH, stale.status());
        assertTrue(stale.snapshot().slot(0).isEmpty());
        assertEquals(4, itemAt(stale.snapshot(), 1).count);
    }

    @Test
    void checkpointから正本を復元して新規操作を受理する() {
        SharedInventory<MutableItem> inventory = new SharedInventory<>(COPIER);
        inventory.initializeStarterItem(new MutableItem("minecraft:cooked_beef", 64));
        inventory.apply(operation(
                inventory, UUID.randomUUID(), 1, 5, new MutableItem("minecraft:diamond", 2)
        ));

        InventoryCheckpoint<MutableItem> checkpoint = inventory.checkpoint();
        MutableItem exposed = checkpoint.slots().get(5).value(COPIER).orElseThrow();
        exposed.count = 99;
        SharedInventory<MutableItem> restored = SharedInventory.restore(checkpoint, COPIER);

        assertEquals(2, restored.snapshot().revision());
        assertEquals(2, itemAt(restored.snapshot(), 5).count);
        assertEquals(64, itemAt(restored.snapshot(), 0).count);
        assertEquals(2, restored.initializeStarterItem(
                new MutableItem("minecraft:cooked_beef", 64)
        ).revision());
        InventoryUpdateResult<MutableItem> newOperation = restored.apply(operation(
                restored, UUID.randomUUID(), 2, 6, new MutableItem("minecraft:emerald", 1)
        ));
        assertEquals(InventoryUpdateResult.Status.APPLIED, newOperation.status());
        assertEquals(3, newOperation.snapshot().revision());
    }

    @Test
    void 全グループcheckpointMapを保存して復元する() {
        GroupInventoryRegistry<MutableItem> registry = new GroupInventoryRegistry<>(COPIER);
        GroupId firstGroup = new GroupId(UUID.randomUUID());
        GroupId secondGroup = new GroupId(UUID.randomUUID());
        registry.inventoryOf(firstGroup).initializeStarterItem(
                new MutableItem("minecraft:cooked_beef", 64)
        );
        SharedInventory<MutableItem> secondInventory = registry.inventoryOf(secondGroup);
        secondInventory.apply(operation(
                secondInventory,
                UUID.randomUUID(),
                0,
                9,
                new MutableItem("minecraft:map", 1)
        ));

        Map<GroupId, InventoryCheckpoint<MutableItem>> saved = registry.checkpoints();
        GroupInventoryRegistry<MutableItem> restored =
                GroupInventoryRegistry.restore(saved, COPIER);

        assertEquals(2, restored.size());
        assertEquals(64, itemAt(restored.inventoryOf(firstGroup).snapshot(), 0).count);
        assertEquals("minecraft:map", itemAt(restored.inventoryOf(secondGroup).snapshot(), 9).id);
        assertThrows(UnsupportedOperationException.class,
                () -> saved.put(new GroupId(UUID.randomUUID()), inventoryCheckpoint(0)));
    }

    @Test
    void 破損checkpointと重複groupを拒否する() {
        List<SlotValue<MutableItem>> thirtyFiveSlots =
                new ArrayList<>(inventoryCheckpoint(0).slots().subList(0, 35));
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryCheckpoint<>(0, thirtyFiveSlots, false, COPIER));
        assertThrows(IllegalArgumentException.class,
                () -> new InventoryCheckpoint<>(-1, emptySlots(), false, COPIER));

        List<SlotValue<MutableItem>> corruptSlots = emptySlots();
        corruptSlots.set(3, null);
        assertThrows(NullPointerException.class,
                () -> new InventoryCheckpoint<>(0, corruptSlots, false, COPIER));

        GroupId duplicate = new GroupId(UUID.randomUUID());
        InventoryCheckpoint<MutableItem> checkpoint = inventoryCheckpoint(0);
        List<Map.Entry<GroupId, InventoryCheckpoint<MutableItem>>> duplicateEntries = List.of(
                Map.entry(duplicate, checkpoint),
                Map.entry(duplicate, checkpoint)
        );
        assertThrows(IllegalArgumentException.class,
                () -> GroupInventoryRegistry.restoreEntries(duplicateEntries, COPIER));
    }

    private static InventoryOperation<MutableItem> operation(
            SharedInventory<MutableItem> inventory,
            UUID id,
            long revision,
            int slot,
            MutableItem item
    ) {
        return InventoryOperation.replaceOne(
                id,
                revision,
                inventory.snapshot(),
                slot,
                SlotValue.of(item, COPIER)
        );
    }

    private static MutableItem itemAt(InventorySnapshot<MutableItem> snapshot, int slot) {
        return snapshot.slot(slot).value(COPIER).orElseThrow();
    }

    private static InventoryCheckpoint<MutableItem> inventoryCheckpoint(long revision) {
        return new InventoryCheckpoint<>(revision, emptySlots(), false, COPIER);
    }

    private static List<SlotValue<MutableItem>> emptySlots() {
        List<SlotValue<MutableItem>> slots = new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        for (int i = 0; i < InventorySnapshot.SLOT_COUNT; i++) {
            slots.add(SlotValue.empty());
        }
        return slots;
    }

    /**
     * MinecraftのItemStackのように可変な値を模したテスト用クラスです。
     */
    private static final class MutableItem {
        private final String id;
        private int count;

        private MutableItem(String id, int count) {
            this.id = id;
            this.count = count;
        }

        private MutableItem copy() {
            return new MutableItem(id, count);
        }
    }
}
