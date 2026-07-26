package io.github.tontonsuifu.minecraftsuifuevent.core.persistence;

/**
 * チェックポイント保存の結果です。
 *
 * @param generation 保存した世代番号
 * @param atomicMoveUsed 全ての置換で原子的moveを使用できた場合はtrue
 */
public record CheckpointSaveResult(long generation, boolean atomicMoveUsed) {
    public CheckpointSaveResult {
        if (generation < 0L) {
            throw new IllegalArgumentException("generationは0以上である必要があります");
        }
    }

    /**
     * OSまたはファイルシステムが原子的moveを提供せず、警告が必要かを返します。
     */
    public boolean requiresWarning() {
        return !atomicMoveUsed;
    }
}
