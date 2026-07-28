package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * 共有インベントリの1枠を表す値です。
 *
 * <p>{@code null} を空枠として外部へ露出させず、アイテムがあるかどうかを型で明示します。
 * アイテム本体はMinecraftに依存しない型 {@code T} とし、Data Componentを含む完全な複製方法を
 * プラットフォーム層から受け取ります。</p>
 */
public final class SlotValue<T> {
    private static final SlotValue<?> EMPTY = new SlotValue<>(null);

    private final T item;

    private SlotValue(T item) {
        this.item = item;
    }

    /** 空枠を返します。 */
    @SuppressWarnings("unchecked")
    public static <T> SlotValue<T> empty() {
        return (SlotValue<T>) EMPTY;
    }

    /**
     * アイテム入りの枠を作ります。格納時点で防御的コピーします。
     */
    public static <T> SlotValue<T> of(T item, UnaryOperator<T> copier) {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(copier, "copier");
        return new SlotValue<>(requireCopy(copier.apply(item)));
    }

    /** アイテムの有無を返します。値がある場合は防御的コピーです。 */
    public Optional<T> value(UnaryOperator<T> copier) {
        Objects.requireNonNull(copier, "copier");
        return item == null ? Optional.empty() : Optional.of(requireCopy(copier.apply(item)));
    }

    /** 指定された複製方法で、この枠自体を複製します。 */
    SlotValue<T> copy(UnaryOperator<T> copier) {
        return item == null ? empty() : of(item, copier);
    }

    /** 空枠かどうかを返します。 */
    public boolean isEmpty() {
        return item == null;
    }

    private static <T> T requireCopy(T copied) {
        return Objects.requireNonNull(copied, "copier must not return null");
    }
}
