package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Objects;

/**
 * 同じ死亡トランザクション内ですでに確保された再配置地点です。
 */
public record ReservedSpawnLocation(
        RegistryKey<World> worldKey,
        BlockPos blockPos
) {
    public ReservedSpawnLocation {
        Objects.requireNonNull(worldKey, "worldKey");
        blockPos = Objects.requireNonNull(blockPos, "blockPos").toImmutable();
    }
}
