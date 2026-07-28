package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health;

import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * グループIDごとに独立した共有体力正本を管理します。
 *
 * <p>試合全体の永続化層は {@link #checkpoints()} を使い、全グループを
 * 1つのチェックポイントへ統合できます。</p>
 */
public final class GroupHealthRegistry {
    private final Map<GroupId, SharedGroupHealth> healthByGroup = new HashMap<>();

    /** グループの正本を取得し、未作成なら最大体力20.0で作成します。 */
    public synchronized SharedGroupHealth healthOf(GroupId groupId) {
        Objects.requireNonNull(groupId, "groupId");
        return healthByGroup.computeIfAbsent(groupId, ignored -> new SharedGroupHealth());
    }

    public synchronized int size() {
        return healthByGroup.size();
    }

    /** 全グループの変更不能なチェックポイントMapを返します。 */
    public synchronized Map<GroupId, HealthCheckpoint> checkpoints() {
        Map<GroupId, HealthCheckpoint> result = new LinkedHashMap<>();
        healthByGroup.forEach((groupId, health) ->
                result.put(groupId, health.checkpoint()));
        return Map.copyOf(result);
    }

    /** 永続化済みMapから全グループを復元します。 */
    public static GroupHealthRegistry restore(Map<GroupId, HealthCheckpoint> checkpoints) {
        Objects.requireNonNull(checkpoints, "checkpoints");
        return restoreEntries(checkpoints.entrySet());
    }

    /**
     * デコード途中のentry列から復元します。
     *
     * <p>Map化前の重複GroupIdも破損として検出するため、永続化アダプターは
     * 必要に応じてこのメソッドを利用できます。</p>
     */
    public static GroupHealthRegistry restoreEntries(
            Iterable<? extends Map.Entry<GroupId, HealthCheckpoint>> checkpoints
    ) {
        Objects.requireNonNull(checkpoints, "checkpoints");
        GroupHealthRegistry restored = new GroupHealthRegistry();
        for (Map.Entry<GroupId, HealthCheckpoint> entry : checkpoints) {
            Objects.requireNonNull(entry, "checkpoint entry");
            GroupId groupId = Objects.requireNonNull(entry.getKey(), "checkpoint groupId");
            HealthCheckpoint checkpoint =
                    Objects.requireNonNull(entry.getValue(), "health checkpoint");
            SharedGroupHealth previous = restored.healthByGroup.putIfAbsent(
                    groupId,
                    SharedGroupHealth.restore(checkpoint)
            );
            if (previous != null) {
                throw new IllegalArgumentException("duplicate group checkpoint: " + groupId);
            }
        }
        return restored;
    }
}
