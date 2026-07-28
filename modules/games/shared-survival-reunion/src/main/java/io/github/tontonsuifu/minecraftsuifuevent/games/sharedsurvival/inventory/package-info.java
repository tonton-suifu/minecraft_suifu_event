/**
 * GAME-001の通常インベントリ36枠をグループ単位で共有する純Javaドメインです。
 *
 * <p>プラットフォーム層での基本的な利用順序は次のとおりです。</p>
 *
 * <pre>{@code
 * GroupInventoryRegistry<ItemStack> registry =
 *         new GroupInventoryRegistry<>(ItemStack::copy);
 * SharedInventory<ItemStack> inventory = registry.inventoryOf(groupId);
 *
 * // 試合開始時。複数回呼ばれてもslot 0への配布は1回だけ。
 * InventorySnapshot<ItemStack> initial =
 *         inventory.initializeStarterItem(steak64);
 *
 * // プレイヤー操作を受信順に適用。拒否時もresult.snapshot()で表示を修復できる。
 * InventoryUpdateResult<ItemStack> result = inventory.apply(
 *         new InventoryOperation<>(operationId, expectedRevision, changedAll36Slots)
 * );
 *
 * // 再接続時は正本を変更せず、最新snapshotをプレイヤーへ反映する。
 * InventorySnapshot<ItemStack> reconnect = inventory.snapshot();
 *
 * // サーバー停止前に保存し、起動後に全グループの正本を復元する。
 * Map<GroupId, InventoryCheckpoint<ItemStack>> saved = registry.checkpoints();
 * GroupInventoryRegistry<ItemStack> restored =
 *         GroupInventoryRegistry.restore(saved, ItemStack::copy);
 * }</pre>
 *
 * <p>上記の {@code ItemStack} は説明用です。このモジュール自体はFabricおよび
 * Minecraftの型へ依存しません。</p>
 */
package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory;
