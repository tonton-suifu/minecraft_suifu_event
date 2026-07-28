package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * あるrevision時点の通常インベントリ正本です。
 *
 * <p>対象はホットバー9枠とメインインベントリ27枠だけです。
 * 装備、オフハンド、エンダーチェストは意図的にモデルへ含めません。</p>
 */
public final class InventorySnapshot<T> {
    /** 共有対象となる通常インベントリの枠数です。 */
    public static final int SLOT_COUNT = 36;
    /** ホットバーの枠数です。 */
    public static final int HOTBAR_SLOT_COUNT = 9;

    private final long revision;
    private final List<SlotValue<T>> slots;
    private final UnaryOperator<T> copier;

    InventorySnapshot(long revision, List<SlotValue<T>> slots, UnaryOperator<T> copier) {
        if (revision < 0) {
            throw new IllegalArgumentException("revision must be non-negative");
        }
        if (slots.size() != SLOT_COUNT) {
            throw new IllegalArgumentException("slots must contain exactly 36 entries");
        }
        this.revision = revision;
        this.copier = Objects.requireNonNull(copier, "copier");
        this.slots = copySlots(slots);
    }

    public long revision() {
        return revision;
    }

    /** 指定枠の防御的コピーを返します。 */
    public SlotValue<T> slot(int index) {
        checkIndex(index);
        return slots.get(index).copy(copier);
    }

    /** 36枠すべてを変更不能な防御的コピーとして返します。 */
    public List<SlotValue<T>> slots() {
        return Collections.unmodifiableList(copySlots(slots));
    }

    private List<SlotValue<T>> copySlots(List<SlotValue<T>> source) {
        List<SlotValue<T>> copied = new ArrayList<>(SLOT_COUNT);
        source.forEach(slot -> copied.add(Objects.requireNonNull(slot, "slot").copy(copier)));
        return copied;
    }

    static void checkIndex(int index) {
        if (index < 0 || index >= SLOT_COUNT) {
            throw new IndexOutOfBoundsException("slot index must be between 0 and 35: " + index);
        }
    }
}
