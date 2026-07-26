package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * サーバー再起動を越えて保存する共有インベントリの不変DTOです。
 *
 * <p>具体的なファイル形式やFabric PersistentStateとの変換はプラットフォーム層の責務です。
 * このDTOは36枠、revision、開始アイテム配布済み状態だけを保持し、
 * 処理済みoperation IDは永続化しません。</p>
 */
public final class InventoryCheckpoint<T> {
    private final long revision;
    private final List<SlotValue<T>> slots;
    private final boolean starterItemInitialized;
    private final UnaryOperator<T> copier;

    /**
     * 永続化層で読み取った値からcheckpointを構築します。
     *
     * @throws IllegalArgumentException revisionが負、または枠数が36でない場合
     * @throws NullPointerException 枠や複製結果が破損している場合
     */
    public InventoryCheckpoint(
            long revision,
            List<SlotValue<T>> slots,
            boolean starterItemInitialized,
            UnaryOperator<T> copier
    ) {
        if (revision < 0) {
            throw new IllegalArgumentException("revision must be non-negative");
        }
        Objects.requireNonNull(slots, "slots");
        if (slots.size() != InventorySnapshot.SLOT_COUNT) {
            throw new IllegalArgumentException("slots must contain exactly 36 entries");
        }
        this.copier = Objects.requireNonNull(copier, "copier");
        this.revision = revision;
        this.starterItemInitialized = starterItemInitialized;
        this.slots = copySlots(slots);
    }

    public long revision() {
        return revision;
    }

    public boolean starterItemInitialized() {
        return starterItemInitialized;
    }

    /** 永続化層へ渡す36枠を変更不能な防御的コピーとして返します。 */
    public List<SlotValue<T>> slots() {
        return Collections.unmodifiableList(copySlots(slots));
    }

    private List<SlotValue<T>> copySlots(List<SlotValue<T>> source) {
        List<SlotValue<T>> copied = new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        source.forEach(slot -> copied.add(Objects.requireNonNull(slot, "slot").copy(copier)));
        return copied;
    }
}
