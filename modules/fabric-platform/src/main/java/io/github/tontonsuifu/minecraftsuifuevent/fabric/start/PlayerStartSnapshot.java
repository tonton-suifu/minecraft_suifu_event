package io.github.tontonsuifu.minecraftsuifuevent.fabric.start;

import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 開始処理失敗時にプレイヤーを戻すための、開始直前のMinecraft状態です。
 *
 * <p>共有対象外の防具・オフハンドも含め、PlayerInventoryの全スロットを複製します。
 * 位置はディメンション、座標、向きを一体で保存します。</p>
 */
final class PlayerStartSnapshot {
    private final ServerPlayerEntity player;
    private final List<ItemStack> inventory;
    private final ServerWorld world;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;

    private PlayerStartSnapshot(
            ServerPlayerEntity player,
            List<ItemStack> inventory,
            ServerWorld world,
            double x,
            double y,
            double z,
            float yaw,
            float pitch
    ) {
        this.player = Objects.requireNonNull(player, "player");
        this.inventory = List.copyOf(inventory);
        this.world = Objects.requireNonNull(world, "world");
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    static PlayerStartSnapshot capture(ServerPlayerEntity player) {
        Objects.requireNonNull(player, "player");
        List<ItemStack> copied = new ArrayList<>(player.getInventory().size());
        for (int slot = 0; slot < player.getInventory().size(); slot++) {
            copied.add(player.getInventory().getStack(slot).copy());
        }
        return new PlayerStartSnapshot(
                player,
                copied,
                player.getServerWorld(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYaw(),
                player.getPitch()
        );
    }

    void restore() {
        for (int slot = 0; slot < inventory.size(); slot++) {
            player.getInventory().setStack(slot, inventory.get(slot).copy());
        }
        player.getInventory().markDirty();
        player.playerScreenHandler.sendContentUpdates();
        if (player.currentScreenHandler != player.playerScreenHandler) {
            player.currentScreenHandler.sendContentUpdates();
        }
        boolean restored = player.teleport(
                world,
                x,
                y,
                z,
                Set.of(),
                yaw,
                pitch,
                true
        );
        if (!restored) {
            throw new IllegalStateException(
                    "開始前の位置へ戻せませんでした: " + player.getGameProfile().getName()
            );
        }
    }
}
