package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.Objects;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

/**
 * プレイヤーから受信した通常インベントリ全体の変更要求です。
 *
 * <p>shift-click、ドラッグ、クラフト、ホットバー交換は複数枠を同時に変更します。
 * 36枠の変更後snapshot全体を1操作として持つことで、全枠を1 revisionで原子的に確定します。</p>
 *
 * @param operationId 再送を識別する一意ID
 * @param expectedRevision 操作者が変更前に見ていたrevision
 * @param replacementSlots 変更後の通常インベントリ36枠
 */
public record InventoryOperation<T>(
        UUID operationId,
        long expectedRevision,
        List<SlotValue<T>> replacementSlots
) {
    public InventoryOperation {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(replacementSlots, "replacementSlots");
        if (expectedRevision < 0) {
            throw new IllegalArgumentException("expectedRevision must be non-negative");
        }
        if (replacementSlots.size() != InventorySnapshot.SLOT_COUNT) {
            throw new IllegalArgumentException("replacementSlots must contain exactly 36 entries");
        }
        replacementSlots = List.copyOf(replacementSlots);
    }

    /**
     * 現在のsnapshotを基に1枠だけ変更する操作を作ります。
     */
    public static <T> InventoryOperation<T> replaceOne(
            UUID operationId,
            long expectedRevision,
            InventorySnapshot<T> base,
            int slotIndex,
            SlotValue<T> replacement
    ) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(replacement, "replacement");
        InventorySnapshot.checkIndex(slotIndex);
        List<SlotValue<T>> slots = new ArrayList<>(base.slots());
        slots.set(slotIndex, replacement);
        return new InventoryOperation<>(operationId, expectedRevision, slots);
    }
}
