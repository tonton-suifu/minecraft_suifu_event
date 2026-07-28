package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * グループIDごとに独立した共有インベントリ正本を管理します。
 *
 * <p>メンバー数には依存しないため、2人組と3人組を同じ仕組みで扱えます。</p>
 */
public final class GroupInventoryRegistry<T> {
    private final UnaryOperator<T> copier;
    private final Map<GroupId, SharedInventory<T>> inventories = new HashMap<>();

    public GroupInventoryRegistry(UnaryOperator<T> copier) {
        this.copier = Objects.requireNonNull(copier, "copier");
    }

    /** グループの正本を取得します。未作成なら36枠空の正本を作ります。 */
    public synchronized SharedInventory<T> inventoryOf(GroupId groupId) {
        Objects.requireNonNull(groupId, "groupId");
        return inventories.computeIfAbsent(groupId, ignored -> new SharedInventory<>(copier));
    }

    /** 登録済みグループ数を返します。 */
    public synchronized int size() {
        return inventories.size();
    }

    /**
     * 全グループのcheckpointを不変mapとして返します。
     */
    public synchronized Map<GroupId, InventoryCheckpoint<T>> checkpoints() {
        Map<GroupId, InventoryCheckpoint<T>> result = new LinkedHashMap<>();
        inventories.forEach((groupId, inventory) ->
                result.put(groupId, inventory.checkpoint()));
        return Map.copyOf(result);
    }

    /**
     * 全グループのcheckpoint mapからregistryを復元します。
     */
    public static <T> GroupInventoryRegistry<T> restore(
            Map<GroupId, InventoryCheckpoint<T>> checkpoints,
            UnaryOperator<T> copier
    ) {
        Objects.requireNonNull(checkpoints, "checkpoints");
        return restoreEntries(checkpoints.entrySet(), copier);
    }

    /**
     * デコード途中のentry列からregistryを復元します。
     *
     * <p>Mapへ変換する前のデータに同一GroupIdが複数含まれる破損も検出するため、
     * 永続化アダプターは必要に応じてこちらを使用できます。</p>
     */
    public static <T> GroupInventoryRegistry<T> restoreEntries(
            Iterable<? extends Map.Entry<GroupId, InventoryCheckpoint<T>>> checkpoints,
            UnaryOperator<T> copier
    ) {
        Objects.requireNonNull(checkpoints, "checkpoints");
        GroupInventoryRegistry<T> restored = new GroupInventoryRegistry<>(copier);
        for (Map.Entry<GroupId, InventoryCheckpoint<T>> entry : checkpoints) {
            Objects.requireNonNull(entry, "checkpoint entry");
            GroupId groupId = Objects.requireNonNull(entry.getKey(), "checkpoint groupId");
            InventoryCheckpoint<T> checkpoint =
                    Objects.requireNonNull(entry.getValue(), "inventory checkpoint");
            SharedInventory<T> previous = restored.inventories.putIfAbsent(
                    groupId,
                    SharedInventory.restore(checkpoint, restored.copier)
            );
            if (previous != null) {
                throw new IllegalArgumentException("duplicate group checkpoint: " + groupId);
            }
        }
        return restored;
    }
}
