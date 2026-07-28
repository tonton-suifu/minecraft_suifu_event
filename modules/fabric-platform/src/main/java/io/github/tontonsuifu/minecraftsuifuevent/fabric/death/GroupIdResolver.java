package io.github.tontonsuifu.minecraftsuifuevent.fabric.death;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.Optional;
import java.util.UUID;

/**
 * プレイヤーUUIDから現在の試合グループを解決する境界です。
 */
@FunctionalInterface
public interface GroupIdResolver {

    /**
     * 所属がある場合だけグループIDを返します。
     */
    Optional<GroupId> findGroup(UUID playerId);
}
