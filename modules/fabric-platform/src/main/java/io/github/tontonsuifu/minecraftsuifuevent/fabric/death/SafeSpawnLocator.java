package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * ワールドボーダー内の安全なランダム再配置先を選ぶポートです。
 *
 * <p>実装は足元が安全で、プレイヤーの占有空間が通行可能であり、液体・炎・窒息などへ
 * 直ちに晒されず、かつワールドボーダー内である地点だけを返さなければなりません。
 * {@code reservedLocations} と同一地点を返さないことで、グループ各員を別地点へ配置します。</p>
 */
@FunctionalInterface
public interface SafeSpawnLocator {

    /**
     * 条件を満たす地点が見つからない場合は空を返し、次tick以降に再試行させます。
     */
    Optional<SafeSpawnDestination> locate(
            ServerPlayerEntity player,
            GroupId groupId,
            UUID transactionId,
            Set<ReservedSpawnLocation> reservedLocations
    );
}
