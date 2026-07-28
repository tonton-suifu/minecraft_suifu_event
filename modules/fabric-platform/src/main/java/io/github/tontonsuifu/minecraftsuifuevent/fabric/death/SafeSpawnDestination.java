package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.Objects;

/**
 * 安全性を検証済みの再配置先です。
 *
 * <p>座標はプレイヤーの足元ブロックを表します。実際のテレポートではX/Zの中央へ配置します。</p>
 */
public record SafeSpawnDestination(
        ServerWorld world,
        BlockPos feetPosition,
        float yaw,
        float pitch
) {
    public SafeSpawnDestination {
        Objects.requireNonNull(world, "world");
        feetPosition = Objects.requireNonNull(feetPosition, "feetPosition").toImmutable();
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException("yaw and pitch must be finite");
        }
    }

    /**
     * 同一トランザクション内の重複配置を避けるための予約表現へ変換します。
     */
    public ReservedSpawnLocation reservation() {
        return new ReservedSpawnLocation(world.getRegistryKey(), feetPosition);
    }
}
