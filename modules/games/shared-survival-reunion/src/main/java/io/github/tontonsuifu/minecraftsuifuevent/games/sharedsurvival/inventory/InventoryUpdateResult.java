package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;

import java.util.Objects;

/**
 * 共有正本への操作結果です。拒否された場合も最新snapshotを返すため、
 * プラットフォーム層はクライアント表示を正本へ修復できます。
 */
public record InventoryUpdateResult<T>(Status status, InventorySnapshot<T> snapshot) {
    public InventoryUpdateResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(snapshot, "snapshot");
    }

    public enum Status {
        APPLIED,
        DUPLICATE,
        REVISION_MISMATCH
    }
}
