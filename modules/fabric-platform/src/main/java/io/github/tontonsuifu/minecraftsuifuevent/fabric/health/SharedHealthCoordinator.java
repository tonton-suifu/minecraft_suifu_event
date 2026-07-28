package io.github.tontonsuifu.minecraftsuifuevent.fabric.health;

import io.github.tontonsuifu.minecraftsuifuevent.core.participant.ParticipantId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.GroupId;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.group.PlayerGroup;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathConfirmation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.DeathConfirmationResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.GroupHealthRegistry;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthChangeOperation;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSnapshot;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthSynchronizationGuard;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.HealthUpdateResult;
import io.github.tontonsuifu.minecraftsuifuevent.games.sharedsurvival.health.SharedGroupHealth;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * バニラで確定した通常体力の差分を、グループ共有体力正本へ直列に反映します。
 *
 * <p>FabricのイベントとMixinはサーバーメインスレッドからこのクラスを呼びます。
 * 正本の書き戻し中に発生するsetHealth通知はガードで無視し、同じ差分を二重適用
 * しません。</p>
 */
public final class SharedHealthCoordinator {
    private static final double CHANGE_EPSILON = 0.000_1;

    private final MinecraftServer server;
    private final GroupRegistry groups;
    private final GroupHealthRegistry healthRegistry;
    private final PlayerHealthSynchronizer synchronizer;
    private final GroupDeathHandler deathHandler;
    private final HealthSynchronizationGuard synchronizationGuard =
            new HealthSynchronizationGuard();
    /** 同tick内に複数人が発生させた回復を、グループにつき1回へ集約します。 */
    private final Map<GroupId, PendingHeal> pendingHeals = new LinkedHashMap<>();

    public SharedHealthCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupHealthRegistry healthRegistry,
            GroupDeathHandler deathHandler
    ) {
        this(
                server,
                groups,
                healthRegistry,
                deathHandler,
                new PlayerHealthSynchronizer()
        );
    }

    SharedHealthCoordinator(
            MinecraftServer server,
            GroupRegistry groups,
            GroupHealthRegistry healthRegistry,
            GroupDeathHandler deathHandler,
            PlayerHealthSynchronizer synchronizer
    ) {
        this.server = Objects.requireNonNull(server, "server");
        this.groups = Objects.requireNonNull(groups, "groups");
        this.healthRegistry = Objects.requireNonNull(healthRegistry, "healthRegistry");
        this.deathHandler = Objects.requireNonNull(deathHandler, "deathHandler");
        this.synchronizer = Objects.requireNonNull(synchronizer, "synchronizer");
    }

    /**
     * setHealth完了後の値と正本との差を、ダメージまたは回復として一度だけ反映します。
     */
    public void afterVanillaHealthChanged(ServerPlayerEntity player) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        if (synchronizationGuard.isActive()) {
            return;
        }

        findGroup(player.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            HealthSnapshot before = shared.snapshot();
            if (before.death().isPresent()) {
                return;
            }

            double actual = synchronizer.readCurrentHealth(player);
            double difference = actual - before.health();
            if (Math.abs(difference) <= CHANGE_EPSILON) {
                return;
            }

            if (difference > 0.0D) {
                // 各メンバーの自然回復を即時に共有すると、2人組・3人組で回復速度が
                // 人数倍になる。バニラが確定した回復量は同tick内で最大の1回だけ採用し、
                // 一旦正本の値へ戻してからtick終端に全員へ配信する。
                queueHeal(group, player.getUuid(), difference);
                repairPlayer(player, before);
                return;
            }

            HealthUpdateResult result = shared.apply(new HealthChangeOperation(
                    UUID.randomUUID(),
                    before.revision(),
                    player.getUuid(),
                    HealthChangeOperation.Type.DAMAGE,
                    Math.abs(difference)
            ));
            if (result.status() == HealthUpdateResult.Status.APPLIED) {
                // 0体力は直後のonDeathで確定させ、他メンバーは死亡指示で処理する。
                if (result.snapshot().health() > SharedGroupHealth.MIN_HEALTH) {
                    broadcast(group, result.snapshot());
                }
            } else {
                repairPlayer(player, result.snapshot());
            }
        });
    }

    /**
     * トーテム判定などを終えてonDeathへ到達した死亡だけをグループ死亡へ確定します。
     */
    public void afterDeathConfirmed(ServerPlayerEntity deceased) {
        assertMainThread();
        Objects.requireNonNull(deceased, "deceased");
        if (synchronizationGuard.isActive()) {
            return;
        }

        findGroup(deceased.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            HealthSnapshot snapshot = shared.snapshot();
            DeathConfirmationResult result = shared.confirmDeath(
                    new DeathConfirmation(
                            UUID.randomUUID(),
                            snapshot.revision(),
                            deceased.getUuid()
                    ),
                    memberIds(group),
                    onlineMemberIds(group)
            );
            result.directive().ifPresent(deathHandler::handleConfirmedDeath);
        });
    }

    /**
     * 再接続時に保留死亡を優先し、なければ通常体力正本を復元します。
     */
    public void restoreOnJoin(ServerPlayerEntity player) {
        assertMainThread();
        Objects.requireNonNull(player, "player");
        findGroup(player.getUuid()).ifPresent(group -> {
            SharedGroupHealth shared = healthRegistry.healthOf(group.id());
            shared.pendingDeathFor(player.getUuid()).ifPresentOrElse(
                    pending -> deathHandler.handlePendingDeath(player, pending),
                    () -> repairPlayer(player, shared.snapshot())
            );
        });
    }

    /** インストール時点でオンラインの参加者へ正本を配信します。 */
    public void synchronizeOnlinePlayers() {
        assertMainThread();
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            restoreOnJoin(player);
        }
    }

    /**
     * onDeathの呼び出しスタックを抜けたtick終端で、死亡キューを1段階進めます。
     */
    public void processEndServerTick() {
        assertMainThread();
        flushQueuedHeals();
        deathHandler.processEndServerTick();
    }

    private void queueHeal(PlayerGroup group, UUID playerId, double amount) {
        PendingHeal existing = pendingHeals.get(group.id());
        if (existing == null || amount > existing.amount()) {
            pendingHeals.put(group.id(), new PendingHeal(playerId, amount));
        }
    }

    /**
     * 各グループの同tick回復を1回だけ正本へ反映します。
     *
     * <p>バニラの回復イベントは複数プレイヤーへ発生し得るため、合計ではなく最大量を
     * 使います。これにより自然回復・ポーション等がグループ人数倍になることを防ぎます。</p>
     */
    private void flushQueuedHeals() {
        Map<GroupId, PendingHeal> queued = Map.copyOf(pendingHeals);
        pendingHeals.clear();
        for (Map.Entry<GroupId, PendingHeal> entry : queued.entrySet()) {
            GroupId groupId = entry.getKey();
            PendingHeal heal = entry.getValue();
            SharedGroupHealth shared = healthRegistry.healthOf(groupId);
            HealthSnapshot before = shared.snapshot();
            if (before.death().isPresent()) {
                continue;
            }
            HealthUpdateResult result = shared.apply(new HealthChangeOperation(
                    UUID.randomUUID(),
                    before.revision(),
                    heal.playerId(),
                    HealthChangeOperation.Type.HEAL,
                    heal.amount()
            ));
            if (result.status() == HealthUpdateResult.Status.APPLIED) {
                findGroupById(groupId).ifPresent(group -> broadcast(group, result.snapshot()));
            }
        }
    }

    private void broadcast(PlayerGroup group, HealthSnapshot snapshot) {
        for (var member : group.members()) {
            ServerPlayerEntity online =
                    server.getPlayerManager().getPlayer(member.id().value());
            if (online != null) {
                repairPlayer(online, snapshot);
            }
        }
    }

    private void repairPlayer(ServerPlayerEntity player, HealthSnapshot snapshot) {
        if (snapshot.death().isPresent()) {
            return;
        }
        try (HealthSynchronizationGuard.EnterResult entered =
                     synchronizationGuard.tryEnter()) {
            if (entered.entered()) {
                synchronizer.applySnapshot(player, snapshot);
            }
        }
    }

    private Optional<PlayerGroup> findGroup(UUID playerUuid) {
        return groups.findGroupByParticipant(ParticipantId.of(playerUuid));
    }

    private Optional<PlayerGroup> findGroupById(GroupId groupId) {
        return groups.groups().stream().filter(group -> group.id().equals(groupId)).findFirst();
    }

    private Set<UUID> memberIds(PlayerGroup group) {
        Set<UUID> result = new LinkedHashSet<>();
        group.members().forEach(member -> result.add(member.id().value()));
        return Set.copyOf(result);
    }

    private Set<UUID> onlineMemberIds(PlayerGroup group) {
        Set<UUID> result = new LinkedHashSet<>();
        group.members().forEach(member -> {
            if (server.getPlayerManager().getPlayer(member.id().value()) != null) {
                result.add(member.id().value());
            }
        });
        return Set.copyOf(result);
    }

    private void assertMainThread() {
        if (!server.isOnThread()) {
            throw new IllegalStateException(
                    "共有体力操作はサーバーのメインスレッドで実行してください"
            );
        }
    }

    private record PendingHeal(UUID playerId, double amount) {
        private PendingHeal {
            Objects.requireNonNull(playerId, "playerId");
            if (!Double.isFinite(amount) || amount <= 0.0D) {
                throw new IllegalArgumentException("amount must be finite and positive");
            }
        }
    }
}
