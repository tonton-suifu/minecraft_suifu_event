package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * 1グループにつき1つ存在する36枠の共有正本です。
 *
 * <p>公開操作を同期化し、サーバーが受信した順にrevisionを単調増加させます。
 * これにより、同じrevisionを見ていた複数人の操作は最初の1件だけが成立します。</p>
 */
public final class SharedInventory<T> {
    private static final int DEDUPE_HISTORY_LIMIT = 4096;

    private final UnaryOperator<T> copier;
    private final List<SlotValue<T>> slots;
    private final Set<UUID> appliedOperationIds = new LinkedHashSet<>();
    private long revision;
    private boolean starterItemInitialized;

    public SharedInventory(UnaryOperator<T> copier) {
        this.copier = Objects.requireNonNull(copier, "copier");
        this.slots = new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        for (int i = 0; i < InventorySnapshot.SLOT_COUNT; i++) {
            slots.add(SlotValue.empty());
        }
    }

    /**
     * 保存済みcheckpointから正本を復元します。
     *
     * <p>処理済みoperation IDは意図的に復元しません。再起動後には古いネットワーク操作が
     * 残っていない前提とし、新しい操作IDを通常どおり受理します。</p>
     */
    public static <T> SharedInventory<T> restore(
            InventoryCheckpoint<T> checkpoint,
            UnaryOperator<T> copier
    ) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        SharedInventory<T> restored = new SharedInventory<>(copier);
        List<SlotValue<T>> restoredSlots = checkpoint.slots();
        for (int i = 0; i < InventorySnapshot.SLOT_COUNT; i++) {
            restored.slots.set(i, restoredSlots.get(i).copy(restored.copier));
        }
        restored.revision = checkpoint.revision();
        restored.starterItemInitialized = checkpoint.starterItemInitialized();
        return restored;
    }

    /**
     * slot 0へ開始アイテムをグループ単位で1回だけ設定します。
     * 2回目以降は正本もrevisionも変更しません。
     */
    public synchronized InventorySnapshot<T> initializeStarterItem(T starterItem) {
        if (!starterItemInitialized) {
            slots.set(0, SlotValue.of(starterItem, copier));
            starterItemInitialized = true;
            revision++;
        }
        return snapshot();
    }

    /**
     * 1操作を正本へ適用します。期待revisionが古い操作は拒否します。
     */
    public synchronized InventoryUpdateResult<T> apply(InventoryOperation<T> operation) {
        Objects.requireNonNull(operation, "operation");

        if (appliedOperationIds.contains(operation.operationId())) {
            return new InventoryUpdateResult<>(InventoryUpdateResult.Status.DUPLICATE, snapshot());
        }
        if (operation.expectedRevision() != revision) {
            return new InventoryUpdateResult<>(
                    InventoryUpdateResult.Status.REVISION_MISMATCH,
                    snapshot()
            );
        }

        List<SlotValue<T>> replacements = operation.replacementSlots();
        List<SlotValue<T>> copiedReplacements =
                new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        // 複製失敗で正本が半分だけ変わらないよう、全枠の検証と複製を先に完了させる。
        for (int i = 0; i < InventorySnapshot.SLOT_COUNT; i++) {
            copiedReplacements.add(Objects.requireNonNull(
                    replacements.get(i),
                    "replacement slot"
            ).copy(copier));
        }
        // synchronized区間内で全36枠を置換し、途中状態をsnapshotへ露出させない。
        for (int i = 0; i < InventorySnapshot.SLOT_COUNT; i++) {
            slots.set(i, copiedReplacements.get(i));
        }
        rememberOperationId(operation.operationId());
        revision++;
        return new InventoryUpdateResult<>(InventoryUpdateResult.Status.APPLIED, snapshot());
    }

    /**
     * 現在の正本を取得します。切断はこの正本を変更せず、再接続時はこのメソッドで復元できます。
     */
    public synchronized InventorySnapshot<T> snapshot() {
        return new InventorySnapshot<>(revision, slots, copier);
    }

    /** 現在の正本をサーバー再起動用の不変checkpointへ変換します。 */
    public synchronized InventoryCheckpoint<T> checkpoint() {
        return new InventoryCheckpoint<>(
                revision,
                slots,
                starterItemInitialized,
                copier
        );
    }

    /**
     * 冪等判定は通信再送を吸収するための一時情報なので、無制限に蓄積しません。
     * 上限から外れた古いIDはexpectedRevisionの不一致でも再適用を防げます。
     */
    private void rememberOperationId(UUID operationId) {
        if (appliedOperationIds.size() >= DEDUPE_HISTORY_LIMIT) {
            appliedOperationIds.remove(appliedOperationIds.iterator().next());
        }
        appliedOperationIds.add(operationId);
    }
}
