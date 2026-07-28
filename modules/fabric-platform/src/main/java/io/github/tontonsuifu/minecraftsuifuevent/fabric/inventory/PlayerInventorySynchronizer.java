package io.github.tontonsuifu.minecraftsuifuevent.fabric.inventory;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventorySnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.SlotValue;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraftのプレイヤー在庫と、ゲーム側の36枠スナップショットを相互変換します。
 *
 * <p>共有対象は {@link PlayerInventory#main} の0～35番だけです。防具、オフハンド、
 * 選択中のホットバースロットは、読み書きのどちらでも触りません。</p>
 */
public final class PlayerInventorySynchronizer {

    /** プレイヤーの通常在庫36枠を、防御的コピーした値として読み取ります。 */
    public List<SlotValue<ItemStack>> readMainInventory(ServerPlayerEntity player) {
        List<SlotValue<ItemStack>> slots = new ArrayList<>(InventorySnapshot.SLOT_COUNT);
        for (int slot = 0; slot < InventorySnapshot.SLOT_COUNT; slot++) {
            ItemStack stack = player.getInventory().main.get(slot);
            slots.add(stack.isEmpty()
                    ? SlotValue.empty()
                    : SlotValue.of(stack, ItemStack::copy));
        }
        return List.copyOf(slots);
    }

    /**
     * 共有正本をプレイヤーへ適用し、サーバーからクライアントへ即時同期します。
     */
    public void applySnapshot(
            ServerPlayerEntity player,
            InventorySnapshot<ItemStack> snapshot
    ) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < InventorySnapshot.SLOT_COUNT; slot++) {
            ItemStack replacement = snapshot.slot(slot)
                    .value(ItemStack::copy)
                    .orElseGet(() -> ItemStack.EMPTY);
            inventory.main.set(slot, replacement.copy());
        }
        inventory.markDirty();

        // 通常画面とコンテナ画面の双方を更新し、拒否した操作も正本で直ちに修復する。
        player.playerScreenHandler.sendContentUpdates();
        if (player.currentScreenHandler != player.playerScreenHandler) {
            player.currentScreenHandler.sendContentUpdates();
        }
    }

    /** 通常在庫36枠がスナップショットと同じ内容かを比較します。 */
    public boolean mainInventoryEquals(
            ServerPlayerEntity player,
            InventorySnapshot<ItemStack> snapshot
    ) {
        for (int slot = 0; slot < InventorySnapshot.SLOT_COUNT; slot++) {
            ItemStack actual = player.getInventory().main.get(slot);
            ItemStack expected = snapshot.slot(slot)
                    .value(ItemStack::copy)
                    .orElseGet(() -> ItemStack.EMPTY);
            if (!ItemStack.areEqual(actual, expected)) {
                return false;
            }
        }
        return true;
    }
}
