package io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.recovery;

import io.github.tontonsuifu.minecraftsuifuevent.core.game.GameSessionId;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.Participant;
import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.core.time.GameTimerCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthCheckpoint;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.GroupInventoryRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.inventory.InventoryCheckpoint;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * GAME-001を復旧待機状態へ戻すための、試合全体の不変チェックポイントです。
 *
 * <p>参加者、所属、全グループの共有在庫・共有体力、タイマー、脱出順位を
 * 1つの整合性境界として検証します。切断中メンバーの死亡待ちは各
 * {@link HealthCheckpoint} 内へ含まれます。</p>
 */
public final class SharedSurvivalCheckpoint<T> {
    private final SharedSurvivalCheckpointPhase phase;
    private final GameSessionId sessionId;
    private final GameTimerCheckpoint timer;
    private final List<Participant> participants;
    private final List<PlayerGroup> groups;
    private final Map<GroupId, InventoryCheckpoint<T>> inventoryCheckpoints;
    private final Map<GroupId, HealthCheckpoint> healthCheckpoints;
    private final List<EscapeRankingEntry> escapeRanking;
    private final UnaryOperator<T> copier;

    public SharedSurvivalCheckpoint(
            GameSessionId sessionId,
            GameTimerCheckpoint timer,
            List<Participant> participants,
            List<PlayerGroup> groups,
            Map<GroupId, InventoryCheckpoint<T>> inventoryCheckpoints,
            Map<GroupId, HealthCheckpoint> healthCheckpoints,
            List<EscapeRankingEntry> escapeRanking,
            UnaryOperator<T> copier
    ) {
        this(
                SharedSurvivalCheckpointPhase.ACTIVE,
                sessionId,
                timer,
                participants,
                groups,
                inventoryCheckpoints,
                healthCheckpoints,
                escapeRanking,
                copier
        );
    }

    /**
     * 保存形式から試合段階を含むチェックポイントを復元します。
     */
    public SharedSurvivalCheckpoint(
            SharedSurvivalCheckpointPhase phase,
            GameSessionId sessionId,
            GameTimerCheckpoint timer,
            List<Participant> participants,
            List<PlayerGroup> groups,
            Map<GroupId, InventoryCheckpoint<T>> inventoryCheckpoints,
            Map<GroupId, HealthCheckpoint> healthCheckpoints,
            List<EscapeRankingEntry> escapeRanking,
            UnaryOperator<T> copier
    ) {
        this.phase = Objects.requireNonNull(phase, "phase");
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
        this.timer = Objects.requireNonNull(timer, "timer");
        this.copier = Objects.requireNonNull(copier, "copier");
        this.participants = copyParticipants(participants);
        this.groups = copyGroups(groups);
        this.inventoryCheckpoints = copyInventoryCheckpoints(inventoryCheckpoints);
        this.healthCheckpoints = Map.copyOf(
                Objects.requireNonNull(healthCheckpoints, "healthCheckpoints")
        );
        this.escapeRanking = List.copyOf(
                Objects.requireNonNull(escapeRanking, "escapeRanking")
        );
        validateAggregate();
    }

    /**
     * 内容を変えずに終了済み段階へ移した独立コピーを返します。
     */
    public SharedSurvivalCheckpoint<T> finishedCopy() {
        return new SharedSurvivalCheckpoint<>(
                SharedSurvivalCheckpointPhase.FINISHED,
                sessionId,
                timer,
                participants,
                groups,
                inventoryCheckpoints,
                healthCheckpoints,
                escapeRanking,
                copier
        );
    }

    /** 稼働中の各正本から、整合性検証済みチェックポイントを取得します。 */
    public static <T> SharedSurvivalCheckpoint<T> capture(
            GameSessionId sessionId,
            GameTimerCheckpoint timer,
            List<Participant> participants,
            GroupRegistry groups,
            GroupInventoryRegistry<T> inventories,
            GroupHealthRegistry health,
            List<EscapeRankingEntry> escapeRanking,
            UnaryOperator<T> copier
    ) {
        Objects.requireNonNull(groups, "groups");
        Objects.requireNonNull(inventories, "inventories");
        Objects.requireNonNull(health, "health");
        return new SharedSurvivalCheckpoint<>(
                sessionId,
                timer,
                participants,
                groups.groups(),
                inventories.checkpoints(),
                health.checkpoints(),
                escapeRanking,
                copier
        );
    }

    /** チェックポイントから、相互に独立した各レジストリを再構築します。 */
    public RestoredSharedSurvivalState<T> restore() {
        return new RestoredSharedSurvivalState<>(
                sessionId,
                timer,
                participants,
                new GroupRegistry(groups),
                GroupInventoryRegistry.restore(inventoryCheckpoints(), copier),
                GroupHealthRegistry.restore(healthCheckpoints),
                escapeRanking
        );
    }

    public GameSessionId sessionId() {
        return sessionId;
    }

    public SharedSurvivalCheckpointPhase phase() {
        return phase;
    }

    public GameTimerCheckpoint timer() {
        return timer;
    }

    public List<Participant> participants() {
        return participants;
    }

    public List<PlayerGroup> groups() {
        return groups;
    }

    /** ItemStack相当の可変値を含んでも内部状態を変更できない深いコピーを返します。 */
    public Map<GroupId, InventoryCheckpoint<T>> inventoryCheckpoints() {
        return copyInventoryCheckpoints(inventoryCheckpoints);
    }

    public Map<GroupId, HealthCheckpoint> healthCheckpoints() {
        return healthCheckpoints;
    }

    public List<EscapeRankingEntry> escapeRanking() {
        return escapeRanking;
    }

    private void validateAggregate() {
        Map<ParticipantId, Participant> participantsById = new LinkedHashMap<>();
        for (Participant participant : participants) {
            Participant previous = participantsById.putIfAbsent(participant.id(), participant);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "duplicate participant: " + participant.id().value()
                );
            }
        }
        if (participantsById.isEmpty()) {
            throw new IllegalArgumentException("participants must not be empty");
        }

        // GroupRegistryの既存検証でGroupId重複と複数所属も拒否する。
        GroupRegistry groupRegistry = new GroupRegistry(groups);
        Map<ParticipantId, Participant> groupedParticipants = new LinkedHashMap<>();
        for (PlayerGroup group : groupRegistry.groups()) {
            for (Participant member : group.members()) {
                groupedParticipants.put(member.id(), member);
            }
        }
        if (!participantsById.equals(groupedParticipants)) {
            throw new IllegalArgumentException(
                    "every participant must belong to exactly one group with matching data"
            );
        }

        Set<GroupId> groupIds = new HashSet<>();
        groupRegistry.groups().forEach(group -> groupIds.add(group.id()));
        if (!inventoryCheckpoints.keySet().equals(groupIds)) {
            throw new IllegalArgumentException(
                    "inventory checkpoint keys must exactly match group keys"
            );
        }
        if (!healthCheckpoints.keySet().equals(groupIds)) {
            throw new IllegalArgumentException(
                    "health checkpoint keys must exactly match group keys"
            );
        }
        validateRanking(groupIds);
    }

    private void validateRanking(Set<GroupId> groupIds) {
        Set<GroupId> rankedGroups = new HashSet<>();
        long previousTick = -1;
        int previousRank = 0;
        for (int i = 0; i < escapeRanking.size(); i++) {
            EscapeRankingEntry entry =
                    Objects.requireNonNull(escapeRanking.get(i), "escapeRanking entry");
            if (!groupIds.contains(entry.groupId())) {
                throw new IllegalArgumentException("ranking contains unknown group");
            }
            if (!rankedGroups.add(entry.groupId())) {
                throw new IllegalArgumentException("ranking contains duplicate group");
            }
            if (i == 0) {
                if (entry.rank() != 1) {
                    throw new IllegalArgumentException("first escaped group must have rank 1");
                }
            } else if (entry.escapedAtTick() < previousTick) {
                throw new IllegalArgumentException("escape ranking must be ordered by tick");
            } else if (entry.escapedAtTick() == previousTick) {
                if (entry.rank() != previousRank) {
                    throw new IllegalArgumentException("same tick must have the same rank");
                }
            } else if (entry.rank() != i + 1) {
                // 同順位が複数なら、次順位はそれまでに脱出済みの組数+1とする。
                throw new IllegalArgumentException("rank must follow competition ranking");
            }
            previousTick = entry.escapedAtTick();
            previousRank = entry.rank();
        }
    }

    private List<Participant> copyParticipants(List<Participant> source) {
        return List.copyOf(Objects.requireNonNull(source, "participants"));
    }

    private List<PlayerGroup> copyGroups(List<PlayerGroup> source) {
        Objects.requireNonNull(source, "groups");
        List<PlayerGroup> copied = new ArrayList<>(source.size());
        source.forEach(group -> copied.add(new PlayerGroup(
                Objects.requireNonNull(group, "group").id(),
                group.members()
        )));
        return List.copyOf(copied);
    }

    private Map<GroupId, InventoryCheckpoint<T>> copyInventoryCheckpoints(
            Map<GroupId, InventoryCheckpoint<T>> source
    ) {
        Objects.requireNonNull(source, "inventoryCheckpoints");
        Map<GroupId, InventoryCheckpoint<T>> copied = new LinkedHashMap<>();
        source.forEach((groupId, checkpoint) -> {
            Objects.requireNonNull(groupId, "inventory groupId");
            Objects.requireNonNull(checkpoint, "inventory checkpoint");
            copied.put(groupId, new InventoryCheckpoint<>(
                    checkpoint.revision(),
                    checkpoint.slots(),
                    checkpoint.starterItemInitialized(),
                    copier
            ));
        });
        return Map.copyOf(copied);
    }
}
