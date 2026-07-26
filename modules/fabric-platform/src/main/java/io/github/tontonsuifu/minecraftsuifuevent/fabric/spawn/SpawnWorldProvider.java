package io.github.tontonsuifu.minecraftsuifuevent.fabric.spawn;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.Optional;
import java.util.UUID;

/**
 * 再配置先ディメンションを選ぶ境界です。
 *
 * <p>オーバーワールド等を暗黙の既定値にせず、試合ルール側が明示的に注入します。</p>
 */
@FunctionalInterface
public interface SpawnWorldProvider {

    Optional<ServerWorld> selectWorld(
            ServerPlayerEntity player,
            GroupId groupId,
            UUID transactionId
    );
}
